package it.mereu.tempofamiglia.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.ServerDefaults
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.ui.components.FamilyCard
import it.mereu.tempofamiglia.ui.components.StatusPill
import it.mereu.tempofamiglia.ui.theme.TempoColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DevicesScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    requirePin: (() -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()

    var emailInput by remember { mutableStateOf(snapshot.accountEmail) }
    var otpInput by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var advancedUrlInput by remember(snapshot.serverUrl) { mutableStateOf(snapshot.serverUrl) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isErrorMsg by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var removeTarget by remember { mutableStateOf<DeviceInfo?>(null) }

    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.ITALY) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Dispositivi", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TempoColors.TextPrimary)

        if (message != null) {
            FamilyCard(
                containerColor = if (isErrorMsg) TempoColors.DangerContainer.copy(alpha = 0.7f)
                else TempoColors.PrimaryContainer.copy(alpha = 0.65f)
            ) {
                Text(
                    message!!,
                    modifier = Modifier.padding(12.dp),
                    fontSize = 13.sp,
                    color = if (isErrorMsg) TempoColors.Danger else TempoColors.OnPrimaryContainer
                )
            }
        }

        // Questo dispositivo
        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(snapshot.deviceName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("ID pseudonimo: ${snapshot.deviceId}", fontSize = 11.sp, color = TempoColors.TextTertiary)
                    }
                    StatusPill(
                        if (snapshot.isPaired) "Connesso" else "Locale",
                        if (snapshot.isPaired) TempoColors.Success else TempoColors.TextSecondary,
                        if (snapshot.isPaired) TempoColors.SuccessContainer else TempoColors.SurfaceTint
                    )
                }

                if (snapshot.isPaired && snapshot.accountEmail.isNotBlank()) {
                    Text(
                        "Account: ${snapshot.accountEmail}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = TempoColors.TextPrimary
                    )
                }

                val lastSyncText = if (snapshot.syncStatus.lastSyncAtMs > 0L) {
                    "Ultima sincronizzazione: ${timeFmt.format(Date(snapshot.syncStatus.lastSyncAtMs))}"
                } else {
                    "Mai sincronizzato con il server."
                }
                Text(lastSyncText, fontSize = 12.sp, color = TempoColors.TextSecondary)
                if (snapshot.syncStatus.lastError != null) {
                    Text(
                        "Stato connessione: ${snapshot.syncStatus.lastError}",
                        fontSize = 12.sp,
                        color = TempoColors.Warning
                    )
                }
                val unsyncedCount = snapshot.deltas.count { !it.synced }
                if (unsyncedCount > 0) {
                    Text(
                        "Coda offline: $unsyncedCount aggiornamenti in attesa di invio.",
                        fontSize = 12.sp,
                        color = TempoColors.Primary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { requirePin { renameTarget = snapshot.deviceId to snapshot.deviceName } },
                        modifier = Modifier.weight(1f)
                    ) { Text("Rinomina") }
                    Button(
                        onClick = {
                            busy = true
                            isErrorMsg = false
                            scope.launch {
                                val ok = repo.syncNow()
                                busy = false
                                if (ok) {
                                    isErrorMsg = false
                                    message = "Sincronizzazione completata."
                                } else {
                                    isErrorMsg = true
                                    message = repo.state.value.syncStatus.lastError ?: "Server non raggiungibile."
                                }
                            }
                        },
                        enabled = !busy && snapshot.isPaired,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                    ) { Text(if (busy) "Attendi…" else "Sincronizza") }
                }
            }
        }

        // Account email (senza password)
        Text("Account famiglia", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (snapshot.isPaired) {
                    Text(
                        snapshot.accountEmail.ifBlank { "Account collegato" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TempoColors.TextPrimary
                    )
                    Text(
                        "Per sincronizzare un altro dispositivo, installa Tempo Famiglia nel suo profilo secondario e accedi con la stessa email.",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                    OutlinedButton(
                        onClick = { requirePin { showSignOutConfirm = true } },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TempoColors.Danger)
                    ) { Text("Esci da questo dispositivo") }
                } else {
                    Text(
                        "Accedi con email e codice a 6 cifre (nessuna password) per sincronizzare categorie e limiti su tutti i dispositivi.",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        label = { Text("Email genitore") },
                        placeholder = { Text("nome@esempio.it") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!codeSent) {
                        Button(
                            onClick = {
                                requirePin {
                                    val normalized = AuthValidation.normalizeEmail(emailInput)
                                    if (!AuthValidation.isValidEmail(normalized)) {
                                        isErrorMsg = true
                                        message = "Inserisci un indirizzo email valido."
                                        return@requirePin
                                    }
                                    busy = true
                                    isErrorMsg = false
                                    scope.launch {
                                        when (val r = repo.requestEmailCode(normalized)) {
                                            is ApiResult.Ok -> {
                                                codeSent = true
                                                isErrorMsg = false
                                                message = "Se l'indirizzo è valido, abbiamo inviato un codice di 6 cifre via email (valido ${r.data / 60} min)."
                                            }
                                            is ApiResult.Err -> {
                                                isErrorMsg = true
                                                message = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                            }
                                        }
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                        ) { Text(if (busy) "Invio in corso…" else "Invia codice") }
                    } else {
                        OutlinedTextField(
                            value = otpInput,
                            onValueChange = { otpInput = AuthValidation.sanitizeOtpInput(it) },
                            label = { Text("Codice a 6 cifre") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                requirePin {
                                    if (!AuthValidation.isValidOtpCode(otpInput)) {
                                        isErrorMsg = true
                                        message = "Inserisci il codice a 6 cifre."
                                        return@requirePin
                                    }
                                    busy = true
                                    isErrorMsg = false
                                    scope.launch {
                                        when (val r = repo.verifyEmailCode(emailInput, otpInput, snapshot.deviceName)) {
                                            is ApiResult.Ok -> {
                                                otpInput = ""
                                                codeSent = false
                                                isErrorMsg = false
                                                message = "Dispositivo collegato a ${r.data.email.ifBlank { emailInput }}!"
                                            }
                                            is ApiResult.Err -> {
                                                isErrorMsg = true
                                                message = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                            }
                                        }
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                        ) { Text(if (busy) "Verifica…" else "Verifica e accedi") }
                        TextButton(
                            onClick = {
                                codeSent = false
                                otpInput = ""
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) { Text("Invia nuovo codice / cambia email") }
                    }
                }
            }
        }

        // Elenco dispositivi sincronizzati
        Text("Dispositivi nel gruppo", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (snapshot.devices.isEmpty()) {
            FamilyCard {
                Text(
                    "Nessun altro dispositivo sincronizzato ancora.",
                    modifier = Modifier.padding(16.dp),
                    fontSize = 13.sp,
                    color = TempoColors.TextSecondary
                )
            }
        } else {
            snapshot.devices.forEach { dev ->
                val isSelf = dev.deviceId == snapshot.deviceId
                FamilyCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    dev.deviceName + if (isSelf) " (questo)" else "",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Ultimo contatto: ${if (dev.lastSeenAtMs > 0) timeFmt.format(Date(dev.lastSeenAtMs)) else "mai"} · Oggi: ${LimitEngine.formatDuration(dev.todaySeconds)}",
                                    fontSize = 12.sp,
                                    color = TempoColors.TextSecondary
                                )
                            }
                            if (dev.revokedPermissions.isEmpty()) {
                                StatusPill("Protetto", TempoColors.Success, TempoColors.SuccessContainer)
                            } else {
                                StatusPill("${dev.revokedPermissions.size} permessi KO", TempoColors.Danger, TempoColors.DangerContainer)
                            }
                        }

                        if (dev.revokedPermissions.isNotEmpty()) {
                            Text(
                                "Permessi mancanti/revocati: ${dev.revokedPermissions.joinToString(", ")}",
                                fontSize = 11.sp,
                                color = TempoColors.Danger
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { requirePin { renameTarget = dev.deviceId to dev.deviceName } }) {
                                Text("Rinomina")
                            }
                            TextButton(
                                onClick = { requirePin { removeTarget = dev } },
                                colors = ButtonDefaults.textButtonColors(contentColor = TempoColors.Danger)
                            ) {
                                Text(if (isSelf) "Scollega" else "Rimuovi")
                            }
                        }
                    }
                }
            }
        }

        // Impostazioni avanzate (emergenza, dietro PIN)
        FamilyCard(containerColor = TempoColors.SurfaceVariant) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (showAdvanced) showAdvanced = false
                            else requirePin { showAdvanced = true }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Impostazioni avanzate (emergenza)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        if (showAdvanced) "Nascondi" else "Apri (PIN)",
                        fontSize = 12.sp,
                        color = TempoColors.Primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (showAdvanced) {
                    HorizontalDivider(color = TempoColors.Divider)
                    Text(
                        "L'app è già collegata automaticamente al server preconfigurato (${ServerDefaults.DEFAULT_SERVER_URL}). Modifica solo in caso di emergenza.",
                        fontSize = 11.sp,
                        color = TempoColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = advancedUrlInput,
                        onValueChange = { advancedUrlInput = it },
                        label = { Text("URL server HTTPS") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val err = UrlPolicy.validateServerUrl(advancedUrlInput)
                                if (err != null) {
                                    isErrorMsg = true
                                    message = err
                                } else {
                                    repo.store.setServerUrl(advancedUrlInput)
                                    isErrorMsg = false
                                    message = "URL server aggiornato."
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                        ) { Text("Salva URL") }
                        OutlinedButton(
                            onClick = {
                                repo.resetServerUrlToDefault()
                                advancedUrlInput = ServerDefaults.DEFAULT_SERVER_URL
                                isErrorMsg = false
                                message = "Ripristinato URL predefinito."
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Predefinito") }
                    }
                }
            }
        }

        // Privacy
        FamilyCard(containerColor = TempoColors.SurfaceVariant) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Privacy e isolamento", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    "L'app raccoglie solo package name, categoria, minuti di utilizzo, stato permessi e un ID dispositivo pseudonimo. Nessun contenuto, nessuna posizione, nessun dato del profilo primario dei genitori.",
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = TempoColors.Surface,
            title = { Text("Esci da questo dispositivo?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Il token di questo dispositivo verrà revocato. Potrai riaccedere in seguito con la stessa email e un nuovo codice.") },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        busy = true
                        scope.launch {
                            repo.signOutCurrentDevice()
                            busy = false
                            isErrorMsg = false
                            message = "Dispositivo scollegato. Modalità locale attiva."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Danger)
                ) { Text("Esci") }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text("Annulla") }
            }
        )
    }

    renameTarget?.let { (devId, currentName) ->
        var newName by remember { mutableStateOf(currentName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = TempoColors.Surface,
            title = { Text("Rinomina dispositivo", fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Nome dispositivo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        renameTarget = null
                        scope.launch {
                            when (val r = repo.renameRemoteDevice(devId, newName)) {
                                is ApiResult.Ok -> {
                                    isErrorMsg = false
                                    message = "Nome aggiornato."
                                }
                                is ApiResult.Err -> {
                                    isErrorMsg = true
                                    message = "Errore rinomina: ${r.message}"
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                ) { Text("Salva") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Annulla") }
            }
        )
    }

    removeTarget?.let { dev ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            containerColor = TempoColors.Surface,
            title = { Text("Rimuovi ${dev.deviceName}?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Il token di questo dispositivo verrà revocato subito.") },
            confirmButton = {
                Button(
                    onClick = {
                        removeTarget = null
                        scope.launch {
                            when (val r = repo.removeRemoteDevice(dev.deviceId)) {
                                is ApiResult.Ok -> {
                                    isErrorMsg = false
                                    message = "Dispositivo rimosso."
                                }
                                is ApiResult.Err -> {
                                    isErrorMsg = true
                                    message = "Errore rimozione: ${r.message}"
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Danger)
                ) { Text("Rimuovi") }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text("Annulla") }
            }
        )
    }
}
