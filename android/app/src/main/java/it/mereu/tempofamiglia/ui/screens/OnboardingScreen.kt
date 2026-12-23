package it.mereu.tempofamiglia.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.ServerDefaults
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.FamilyCard
import it.mereu.tempofamiglia.ui.theme.TempoColors
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    repo: AppRepository,
    onCompleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap = repo.state.value

    var childName by remember { mutableStateOf(snap.config.childName) }
    var avatarColor by remember { mutableStateOf(snap.config.avatarColorHex) }
    var deviceName by remember { mutableStateOf(snap.deviceName) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var serverUrlInput by remember { mutableStateOf(snap.serverUrl) }
    var verifiedServerUrl by remember { mutableStateOf<String?>(null) }
    var checkingServer by remember { mutableStateOf(false) }
    var healthOk by remember { mutableStateOf(false) }
    var healthMessage by remember { mutableStateOf<String?>(null) }
    var createdServerUrl by remember { mutableStateOf("") }
    var showJoinInput by remember { mutableStateOf(false) }
    var familyCodeInput by remember { mutableStateOf("") }
    var createdFamilyCode by remember { mutableStateOf<String?>(null) }
    var copiedFeedback by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val normalizedServerUrl = UrlPolicy.normalizeServerUrl(serverUrlInput)
    val serverValidationError = if (serverUrlInput.isBlank()) null else UrlPolicy.validateServerUrl(normalizedServerUrl)
    val isServerVerified = verifiedServerUrl != null && verifiedServerUrl == normalizedServerUrl

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Codice famiglia", text))
        copiedFeedback = true
    }

    fun saveProfileAndPin(): Boolean {
        if (!PinCrypto.isValidPinFormat(pin)) {
            error = "Il PIN deve avere tra 4 e 6 cifre."
            return false
        }
        if (pin != confirmPin) {
            error = "I due PIN non coincidono."
            return false
        }
        val cleanName = childName.trim().ifEmpty { "Bambina" }
        val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
        repo.store.setPin(pin)
        repo.store.setDeviceName(cleanDevice)
        repo.updateProfile(cleanName, avatarColor, snap.config.warningThresholdMinutes)
        return true
    }

    // Schermata dedicata dopo la creazione di una nuova famiglia
    val justCreated = createdFamilyCode
    if (justCreated != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TempoColors.Background)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(18.dp))
            ChildAvatar(name = childName.ifBlank { "B" }, colorHex = avatarColor, size = 60.dp)
            Text(
                "Famiglia creata!",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = TempoColors.TextPrimary
            )
            Text(
                "Salva subito questo codice famiglia in un posto sicuro.",
                fontSize = 14.sp,
                color = TempoColors.TextSecondary,
                textAlign = TextAlign.Center
            )

            FamilyCard(
                containerColor = TempoColors.PrimaryContainer.copy(alpha = 0.65f),
                borderColor = TempoColors.Primary.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Il tuo codice famiglia",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TempoColors.OnPrimaryContainer
                    )
                    Text(
                        text = justCreated,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                        color = TempoColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    if (createdServerUrl.isNotBlank()) {
                        Text(
                            text = "Server collegato: $createdServerUrl",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TempoColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                    OutlinedButton(
                        onClick = { copyToClipboard(justCreated) },
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(if (copiedFeedback) "Codice copiato ✓" else "Copia codice")
                    }
                }
            }

            FamilyCard(
                containerColor = TempoColors.WarningContainer.copy(alpha = 0.7f),
                borderColor = TempoColors.Warning.copy(alpha = 0.35f)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Importante: conservalo con cura",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = TempoColors.TextPrimary
                    )
                    Text(
                        "Il server conserva solo l'hash del codice e non può recuperarlo in chiaro. Ti servirà per collegare altri dispositivi e per ripristinare il PIN genitore se dovessi dimenticarlo.",
                        fontSize = 12.sp,
                        color = TempoColors.TextPrimary
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    repo.store.setFirstRunCompleted(true)
                    onCompleted()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(25.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) {
                Text("Ho salvato il codice, continua", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(16.dp))
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChildAvatar(name = childName.ifBlank { "B" }, colorHex = avatarColor, size = 56.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    "Benvenuto in Tempo Famiglia",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TempoColors.TextPrimary
                )
                Text(
                    "Installa solo nel profilo secondario della bambina.",
                    fontSize = 13.sp,
                    color = TempoColors.TextSecondary
                )
            }
        }

        FamilyCard(
            containerColor = TempoColors.PrimaryContainer.copy(alpha = 0.55f),
            borderColor = TempoColors.Primary.copy(alpha = 0.25f)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "Sincronizzazione con codice famiglia",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = TempoColors.OnPrimaryContainer
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Crea una famiglia per ottenere un codice univoco oppure inserisci quello già generato per condividere categorie e limiti tra tablet e telefoni. Il profilo primario dei genitori non viene toccato.",
                    fontSize = 12.sp,
                    color = TempoColors.TextPrimary
                )
            }
        }

        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Profilo", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                OutlinedTextField(
                    value = childName,
                    onValueChange = { childName = it },
                    label = { Text("Nome della bambina") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text("Nome di questo dispositivo (es. Galaxy Tab S8)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Colore avatar", fontSize = 13.sp, color = TempoColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SeedDefaults.CATEGORY_COLORS.take(6).forEach { hex ->
                        val selected = hex == avatarColor
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(hex))
                                .border(
                                    width = if (selected) 3.dp else 0.dp,
                                    color = if (selected) TempoColors.TextPrimary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { avatarColor = hex }
                        )
                    }
                }
            }
        }

        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("2. PIN genitore locale", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    "Protegge categorie, limiti e app su questo dispositivo (hash salato PBKDF2, mai in chiaro).",
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it },
                    label = { Text("Scegli un PIN (4–6 cifre)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPin = it },
                    label = { Text("Conferma PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        FamilyCard {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("3. Server personale e famiglia", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    ServerDefaults.SERVER_EXPLANATION_TEXT,
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )

                OutlinedTextField(
                    value = serverUrlInput,
                    onValueChange = {
                        serverUrlInput = it
                        error = null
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
                    isError = serverValidationError != null,
                    supportingText = {
                        Text(serverValidationError ?: "Esempio: ${ServerDefaults.PLACEHOLDER_SERVER_URL}")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        error = null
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
                    enabled = !busy && !checkingServer && serverUrlInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(23.dp)
                ) {
                    Text(if (checkingServer) "Verifica in corso…" else "Verifica server", fontWeight = FontWeight.SemiBold)
                }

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

                if (!isServerVerified) {
                    Text(
                        "Verifica prima il tuo server per abilitare creazione o collegamento.",
                        fontSize = 12.sp,
                        color = TempoColors.TextSecondary
                    )
                }

                if (!showJoinInput) {
                    Button(
                        onClick = {
                            error = null
                            if (!saveProfileAndPin()) return@Button
                            val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
                            val targetUrl = normalizedServerUrl
                            busy = true
                            scope.launch {
                                when (val r = repo.createFamily(targetUrl, cleanDevice)) {
                                    is ApiResult.Ok -> {
                                        val formatted = AuthValidation.formatFamilyCode(r.data.familyCode) ?: r.data.familyCode
                                        createdServerUrl = targetUrl
                                        createdFamilyCode = formatted
                                    }
                                    is ApiResult.Err -> {
                                        error = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                    }
                                }
                                busy = false
                            }
                        },
                        enabled = !busy && !checkingServer && isServerVerified,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(25.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                    ) {
                        Text(if (busy) "Creazione in corso…" else "Crea una nuova famiglia", fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = {
                            error = null
                            showJoinInput = true
                        },
                        enabled = !busy && !checkingServer && isServerVerified,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text("Collega con codice famiglia", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    OutlinedTextField(
                        value = familyCodeInput,
                        onValueChange = {
                            familyCodeInput = it
                            error = null
                        },
                        label = { Text("Codice famiglia") },
                        placeholder = { Text("TF-XXXX-XXXX-XXXX") },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrect = false
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            error = null
                            if (!saveProfileAndPin()) return@Button
                            if (!AuthValidation.isValidFamilyCode(familyCodeInput)) {
                                error = "Inserisci un codice famiglia valido (es. TF-XXXX-XXXX-XXXX)."
                                return@Button
                            }
                            val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
                            val targetUrl = normalizedServerUrl
                            busy = true
                            scope.launch {
                                when (val r = repo.joinFamily(targetUrl, familyCodeInput, cleanDevice)) {
                                    is ApiResult.Ok -> {
                                        repo.store.setFirstRunCompleted(true)
                                        onCompleted()
                                    }
                                    is ApiResult.Err -> {
                                        error = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                    }
                                }
                                busy = false
                            }
                        },
                        enabled = !busy && !checkingServer && isServerVerified,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(25.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                    ) {
                        Text(if (busy) "Collegamento…" else "Collega dispositivo", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = {
                            showJoinInput = false
                            error = null
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Torna indietro")
                    }
                }
            }
        }

        if (error != null) {
            Text(error!!, color = TempoColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }

        OutlinedButton(
            onClick = {
                error = null
                if (saveProfileAndPin()) {
                    repo.store.setFirstRunCompleted(true)
                    onCompleted()
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(24.dp)
        ) {
            Text("Usa senza account su questo dispositivo")
        }

        Spacer(Modifier.height(16.dp))
    }
}
