package it.mereu.tempofamiglia.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.ServerDefaults
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.domain.StepNavState
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.PersonalServerBenefitsCard
import it.mereu.tempofamiglia.ui.components.PredictiveBackEffect
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.components.predictiveBackOffset
import it.mereu.tempofamiglia.ui.components.pushPopContentTransform
import it.mereu.tempofamiglia.ui.components.rememberPredictiveBackState
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.launch

private enum class OnboardingStep {
    PROFILE,
    PIN,
    SERVER,
    JOIN_CODE,
    CREATED_CODE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    repo: AppRepository,
    onCompleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap = repo.state.value
    val ext = TempoTheme.extended

    var stepState by remember { mutableStateOf(StepNavState(listOf(OnboardingStep.PROFILE))) }
    val predictiveBackState = rememberPredictiveBackState()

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

    fun validatePinInputs(): Boolean {
        if (!PinCrypto.isValidPinFormat(pin)) {
            error = "Il PIN deve avere tra 4 e 6 cifre."
            return false
        }
        if (pin != confirmPin) {
            error = "I due PIN non coincidono."
            return false
        }
        return true
    }

    fun saveProfileAndPin(): Boolean {
        if (!validatePinInputs()) return false
        val cleanName = childName.trim().ifEmpty { "Bambina" }
        val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
        repo.store.setPin(pin)
        repo.store.setDeviceName(cleanDevice)
        repo.updateProfile(cleanName, avatarColor, snap.config.warningThresholdMinutes)
        return true
    }

    val currentStep = stepState.current

    PredictiveBackEffect(
        enabled = stepState.canGoBack && !busy,
        currentRouteKey = currentStep,
        state = predictiveBackState,
        onBackCommitted = {
            error = null
            stepState = stepState.pop()
        }
    )

    val topBarTitle = when (currentStep) {
        OnboardingStep.PROFILE -> "Tempo Famiglia"
        OnboardingStep.PIN -> "PIN genitore"
        OnboardingStep.SERVER -> "Server e famiglia"
        OnboardingStep.JOIN_CODE -> "Collega famiglia"
        OnboardingStep.CREATED_CODE -> "Codice famiglia"
    }
    val stepBadge = when (currentStep) {
        OnboardingStep.PROFILE -> "1/3"
        OnboardingStep.PIN -> "2/3"
        OnboardingStep.SERVER -> "3/3"
        OnboardingStep.JOIN_CODE -> "3/3"
        OnboardingStep.CREATED_CODE -> null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = topBarTitle,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    if (stepState.canGoBack) {
                        IconButton(
                            onClick = {
                                if (!busy) {
                                    error = null
                                    stepState = stepState.pop()
                                }
                            },
                            enabled = !busy
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Indietro"
                            )
                        }
                    }
                },
                actions = {
                    if (stepBadge != null) {
                        StatusBadge(
                            text = stepBadge,
                            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            AnimatedContent(
                targetState = stepState,
                contentKey = { it.current },
                transitionSpec = {
                    pushPopContentTransform(
                        direction = targetState.direction,
                        targetZIndex = targetState.zIndex
                    )
                },
                label = "onboarding_step_transition"
            ) { pageState ->
                val step = pageState.current
                val isActiveStep = step == currentStep
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .predictiveBackOffset(
                            state = predictiveBackState,
                            routeKey = step,
                            isActiveRoute = isActiveStep
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (step) {
                        OnboardingStep.PROFILE -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ChildAvatar(name = childName.ifBlank { "B" }, colorHex = avatarColor, size = 56.dp)
                                Spacer(Modifier.width(16.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Benvenuto",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = "Installa solo nel profilo secondario della bambina.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            SurfaceCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "Sincronizzazione con codice famiglia",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = "Crea una famiglia per ottenere un codice univoco oppure inserisci quello già generato per condividere categorie e limiti tra tablet e telefoni. Il profilo primario dei genitori non viene toccato.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusBadge(
                                            text = "1",
                                            textColor = MaterialTheme.colorScheme.onPrimary,
                                            backgroundColor = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Profilo",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    OutlinedTextField(
                                        value = childName,
                                        onValueChange = { childName = it },
                                        label = { Text("Nome della bambina") },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = deviceName,
                                        onValueChange = { deviceName = it },
                                        label = { Text("Nome di questo dispositivo (es. Galaxy Tab S8)") },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "Colore avatar",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SeedDefaults.CATEGORY_COLORS.take(6).forEachIndexed { idx, hex ->
                                            val selected = hex == avatarColor
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .clickable { avatarColor = hex }
                                                    .semantics { contentDescription = "Colore avatar ${idx + 1}" },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(CircleShape)
                                                        .background(parseHexColor(hex))
                                                        .border(
                                                            width = if (selected) 2.5.dp else 0.dp,
                                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                            shape = CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (selected) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = "Selezionato",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    error = null
                                    stepState = stepState.push(OnboardingStep.PIN)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text("Continua")
                            }
                        }

                        OnboardingStep.PIN -> {
                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusBadge(
                                            text = "2",
                                            textColor = MaterialTheme.colorScheme.onPrimary,
                                            backgroundColor = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "PIN genitore locale",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    Text(
                                        text = "Protegge categorie, limiti e app su questo dispositivo (hash salato PBKDF2, mai in chiaro).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = pin,
                                        onValueChange = {
                                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                                pin = it
                                                error = null
                                            }
                                        },
                                        label = { Text("Scegli un PIN (4–6 cifre)") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = confirmPin,
                                        onValueChange = {
                                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                                confirmPin = it
                                                error = null
                                            }
                                        },
                                        label = { Text("Conferma PIN") },
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            if (error != null) {
                                SurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ) {
                                    Text(
                                        text = error!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    error = null
                                    if (validatePinInputs()) {
                                        stepState = stepState.push(OnboardingStep.SERVER)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text("Continua")
                            }
                        }

                        OnboardingStep.SERVER -> {
                            PersonalServerBenefitsCard(
                                enabled = !busy,
                                onOpenGuideFailed = {
                                    error = "Nessun browser disponibile su questo profilo. Apri la guida da un altro dispositivo: ${ServerGuideInfo.GUIDE_URL}"
                                }
                            )

                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusBadge(
                                            text = "3",
                                            textColor = MaterialTheme.colorScheme.onPrimary,
                                            backgroundColor = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Server personale e famiglia",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    Text(
                                        text = ServerDefaults.SERVER_EXPLANATION_TEXT,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                            autoCorrectEnabled = false
                                        ),
                                        isError = serverValidationError != null,
                                        supportingText = {
                                            Text(serverValidationError ?: "Esempio: ${ServerDefaults.PLACEHOLDER_SERVER_URL}")
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    FilledTonalButton(
                                        onClick = {
                                            error = null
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
                                        enabled = !busy && !checkingServer && serverUrlInput.isNotBlank(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    ) {
                                        if (checkingServer) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(if (checkingServer) "Verifica in corso…" else "Verifica server")
                                    }

                                    if (healthMessage != null) {
                                        val container = if (healthOk) ext.successContainer else MaterialTheme.colorScheme.errorContainer
                                        val onContainer = if (healthOk) ext.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer
                                        SurfaceCard(containerColor = container, contentColor = onContainer) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (healthOk) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                                    contentDescription = if (healthOk) "Server verificato" else "Errore server",
                                                    tint = if (healthOk) ext.success else MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Text(
                                                    text = healthMessage!!,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = onContainer,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }

                                    if (!isServerVerified) {
                                        Text(
                                            text = "Verifica prima il tuo server per abilitare creazione o collegamento.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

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
                                                        val formatted = AuthValidation.formatFamilyCode(r.data.familyCode)
                                                            ?: r.data.familyCode
                                                        createdServerUrl = targetUrl
                                                        createdFamilyCode = formatted
                                                        stepState = stepState.replaceRoot(OnboardingStep.CREATED_CODE)
                                                    }
                                                    is ApiResult.Err -> {
                                                        error = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                                    }
                                                }
                                                busy = false
                                            }
                                        },
                                        enabled = !busy && !checkingServer && isServerVerified,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                    ) {
                                        Text(if (busy) "Creazione in corso…" else "Crea una nuova famiglia")
                                    }

                                    FilledTonalButton(
                                        onClick = {
                                            error = null
                                            stepState = stepState.push(OnboardingStep.JOIN_CODE)
                                        },
                                        enabled = !busy && !checkingServer && isServerVerified,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    ) {
                                        Text("Collega con codice famiglia")
                                    }
                                }
                            }

                            if (error != null) {
                                SurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ) {
                                    Text(
                                        text = error!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text("Usa senza account su questo dispositivo")
                            }
                        }

                        OnboardingStep.JOIN_CODE -> {
                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Inserisci codice famiglia",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Server verificato: $normalizedServerUrl",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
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
                                            autoCorrectEnabled = false
                                        ),
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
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
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                    ) {
                                        Text(if (busy) "Collegamento…" else "Collega dispositivo")
                                    }
                                    TextButton(
                                        onClick = {
                                            error = null
                                            stepState = stepState.pop()
                                        },
                                        enabled = !busy,
                                        modifier = Modifier
                                            .align(Alignment.CenterHorizontally)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text("Torna indietro")
                                    }
                                }
                            }

                            if (error != null) {
                                SurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ) {
                                    Text(
                                        text = error!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }

                        OnboardingStep.CREATED_CODE -> {
                            val justCreated = createdFamilyCode.orEmpty()
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Spacer(Modifier.height(8.dp))
                                ChildAvatar(name = childName.ifBlank { "B" }, colorHex = avatarColor, size = 64.dp)
                                Text(
                                    text = "Famiglia creata!",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = "Salva subito questo codice famiglia in un posto sicuro.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                ElevatedHeroCard(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = "Il tuo codice famiglia",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = justCreated,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            textAlign = TextAlign.Center
                                        )
                                        if (createdServerUrl.isNotBlank()) {
                                            Text(
                                                text = "Server collegato: $createdServerUrl",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = { copyToClipboard(justCreated) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.Share,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(if (copiedFeedback) "Codice copiato" else "Copia codice")
                                        }
                                    }
                                }

                                SurfaceCard(
                                    containerColor = ext.warningContainer,
                                    contentColor = ext.onWarningContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Warning,
                                            contentDescription = "Attenzione",
                                            tint = ext.warning
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "Importante: conservalo con cura",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = ext.onWarningContainer
                                            )
                                            Text(
                                                text = "Il server conserva solo l'hash del codice e non può recuperarlo in chiaro. Ti servirà per collegare altri dispositivi e per ripristinare il PIN genitore se dovessi dimenticarlo.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ext.onWarningContainer
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        repo.store.setFirstRunCompleted(true)
                                        onCompleted()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                ) {
                                    Text("Ho salvato il codice, continua")
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}
