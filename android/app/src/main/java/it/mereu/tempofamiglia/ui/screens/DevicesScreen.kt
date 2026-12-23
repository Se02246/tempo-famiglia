package it.mereu.tempofamiglia.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var familyCodeInput by remember { mutableStateOf("") }
    var revealedCode by remember { mutableStateOf<String?>(null) }
    var newCodeDialogValue by remember { mutableStateOf<String?>(null) }
    var showRegenerateConfirm by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf(false) }
    var serverUrlInput by remember(snapshot.serverUrl) { mutableStateOf(snapshot.serverUrl) }
    var verifiedServerUrl by remember { mutableStateOf<String?>(null) }
    var checkingServer by remember { mutableStateOf(false) }
    var healthOk by remember { mutableStateOf(false) }
    var healthMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isErrorMsg by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var removeTarget by remember { mutableStateOf<DeviceInfo?>(null) }

    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.ITALY) }
    val normalizedServerInput = UrlPolicy.normalizeServerUrl(serverUrlInput)
    val serverInputError = if (serverUrlInput.isBlank()) null else UrlPolicy.validateServerUrl(normalizedServerInput)
    val isEditorServerVerified = verifiedServerUrl != null && verifiedServerUrl == normalizedServerInput

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Codice famiglia", text))
        isErrorMsg = false
        message = "Codice famiglia copiato negli appunti."
    }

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

                val lastSyncText = if (snapshot.syncStatus.lastSyncAtMs > 0L) {
                    "Ultima sincronizzazione: ${timeFmt.format(Date(snapshot.syncStatus.lastSyncAtMs))}"
                } else {
                    "Mai sincronizzato con il server."
                }
                Text(lastSyncText, fontSize = 12.sp, color = TempoColors.TextSecondary)
                if (snapshot.isPaired && snapshot.serverUrl.isNotBlank()) {
                    Text(
                        "Server: ${snapshot.serverUrl}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = TempoColors.TextSecondary
                    )
                }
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

        // Server di sincronizzazione
        Text("Server di sincronizzazione", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    ServerDefaults.SERVER_EXPLANATION_TEXT,
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )

                if (snapshot.isPaired) {
                    Text(
                        "Server collegato",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TempoColors.TextSecondary
                    )
                    Text(
                        snapshot.serverUrl,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = TempoColors.TextPrimary
                    )
                    Text(
                        "Per cambiare server, scollega prima questo dispositivo con «Esci da questo dispositivo».",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                } else {
                    if (!editingServer) {
                        Text(
                            if (snapshot.serverUrl.isNotBlank()) "Server impostato: ${snapshot.serverUrl}"
                            else "Nessun server configurato",
                            fontSize = 13.sp,
                            fontFamily = if (snapshot.serverUrl.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = FontWeight.Medium,
                            color = if (snapshot.serverUrl.isNotBlank()) TempoColors.TextPrimary else TempoColors.TextSecondary
                        )
                        if (healthMessage != null) {
                            FamilyCard(
                                containerColor = if (healthOk) TempoColors.SuccessContainer.copy(alpha = 0.8f)
                                else TempoColors.DangerContainer.copy(alpha = 0.8f),
                                borderColor = if (healthOk) TempoColors.Success.copy(alpha = 0.35f)
                                else TempoColors.Danger.copy(alpha = 0.35f)
                            ) {
                                Text(
                                    text = if (healthOk) "✓ $healthMessage" else healthMessage!!,
                                    fontSize = 12.sp,
                                    color = if (healthOk) TempoColors.Success else TempoColors.Danger,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    requirePin {
                                        serverUrlInput = snapshot.serverUrl
                                        verifiedServerUrl = null
                                        healthOk = false
                                        healthMessage = null
                                        editingServer = true
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (snapshot.serverUrl.isNotBlank()) "Cambia server (PIN)" else "Configura server (PIN)")
                            }
                            if (snapshot.serverUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val targetUrl = UrlPolicy.normalizeServerUrl(snapshot.serverUrl)
                                        val vErr = UrlPolicy.validateServerUrl(targetUrl)
                                        if (vErr != null) {
                                            verifiedServerUrl = null
                                            healthOk = false
                                            healthMessage = vErr
                                            return@OutlinedButton
                                        }
                                        checkingServer = true
                                        healthMessage = null
                                        scope.launch {
                                            when (val r = repo.checkServerHealth(targetUrl)) {
                                                is ApiResult.Ok -> {
                                                    verifiedServerUrl = targetUrl
                                                    healthOk = true
                                                    healthMessage = UrlPolicy.formatHealthOkMessage(r.data.app, r.data.version)
                                                }
                                                is ApiResult.Err -> {
                                                    verifiedServerUrl = null
                                                    healthOk = false
                                                    healthMessage = UrlPolicy.mapHealthErrorMessage(r.code, r.message)
                                                }
                                            }
                                            checkingServer = false
                                        }
                                    },
                                    enabled = !checkingServer && !busy
                                ) {
                                    Text(if (checkingServer) "Verifica…" else "Verifica")
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = serverUrlInput,
                            onValueChange = {
                                serverUrlInput = it
                                val nextNorm = UrlPolicy.normalizeServerUrl(it)
                                if (nextNorm != verifiedServerUrl) {
                                    healthOk = false
                                    healthMessage = null
                                }
                            },
                            label = { Text("Indirizzo del tuo server (HTTPS)") },
                            placeholder = { Text(ServerDefaults.PLACEHOLDER_SERVER_URL) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                autoCorrect = false
                            ),
                            isError = serverInputError != null,
                            supportingText = {
                                Text(serverInputError ?: "Esempio: ${ServerDefaults.PLACEHOLDER_SERVER_URL}")
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (healthMessage != null) {
                            FamilyCard(
                                containerColor = if (healthOk) TempoColors.SuccessContainer.copy(alpha = 0.8f)
                                else TempoColors.DangerContainer.copy(alpha = 0.8f),
                                borderColor = if (healthOk) TempoColors.Success.copy(alpha = 0.35f)
                                else TempoColors.Danger.copy(alpha = 0.35f)
                            ) {
                                Text(
                                    text = if (healthOk) "✓ $healthMessage" else healthMessage!!,
                                    fontSize = 12.sp,
                                    color = if (healthOk) TempoColors.Success else TempoColors.Danger,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val targetUrl = UrlPolicy.normalizeServerUrl(serverUrlInput)
                                serverUrlInput = targetUrl
                                val vErr = UrlPolicy.validateServerUrl(targetUrl)
                                if (vErr != null) {
                                    verifiedServerUrl = null
                                    healthOk = false
                                    healthMessage = vErr
                                    return@OutlinedButton
                                }
                                checkingServer = true
                                healthMessage = null
                                scope.launch {
                                    when (val r = repo.checkServerHealth(targetUrl)) {
                                        is ApiResult.Ok -> {
                                            verifiedServerUrl = targetUrl
                                            healthOk = true
                                            healthMessage = UrlPolicy.formatHealthOkMessage(r.data.app, r.data.version)
                                        }
                                        is ApiResult.Err -> {
                                            verifiedServerUrl = null
                                            healthOk = false
                                            healthMessage = UrlPolicy.mapHealthErrorMessage(r.code, r.message)
                                        }
                                    }
                                    checkingServer = false
                                }
                            },
                            enabled = !checkingServer && !busy && serverUrlInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (checkingServer) "Verifica in corso…" else "Verifica server")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    repo.store.setServerUrl(normalizedServerInput)
                                    editingServer = false
                                    isErrorMsg = false
                                    message = "Server di sincronizzazione salvato."
                                },
                                enabled = isEditorServerVerified && !checkingServer,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                            ) { Text("Salva server") }
                            OutlinedButton(
                                onClick = {
                                    editingServer = false
                                    serverUrlInput = snapshot.serverUrl
                                    verifiedServerUrl = null
                                    healthOk = false
                                    healthMessage = null
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Annulla") }
                        }
                    }
                }
            }
        }

        // Gestione codice famiglia
        Text("Famiglia", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (snapshot.isPaired) {
                    Text(
                        "Famiglia collegata",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TempoColors.TextPrimary
                    )
                    if (snapshot.hasFamilyCode) {
                        val displayCode = revealedCode ?: AuthValidation.maskFamilyCode("saved")
                        FamilyCard(
                            containerColor = TempoColors.PrimaryContainer.copy(alpha = 0.45f),
                            borderColor = TempoColors.Primary.copy(alpha = 0.25f)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Codice famiglia",
                                    fontSize = 12.sp,
                                    color = TempoColors.OnPrimaryContainer,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = displayCode,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = TempoColors.TextPrimary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            if (revealedCode != null) {
                                                revealedCode = null
                                            } else {
                                                requirePin {
                                                    val code = repo.getSavedFamilyCode()
                                                    if (code.isNotBlank()) revealedCode = code
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(20.dp)
                                    ) {
                                        Text(if (revealedCode != null) "Nascondi" else "Mostra (PIN)")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            requirePin {
                                                val code = repo.getSavedFamilyCode()
                                                if (code.isNotBlank()) copyToClipboard(code)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(20.dp)
                                    ) {
                                        Text("Copia (PIN)")
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            "Nessun codice famiglia salvato localmente su questo dispositivo. Puoi rigenerarne uno nuovo qui sotto (i dispositivi collegati resteranno attivi).",
                            fontSize = 12.sp,
                            color = TempoColors.TextSecondary
                        )
                    }

                    Text(
                        "Usa il codice famiglia per collegare altri dispositivi nel loro profilo secondario o per ripristinare un PIN dimenticato.",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )

                    OutlinedButton(
                        onClick = { requirePin { showRegenerateConfirm = true } },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Rigenera codice") }

                    OutlinedButton(
                        onClick = { requirePin { showSignOutConfirm = true } },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TempoColors.Danger)
                    ) { Text("Esci da questo dispositivo") }
                } else {
                    val hasServer = snapshot.serverUrl.isNotBlank()
                    Text(
                        if (hasServer) {
                            "Crea una nuova famiglia per sincronizzare categorie e limiti su tutti i dispositivi, oppure inserisci un codice famiglia esistente."
                        } else {
                            "Configura e verifica prima il tuo server nella sezione qui sopra."
                        },
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                    Button(
                        onClick = {
                            requirePin {
                                busy = true
                                isErrorMsg = false
                                scope.launch {
                                    when (val r = repo.createFamily(snapshot.serverUrl, snapshot.deviceName)) {
                                        is ApiResult.Ok -> {
                                            val formatted = AuthValidation.formatFamilyCode(r.data.familyCode) ?: r.data.familyCode
                                            newCodeDialogValue = formatted
                                            isErrorMsg = false
                                            message = "Nuova famiglia creata!"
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
                        enabled = !busy && hasServer,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                    ) { Text(if (busy) "Creazione…" else "Crea una nuova famiglia") }

                    HorizontalDivider(color = TempoColors.Divider)

                    OutlinedTextField(
                        value = familyCodeInput,
                        onValueChange = { familyCodeInput = it },
                        label = { Text("Codice famiglia") },
                        placeholder = { Text("TF-XXXX-XXXX-XXXX") },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrect = false
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            requirePin {
                                if (!AuthValidation.isValidFamilyCode(familyCodeInput)) {
                                    isErrorMsg = true
                                    message = "Inserisci un codice famiglia valido (es. TF-XXXX-XXXX-XXXX)."
                                    return@requirePin
                                }
                                busy = true
                                isErrorMsg = false
                                scope.launch {
                                    when (val r = repo.joinFamily(snapshot.serverUrl, familyCodeInput, snapshot.deviceName)) {
                                        is ApiResult.Ok -> {
                                            familyCodeInput = ""
                                            revealedCode = null
                                            isErrorMsg = false
                                            message = "Dispositivo collegato alla famiglia!"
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
                        enabled = !busy && hasServer,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Collegamento…" else "Collega con codice famiglia") }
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

        // Privacy
        FamilyCard(containerColor = TempoColors.SurfaceVariant) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Privacy e isolamento", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    "L'app raccoglie solo package name, categoria, minuti di utilizzo, stato permessi e un ID dispositivo pseudonimo. Il codice famiglia è cifrato con Android Keystore. Nessun contenuto, nessuna posizione, nessun dato del profilo primario dei genitori.",
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    if (showRegenerateConfirm) {
        AlertDialog(
            onDismissRequest = { showRegenerateConfirm = false },
            containerColor = TempoColors.Surface,
            title = { Text("Rigenerare il codice famiglia?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text("Il codice precedente smetterà subito di funzionare per collegare nuovi dispositivi o ripristinare il PIN. I dispositivi già collegati resteranno connessi.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRegenerateConfirm = false
                        busy = true
                        isErrorMsg = false
                        scope.launch {
                            when (val r = repo.regenerateFamilyCode()) {
                                is ApiResult.Ok -> {
                                    revealedCode = null
                                    newCodeDialogValue = r.data
                                    isErrorMsg = false
                                    message = "Codice famiglia rigenerato."
                                }
                                is ApiResult.Err -> {
                                    isErrorMsg = true
                                    message = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                }
                            }
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                ) { Text("Rigenera") }
            },
            dismissButton = {
                TextButton(onClick = { showRegenerateConfirm = false }) { Text("Annulla") }
            }
        )
    }

    newCodeDialogValue?.let { generatedCode ->
        AlertDialog(
            onDismissRequest = { newCodeDialogValue = null },
            containerColor = TempoColors.Surface,
            title = { Text("Salva il tuo codice famiglia", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Conservalo in un luogo sicuro: ti servirà per collegare altri dispositivi e per ripristinare il PIN genitore. Il server non lo conserva in chiaro.",
                        fontSize = 13.sp,
                        color = TempoColors.TextSecondary
                    )
                    Text(
                        text = generatedCode,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = TempoColors.TextPrimary
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        copyToClipboard(generatedCode)
                        newCodeDialogValue = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                ) { Text("Copia e chiudi") }
            },
            dismissButton = {
                TextButton(onClick = { newCodeDialogValue = null }) { Text("Chiudi") }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = TempoColors.Surface,
            title = { Text("Esci da questo dispositivo?", fontWeight = FontWeight.SemiBold) },
            text = { Text("Il token di questo dispositivo verrà revocato e i dati locali della famiglia rimossi. Potrai ricollegarti in seguito con il codice famiglia.") },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        revealedCode = null
                        editingServer = false
                        verifiedServerUrl = null
                        healthOk = false
                        healthMessage = null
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
