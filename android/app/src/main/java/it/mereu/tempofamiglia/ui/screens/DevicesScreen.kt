package it.mereu.tempofamiglia.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.ServerDefaults
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.OutlinedSectionCard
import it.mereu.tempofamiglia.ui.components.PersonalServerBenefitsCard
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    requirePin: (() -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = TempoTheme.extended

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
        onShowMessage("Codice famiglia copiato negli appunti.")
    }

    fun triggerSync() {
        busy = true
        scope.launch {
            val ok = repo.syncNow()
            busy = false
            if (ok) {
                onShowMessage("Sincronizzazione completata.")
            } else {
                onShowMessage(repo.state.value.syncStatus.lastError ?: "Server non raggiungibile.")
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Dispositivi", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (snapshot.isPaired) {
                        IconButton(
                            onClick = { triggerSync() },
                            enabled = !busy
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Sincronizza ora"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Questo dispositivo
            ElevatedHeroCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ListItem(
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        headlineContent = {
                            Text(snapshot.deviceName, style = MaterialTheme.typography.titleMedium)
                        },
                        supportingContent = {
                            Text(
                                "ID pseudonimo: ${snapshot.deviceId}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingContent = {
                            StatusBadge(
                                text = if (snapshot.isPaired) "Connesso" else "Locale",
                                textColor = if (snapshot.isPaired) ext.onSuccessContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                backgroundColor = if (snapshot.isPaired) ext.successContainer
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )

                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val lastSyncText = if (snapshot.syncStatus.lastSyncAtMs > 0L) {
                            "Ultima sincronizzazione: ${timeFmt.format(Date(snapshot.syncStatus.lastSyncAtMs))}"
                        } else {
                            "Mai sincronizzato con il server."
                        }
                        Text(
                            lastSyncText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (snapshot.isPaired && snapshot.serverUrl.isNotBlank()) {
                            Text(
                                "Server: ${snapshot.serverUrl}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (snapshot.syncStatus.lastError != null) {
                            Text(
                                "Stato connessione: ${snapshot.syncStatus.lastError}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.warning
                            )
                        }
                        val unsyncedCount = snapshot.deltas.count { !it.synced }
                        if (unsyncedCount > 0) {
                            StatusBadge(
                                text = "Coda offline: $unsyncedCount aggiornamenti",
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { requirePin { renameTarget = snapshot.deviceId to snapshot.deviceName } },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rinomina")
                        }
                        Button(
                            onClick = { triggerSync() },
                            enabled = !busy && snapshot.isPaired,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (busy) "Attendi…" else "Sincronizza")
                        }
                    }
                }
            }

            // Server di sincronizzazione
            SectionHeader(title = "Server di sincronizzazione")
            SurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        ServerDefaults.SERVER_EXPLANATION_TEXT,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (snapshot.isPaired) {
                        Text(
                            "Server collegato",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            snapshot.serverUrl,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Text(
                            "Per cambiare server, scollega prima questo dispositivo con «Esci da questo dispositivo».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!editingServer) {
                        Text(
                            if (snapshot.serverUrl.isNotBlank()) "Server impostato: ${snapshot.serverUrl}"
                            else "Nessun server configurato",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = if (snapshot.serverUrl.isNotBlank()) FontFamily.Monospace else FontFamily.Default
                            ),
                            color = if (snapshot.serverUrl.isNotBlank()) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (healthMessage != null) {
                            HealthStatusCard(ok = healthOk, message = healthMessage!!)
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
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(if (snapshot.serverUrl.isNotBlank()) "Cambia server" else "Configura server")
                            }
                            if (snapshot.serverUrl.isNotBlank()) {
                                FilledTonalButton(
                                    onClick = {
                                        val targetUrl = UrlPolicy.normalizeServerUrl(snapshot.serverUrl)
                                        val vErr = UrlPolicy.validateServerUrl(targetUrl)
                                        if (vErr != null) {
                                            verifiedServerUrl = null
                                            healthOk = false
                                            healthMessage = vErr
                                            return@FilledTonalButton
                                        }
                                        checkingServer = true
                                        healthMessage = null
                                        scope.launch {
                                            when (val r = repo.checkServerHealth(targetUrl)) {
                                                is ApiResult.Ok -> {
                                                    verifiedServerUrl = targetUrl
                                                    healthOk = true
                                                    healthMessage = UrlPolicy.formatHealthOkMessage(
                                                        r.data.app,
                                                        r.data.version
                                                    )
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
                                    enabled = !checkingServer && !busy,
                                    modifier = Modifier.heightIn(min = 48.dp)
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
                                autoCorrectEnabled = false
                            ),
                            isError = serverInputError != null,
                            supportingText = {
                                Text(serverInputError ?: "Esempio: ${ServerDefaults.PLACEHOLDER_SERVER_URL}")
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (healthMessage != null) {
                            HealthStatusCard(ok = healthOk, message = healthMessage!!)
                        }
                        FilledTonalButton(
                            onClick = {
                                val targetUrl = UrlPolicy.normalizeServerUrl(serverUrlInput)
                                serverUrlInput = targetUrl
                                val vErr = UrlPolicy.validateServerUrl(targetUrl)
                                if (vErr != null) {
                                    verifiedServerUrl = null
                                    healthOk = false
                                    healthMessage = vErr
                                    return@FilledTonalButton
                                }
                                checkingServer = true
                                healthMessage = null
                                scope.launch {
                                    when (val r = repo.checkServerHealth(targetUrl)) {
                                        is ApiResult.Ok -> {
                                            verifiedServerUrl = targetUrl
                                            healthOk = true
                                            healthMessage = UrlPolicy.formatHealthOkMessage(
                                                r.data.app,
                                                r.data.version
                                            )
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (checkingServer) "Verifica in corso…" else "Verifica server")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    repo.store.setServerUrl(normalizedServerInput)
                                    editingServer = false
                                    onShowMessage("Server di sincronizzazione salvato.")
                                },
                                enabled = isEditorServerVerified && !checkingServer,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) { Text("Salva server") }
                            OutlinedButton(
                                onClick = {
                                    editingServer = false
                                    serverUrlInput = snapshot.serverUrl
                                    verifiedServerUrl = null
                                    healthOk = false
                                    healthMessage = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) { Text("Annulla") }
                        }
                    }
                }
            }

            PersonalServerBenefitsCard(
                enabled = !busy,
                onOpenGuideFailed = {
                    onShowMessage("Nessun browser disponibile su questo profilo. Apri: ${ServerGuideInfo.GUIDE_URL}")
                }
            )

            // Gestione codice famiglia
            SectionHeader(title = "Famiglia")
            SurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (snapshot.isPaired) {
                        Text(
                            "Famiglia collegata",
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (snapshot.hasFamilyCode) {
                            val displayCode = revealedCode ?: AuthValidation.maskFamilyCode("saved")
                            SurfaceCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "Codice famiglia",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = displayCode,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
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
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(if (revealedCode != null) "Nascondi" else "Mostra (PIN)")
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                requirePin {
                                                    val code = repo.getSavedFamilyCode()
                                                    if (code.isNotBlank()) copyToClipboard(code)
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text("Copia (PIN)")
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                "Nessun codice famiglia salvato localmente su questo dispositivo. Puoi rigenerarne uno nuovo qui sotto (i dispositivi collegati resteranno attivi).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            "Usa il codice famiglia per collegare altri dispositivi nel loro profilo secondario o per ripristinare un PIN dimenticato.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedButton(
                            onClick = { requirePin { showRegenerateConfirm = true } },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) { Text("Rigenera codice") }

                        OutlinedButton(
                            onClick = { requirePin { showSignOutConfirm = true } },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) { Text("Esci da questo dispositivo") }
                    } else {
                        val hasServer = snapshot.serverUrl.isNotBlank()
                        Text(
                            if (hasServer) {
                                "Crea una nuova famiglia per sincronizzare categorie e limiti su tutti i dispositivi, oppure inserisci un codice famiglia esistente."
                            } else {
                                "Configura e verifica prima il tuo server nella sezione qui sopra."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                requirePin {
                                    busy = true
                                    scope.launch {
                                        when (val r = repo.createFamily(snapshot.serverUrl, snapshot.deviceName)) {
                                            is ApiResult.Ok -> {
                                                val formatted = AuthValidation.formatFamilyCode(r.data.familyCode)
                                                    ?: r.data.familyCode
                                                newCodeDialogValue = formatted
                                                onShowMessage("Nuova famiglia creata!")
                                            }
                                            is ApiResult.Err -> {
                                                onShowMessage(AuthValidation.mapAuthErrorMessage(r.code, r.message))
                                            }
                                        }
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy && hasServer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) { Text(if (busy) "Creazione…" else "Crea una nuova famiglia") }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        OutlinedTextField(
                            value = familyCodeInput,
                            onValueChange = { familyCodeInput = it },
                            label = { Text("Codice famiglia") },
                            placeholder = { Text("TF-XXXX-XXXX-XXXX") },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false
                            ),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FilledTonalButton(
                            onClick = {
                                requirePin {
                                    if (!AuthValidation.isValidFamilyCode(familyCodeInput)) {
                                        onShowMessage("Inserisci un codice famiglia valido (es. TF-XXXX-XXXX-XXXX).")
                                        return@requirePin
                                    }
                                    busy = true
                                    scope.launch {
                                        when (val r = repo.joinFamily(snapshot.serverUrl, familyCodeInput, snapshot.deviceName)) {
                                            is ApiResult.Ok -> {
                                                familyCodeInput = ""
                                                revealedCode = null
                                                onShowMessage("Dispositivo collegato alla famiglia!")
                                            }
                                            is ApiResult.Err -> {
                                                onShowMessage(AuthValidation.mapAuthErrorMessage(r.code, r.message))
                                            }
                                        }
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy && hasServer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) { Text(if (busy) "Collegamento…" else "Collega con codice famiglia") }
                    }
                }
            }

            // Elenco dispositivi sincronizzati
            SectionHeader(title = "Dispositivi nel gruppo")
            if (snapshot.devices.isEmpty()) {
                SurfaceCard {
                    Text(
                        "Nessun altro dispositivo sincronizzato ancora.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    snapshot.devices.forEach { dev ->
                        val isSelf = dev.deviceId == snapshot.deviceId
                        SurfaceCard {
                            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                                ListItem(
                                    leadingContent = {
                                        Icon(
                                            imageVector = Icons.Rounded.Phone,
                                            contentDescription = null,
                                            tint = if (isSelf) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            dev.deviceName + if (isSelf) " (questo)" else "",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            "Ultimo contatto: ${if (dev.lastSeenAtMs > 0) timeFmt.format(Date(dev.lastSeenAtMs)) else "mai"} · Oggi: ${LimitEngine.formatDuration(dev.todaySeconds)}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    trailingContent = {
                                        if (dev.revokedPermissions.isEmpty()) {
                                            StatusBadge("Protetto", ext.onSuccessContainer, ext.successContainer)
                                        } else {
                                            StatusBadge(
                                                "${dev.revokedPermissions.size} perm. KO",
                                                MaterialTheme.colorScheme.onErrorContainer,
                                                MaterialTheme.colorScheme.errorContainer
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )

                                if (dev.revokedPermissions.isNotEmpty()) {
                                    Text(
                                        "Permessi mancanti/revocati: ${dev.revokedPermissions.joinToString(", ")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }

                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextButton(
                                        onClick = { requirePin { renameTarget = dev.deviceId to dev.deviceName } },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text("Rinomina") }
                                    TextButton(
                                        onClick = { requirePin { removeTarget = dev } },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text(if (isSelf) "Scollega" else "Rimuovi") }
                                }
                            }
                        }
                    }
                }
            }

            // Privacy
            OutlinedSectionCard {
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    headlineContent = {
                        Text("Privacy e isolamento", style = MaterialTheme.typography.titleSmall)
                    },
                    supportingContent = {
                        Text(
                            "L'app raccoglie solo package name, categoria, minuti di utilizzo, stato permessi e un ID dispositivo pseudonimo. Il codice famiglia è cifrato con Android Keystore. Nessun contenuto, nessuna posizione, nessun dato del profilo primario dei genitori.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showRegenerateConfirm) {
        AlertDialog(
            onDismissRequest = { showRegenerateConfirm = false },
            containerColor = TempoTheme.extended.dialogContainer,
            title = { Text("Rigenerare il codice famiglia?") },
            text = {
                Text("Il codice precedente smetterà subito di funzionare per collegare nuovi dispositivi o ripristinare il PIN. I dispositivi già collegati resteranno connessi.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRegenerateConfirm = false
                        busy = true
                        scope.launch {
                            when (val r = repo.regenerateFamilyCode()) {
                                is ApiResult.Ok -> {
                                    revealedCode = null
                                    newCodeDialogValue = r.data
                                    onShowMessage("Codice famiglia rigenerato.")
                                }
                                is ApiResult.Err -> {
                                    onShowMessage(AuthValidation.mapAuthErrorMessage(r.code, r.message))
                                }
                            }
                            busy = false
                        }
                    }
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
            containerColor = TempoTheme.extended.dialogContainer,
            title = { Text("Salva il tuo codice famiglia") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Conservalo in un luogo sicuro: ti servirà per collegare altri dispositivi e per ripristinare il PIN genitore. Il server non lo conserva in chiaro.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = generatedCode,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        copyToClipboard(generatedCode)
                        newCodeDialogValue = null
                    }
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
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Esci da questo dispositivo?") },
            text = {
                Text("Il token di questo dispositivo verrà revocato e i dati locali della famiglia rimossi. Potrai ricollegarti in seguito con il codice famiglia.")
            },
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
                            onShowMessage("Dispositivo scollegato. Modalità locale attiva.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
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
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            title = { Text("Rinomina dispositivo") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Nome dispositivo") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        renameTarget = null
                        scope.launch {
                            when (val r = repo.renameRemoteDevice(devId, newName)) {
                                is ApiResult.Ok -> onShowMessage("Nome aggiornato.")
                                is ApiResult.Err -> onShowMessage("Errore rinomina: ${r.message}")
                            }
                        }
                    }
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
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Rimuovi ${dev.deviceName}?") },
            text = { Text("Il token di questo dispositivo verrà revocato subito.") },
            confirmButton = {
                Button(
                    onClick = {
                        removeTarget = null
                        scope.launch {
                            when (val r = repo.removeRemoteDevice(dev.deviceId)) {
                                is ApiResult.Ok -> onShowMessage("Dispositivo rimosso.")
                                is ApiResult.Err -> onShowMessage("Errore rimozione: ${r.message}")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Rimuovi") }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text("Annulla") }
            }
        )
    }
}

@Composable
private fun HealthStatusCard(ok: Boolean, message: String) {
    val ext = TempoTheme.extended
    val container = if (ok) ext.successContainer else MaterialTheme.colorScheme.errorContainer
    val onContainer = if (ok) ext.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer
    SurfaceCard(containerColor = container, contentColor = onContainer) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = if (ok) "Server verificato" else "Errore server",
                tint = if (ok) ext.success else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = onContainer,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
