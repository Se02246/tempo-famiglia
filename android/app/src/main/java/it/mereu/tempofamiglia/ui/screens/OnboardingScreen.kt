package it.mereu.tempofamiglia.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.SeedDefaults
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
    val scope = rememberCoroutineScope()
    val snap = repo.state.value

    var childName by remember { mutableStateOf(snap.config.childName) }
    var avatarColor by remember { mutableStateOf(snap.config.avatarColorHex) }
    var deviceName by remember { mutableStateOf(snap.deviceName) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TempoColors.Background)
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
                    "Sincronizzazione automatica",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = TempoColors.OnPrimaryContainer
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Accedi con l'email del genitore (senza password) su tablet e telefoni per condividere automaticamente categorie e limiti. Il profilo primario dei genitori non viene toccato.",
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
                Text("3. Account email (senza password)", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    "Inserisci la stessa email su tutti i dispositivi della famiglia: invieremo un codice monouso di 6 cifre.",
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        error = null
                    },
                    label = { Text("Email genitore") },
                    placeholder = { Text("nome@esempio.it") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!codeSent) {
                    Button(
                        onClick = {
                            error = null
                            infoMessage = null
                            val normalized = AuthValidation.normalizeEmail(email)
                            if (!AuthValidation.isValidEmail(normalized)) {
                                error = "Inserisci un indirizzo email valido."
                                return@Button
                            }
                            busy = true
                            scope.launch {
                                when (val r = repo.requestEmailCode(normalized)) {
                                    is ApiResult.Ok -> {
                                        codeSent = true
                                        infoMessage = "Se l'indirizzo è valido, abbiamo inviato un codice di 6 cifre alla tua email (valido ${r.data / 60} min)."
                                    }
                                    is ApiResult.Err -> {
                                        error = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                    }
                                }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                    ) {
                        Text(if (busy) "Invio in corso…" else "Invia codice", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    if (infoMessage != null) {
                        Text(infoMessage!!, fontSize = 12.sp, color = TempoColors.Success)
                    }
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = {
                            otpCode = AuthValidation.sanitizeOtpInput(it)
                            error = null
                        },
                        label = { Text("Codice a 6 cifre") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            error = null
                            if (!saveProfileAndPin()) return@Button
                            if (!AuthValidation.isValidOtpCode(otpCode)) {
                                error = "Inserisci il codice a 6 cifre ricevuto via email."
                                return@Button
                            }
                            val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
                            busy = true
                            scope.launch {
                                when (val r = repo.verifyEmailCode(email, otpCode, cleanDevice)) {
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
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(25.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                    ) {
                        Text(if (busy) "Verifica in corso…" else "Verifica e collega", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = {
                            codeSent = false
                            otpCode = ""
                            infoMessage = null
                            error = null
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Cambia email o invia nuovo codice")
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
