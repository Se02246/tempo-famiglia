package it.mereu.tempofamiglia.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.HistoryDay
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.PinLockoutPolicy
import it.mereu.tempofamiglia.domain.PinVerifyResult
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.theme.TempoColors
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlin.math.max

@Composable
fun ChildAvatar(name: String, colorHex: String, size: Dp = 44.dp) {
    val bg = parseHexColor(colorHex, TempoColors.Primary)
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "B"
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            color = Color.White,
            fontSize = (size.value * 0.44f).sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun CategoryGlyph(
    iconKey: String,
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (iconKey) {
            "games" -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.1f, h * 0.28f),
                    size = Size(w * 0.8f, h * 0.46f),
                    cornerRadius = CornerRadius(w * 0.2f, w * 0.2f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.26f, h * 0.51f), Offset(w * 0.42f, h * 0.51f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.43f), Offset(w * 0.34f, h * 0.59f), stroke.width, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.66f, h * 0.46f))
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.75f, h * 0.56f))
            }
            "film" -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.2f),
                    size = Size(w * 0.76f, h * 0.6f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke
                )
                val tri = Path().apply {
                    moveTo(w * 0.44f, h * 0.36f)
                    lineTo(w * 0.66f, h * 0.5f)
                    lineTo(w * 0.44f, h * 0.64f)
                    close()
                }
                drawPath(tri, color = tint)
            }
            "video" -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.1f, h * 0.26f),
                    size = Size(w * 0.58f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke
                )
                val lens = Path().apply {
                    moveTo(w * 0.68f, h * 0.42f)
                    lineTo(w * 0.9f, h * 0.3f)
                    lineTo(w * 0.9f, h * 0.7f)
                    lineTo(w * 0.68f, h * 0.58f)
                    close()
                }
                drawPath(lens, color = tint, style = stroke)
            }
            "music" -> {
                drawCircle(tint, radius = w * 0.13f, center = Offset(w * 0.32f, h * 0.72f))
                drawCircle(tint, radius = w * 0.13f, center = Offset(w * 0.72f, h * 0.64f))
                drawLine(tint, Offset(w * 0.43f, h * 0.7f), Offset(w * 0.43f, h * 0.22f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.83f, h * 0.62f), Offset(w * 0.83f, h * 0.16f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.43f, h * 0.22f), Offset(w * 0.83f, h * 0.16f), stroke.width * 1.2f, StrokeCap.Round)
            }
            "book" -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.18f, h * 0.14f),
                    size = Size(w * 0.64f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
                    style = stroke
                )
                drawLine(tint, Offset(w * 0.34f, h * 0.36f), Offset(w * 0.66f, h * 0.36f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.54f), Offset(w * 0.66f, h * 0.54f), stroke.width, StrokeCap.Round)
            }
            "study" -> {
                val cap = Path().apply {
                    moveTo(w * 0.5f, h * 0.2f)
                    lineTo(w * 0.9f, h * 0.4f)
                    lineTo(w * 0.5f, h * 0.6f)
                    lineTo(w * 0.1f, h * 0.4f)
                    close()
                }
                drawPath(cap, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.26f, h * 0.52f), Offset(w * 0.26f, h * 0.74f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.52f), Offset(w * 0.74f, h * 0.74f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.26f, h * 0.74f), Offset(w * 0.74f, h * 0.74f), stroke.width, StrokeCap.Round)
            }
            "social" -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.18f),
                    size = Size(w * 0.72f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
                    style = stroke
                )
                val tail = Path().apply {
                    moveTo(w * 0.34f, h * 0.7f)
                    lineTo(w * 0.28f, h * 0.86f)
                    lineTo(w * 0.5f, h * 0.7f)
                }
                drawPath(tail, color = tint, style = stroke)
            }
            else -> {
                drawCircle(tint, radius = w * 0.36f, style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.32f), Offset(w * 0.5f, h * 0.5f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.64f, h * 0.58f), stroke.width, StrokeCap.Round)
            }
        }
    }
}

@Composable
fun CategoryIconBadge(iconKey: String, colorHex: String, size: Dp = 42.dp) {
    val accent = parseHexColor(colorHex, TempoColors.Primary)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center
    ) {
        CategoryGlyph(
            iconKey = iconKey,
            tint = accent,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}

@Composable
fun AppIconImage(bitmap: Bitmap?, label: String, size: Dp = 40.dp) {
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = label,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(TempoColors.SurfaceTint),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                fontWeight = FontWeight.Bold,
                color = TempoColors.TextSecondary,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
fun FamilyCard(
    modifier: Modifier = Modifier,
    containerColor: Color = TempoColors.Surface,
    borderColor: Color = TempoColors.Divider,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        content()
    }
}

@Composable
fun StatusPill(text: String, textColor: Color, backgroundColor: Color) {
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = backgroundColor
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun UsageRing(
    usedSeconds: Int,
    limitSeconds: Int?,
    accentColor: Color,
    centerTitle: String,
    centerSubtitle: String,
    size: Dp = 156.dp
) {
    val progress = when {
        limitSeconds == null -> if (usedSeconds > 0) 0.18f else 0f
        limitSeconds <= 0 -> 1f
        else -> (usedSeconds.toFloat() / limitSeconds.toFloat()).coerceIn(0f, 1f)
    }
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val strokePx = 14.dp.toPx()
            drawArc(
                color = TempoColors.SurfaceTint,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerTitle,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = TempoColors.TextPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = centerSubtitle,
                fontSize = 12.sp,
                color = TempoColors.TextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun HorizontalUsageBar(progress: Float, color: Color, height: Dp = 8.dp) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(99.dp))
            .background(TempoColors.SurfaceTint)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(height)
                .clip(RoundedCornerShape(99.dp))
                .background(color)
        )
    }
}

@Composable
fun SevenDayBarChart(days: List<HistoryDay>, modifier: Modifier = Modifier) {
    val maxSeconds = max(60 * 30, days.maxOfOrNull { it.totalSeconds } ?: 0)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .padding(horizontal = 4.dp)
        ) {
            if (days.isEmpty()) return@Canvas
            val count = days.size
            val slotW = size.width / count
            val barW = slotW * 0.48f
            days.forEachIndexed { idx, day ->
                val frac = (day.totalSeconds.toFloat() / maxSeconds.toFloat()).coerceIn(0.03f, 1f)
                val barH = if (day.totalSeconds == 0) 4.dp.toPx() else size.height * frac
                val x = idx * slotW + (slotW - barW) / 2f
                val y = size.height - barH
                val isToday = idx == days.lastIndex
                drawRoundRect(
                    color = if (isToday) TempoColors.Primary else TempoColors.Primary.copy(alpha = 0.28f),
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEach { day ->
                val label = day.dayKey.takeLast(2)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(label, fontSize = 11.sp, color = TempoColors.TextSecondary, fontWeight = FontWeight.Medium)
                    Text(
                        LimitEngine.formatDuration(day.totalSeconds),
                        fontSize = 10.sp,
                        color = TempoColors.TextTertiary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun PeriodBarChart(
    entries: List<Pair<String, Int>>,
    modifier: Modifier = Modifier,
    highlightLast: Boolean = true
) {
    val maxSeconds = max(60 * 15, entries.maxOfOrNull { it.second } ?: 0)
    val showAllLabels = entries.size <= 10
    val labelStep = if (showAllLabels) 1 else (entries.size / 6).coerceAtLeast(1)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .padding(horizontal = 4.dp)
        ) {
            if (entries.isEmpty()) return@Canvas
            val count = entries.size
            val slotW = size.width / count
            val barW = (slotW * (if (showAllLabels) 0.52f else 0.72f)).coerceAtLeast(3.dp.toPx())
            entries.forEachIndexed { idx, (_, secs) ->
                val frac = (secs.toFloat() / maxSeconds.toFloat()).coerceIn(0f, 1f)
                val barH = if (secs <= 0) 3.dp.toPx() else (size.height * frac).coerceAtLeast(5.dp.toPx())
                val x = idx * slotW + (slotW - barW) / 2f
                val y = size.height - barH
                val isLast = highlightLast && idx == entries.lastIndex
                drawRoundRect(
                    color = if (isLast) TempoColors.Primary else TempoColors.Primary.copy(alpha = if (secs > 0) 0.38f else 0.14f),
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            entries.forEachIndexed { idx, (label, secs) ->
                val show = showAllLabels || idx == 0 || idx == entries.lastIndex || idx % labelStep == 0
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        if (show) label else "",
                        fontSize = 10.sp,
                        color = TempoColors.TextSecondary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                    if (showAllLabels) {
                        Text(
                            LimitEngine.formatDuration(secs),
                            fontSize = 9.sp,
                            color = TempoColors.TextTertiary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PinVerifyDialog(
    title: String = "Area genitori",
    subtitle: String = "Inserisci il PIN genitore per modificare le impostazioni.",
    verifyPin: (String) -> PinVerifyResult,
    getLockoutRemainingSeconds: () -> Int,
    onForgotPin: (() -> Unit)? = null,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockoutSec by remember { mutableIntStateOf(getLockoutRemainingSeconds()) }

    LaunchedEffect(lockoutSec) {
        if (lockoutSec > 0) {
            delay(1000L)
            lockoutSec = getLockoutRemainingSeconds()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoColors.Surface,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(subtitle, fontSize = 14.sp, color = TempoColors.TextSecondary)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 6 && it.all { c -> c.isDigit() }) {
                            pin = it
                            if (lockoutSec <= 0) error = null
                        }
                    },
                    label = { Text("PIN (4–6 cifre)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    enabled = lockoutSec <= 0,
                    isError = error != null || lockoutSec > 0,
                    modifier = Modifier.fillMaxWidth()
                )
                val displayedError = if (lockoutSec > 0) {
                    PinLockoutPolicy.formatLockoutMessage(lockoutSec)
                } else {
                    error
                }
                if (displayedError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(displayedError, color = TempoColors.Danger, fontSize = 12.sp)
                }
                if (onForgotPin != null) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            onDismiss()
                            onForgotPin()
                        }
                    ) {
                        Text("PIN dimenticato?", fontSize = 13.sp, color = TempoColors.Primary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = verifyPin(pin)
                    if (result.success) {
                        onSuccess()
                    } else {
                        lockoutSec = result.lockedRemainingSeconds
                        error = if (result.lockedRemainingSeconds > 0) {
                            PinLockoutPolicy.formatLockoutMessage(result.lockedRemainingSeconds)
                        } else {
                            "PIN non corretto. Riprova."
                        }
                        pin = ""
                    }
                },
                enabled = lockoutSec <= 0,
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) {
                Text("Sblocca")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

@Composable
fun ForgotPinDialog(
    isPaired: Boolean,
    accountEmail: String,
    onRequestCode: suspend () -> ApiResult<Int>,
    onVerifyAndSetPin: suspend (code: String, newPin: String) -> ApiResult<Unit>,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var codeSent by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoColors.Surface,
        title = { Text("Recupera PIN genitore", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isPaired || accountEmail.isBlank()) {
                    Text(
                        "Il recupero del PIN tramite email è disponibile solo se hai collegato un account famiglia in Dispositivi. In modalità locale non esiste un bypass del PIN.",
                        fontSize = 13.sp,
                        color = TempoColors.TextSecondary
                    )
                } else if (!codeSent) {
                    Text(
                        "Invieremo un codice temporaneo di 6 cifre all'email dell'account ($accountEmail) valido 10 minuti. Serve solo a impostare un nuovo PIN su questo dispositivo.",
                        fontSize = 13.sp,
                        color = TempoColors.TextSecondary
                    )
                    if (error != null) {
                        Text(error!!, color = TempoColors.Danger, fontSize = 12.sp)
                    }
                } else {
                    if (info != null) {
                        Text(info!!, color = TempoColors.Success, fontSize = 12.sp)
                    }
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = AuthValidation.sanitizeOtpInput(it); error = null },
                        label = { Text("Codice ricevuto via email (6 cifre)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { newPin = it; error = null } },
                        label = { Text("Nuovo PIN (4–6 cifre)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { confirmPin = it; error = null } },
                        label = { Text("Conferma nuovo PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (error != null) {
                        Text(error!!, color = TempoColors.Danger, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (!isPaired || accountEmail.isBlank()) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                ) { Text("Ho capito") }
            } else if (!codeSent) {
                Button(
                    onClick = {
                        busy = true
                        error = null
                        scope.launch {
                            when (val r = onRequestCode()) {
                                is ApiResult.Ok -> {
                                    codeSent = true
                                    info = "Codice inviato a $accountEmail (scade tra ${r.data / 60} min)."
                                }
                                is ApiResult.Err -> {
                                    error = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                }
                            }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                ) { Text(if (busy) "Invio…" else "Invia codice") }
            } else {
                Button(
                    onClick = {
                        error = null
                        when {
                            !AuthValidation.isValidOtpCode(code) -> error = "Inserisci il codice a 6 cifre."
                            !PinCrypto.isValidPinFormat(newPin) -> error = "Il nuovo PIN deve avere 4–6 cifre."
                            newPin != confirmPin -> error = "I due nuovi PIN non coincidono."
                            else -> {
                                busy = true
                                scope.launch {
                                    when (val r = onVerifyAndSetPin(code, newPin)) {
                                        is ApiResult.Ok -> {
                                            onSuccess()
                                            onDismiss()
                                        }
                                        is ApiResult.Err -> {
                                            error = AuthValidation.mapAuthErrorMessage(r.code, r.message)
                                        }
                                    }
                                    busy = false
                                }
                            }
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
                ) { Text(if (busy) "Verifica…" else "Imposta nuovo PIN") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

@Composable
fun ChangePinDialog(
    verifyCurrent: (String) -> PinVerifyResult,
    getLockoutRemainingSeconds: () -> Int,
    onSaveNewPin: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockoutSec by remember { mutableIntStateOf(getLockoutRemainingSeconds()) }

    LaunchedEffect(lockoutSec) {
        if (lockoutSec > 0) {
            delay(1000L)
            lockoutSec = getLockoutRemainingSeconds()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoColors.Surface,
        title = { Text("Cambia PIN genitore", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) currentPin = it },
                    label = { Text("PIN attuale") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    enabled = lockoutSec <= 0,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) newPin = it },
                    label = { Text("Nuovo PIN (4–6 cifre)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    enabled = lockoutSec <= 0,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPin = it },
                    label = { Text("Conferma nuovo PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    enabled = lockoutSec <= 0,
                    modifier = Modifier.fillMaxWidth()
                )
                val displayedError = if (lockoutSec > 0) {
                    PinLockoutPolicy.formatLockoutMessage(lockoutSec)
                } else {
                    error
                }
                if (displayedError != null) {
                    Text(displayedError, color = TempoColors.Danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val res = verifyCurrent(currentPin)
                    when {
                        !res.success -> {
                            lockoutSec = res.lockedRemainingSeconds
                            error = if (res.lockedRemainingSeconds > 0) {
                                PinLockoutPolicy.formatLockoutMessage(res.lockedRemainingSeconds)
                            } else {
                                "Il PIN attuale non è corretto."
                            }
                        }
                        !PinCrypto.isValidPinFormat(newPin) -> error = "Il nuovo PIN deve avere 4–6 cifre."
                        newPin != confirmPin -> error = "I due nuovi PIN non coincidono."
                        else -> {
                            onSaveNewPin(newPin)
                            onDismiss()
                        }
                    }
                },
                enabled = lockoutSec <= 0,
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) {
                Text("Salva PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

@Composable
fun ExtraTimeDialog(
    targetName: String,
    onGrant: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var customMinutes by remember { mutableIntStateOf(20) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoColors.Surface,
        title = { Text("Tempo extra per $targetName", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Vale solo per oggi (si azzera automaticamente a mezzanotte, fuso Europe/Rome).",
                    fontSize = 13.sp,
                    color = TempoColors.TextSecondary
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onGrant(15); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) { Text("+15 min") }
                    OutlinedButton(
                        onClick = { onGrant(30); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) { Text("+30 min") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Personalizzato", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { if (customMinutes > 5) customMinutes -= 5 }) { Text("−") }
                        Text(
                            "$customMinutes m",
                            modifier = Modifier.padding(horizontal = 12.dp),
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(onClick = { if (customMinutes < 240) customMinutes += 5 }) { Text("+") }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onGrant(customMinutes); onDismiss() },
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) {
                Text("Aggiungi +$customMinutes min")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Chiudi") }
        }
    )
}

@Composable
fun PermissionsChecklistDialog(
    permissions: PermissionSnapshot,
    onRefresh: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoColors.Surface,
        title = { Text("Permessi e protezione", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Attiva questi permessi SOLO nel profilo secondario della bambina. Il profilo primario dei genitori non viene toccato.",
                    fontSize = 12.sp,
                    color = TempoColors.TextSecondary
                )

                PermissionRow(
                    title = "Dati di utilizzo",
                    description = "Rileva l'app in primo piano (~2s) e conteggia i minuti usati per categoria.",
                    granted = permissions.usageStats,
                    onClick = { PermissionHelper.openUsageStatsSettings(context) }
                )
                PermissionRow(
                    title = "Sovrapposizione schermo",
                    description = "Permette di mostrare la schermata di blocco quando finisce il tempo.",
                    granted = permissions.overlay,
                    onClick = { PermissionHelper.openOverlaySettings(context) }
                )
                PermissionRow(
                    title = "Notifiche",
                    description = "Mantiene attiva la notifica discreta e invia gli avvisi \"quasi finito\".",
                    granted = permissions.notifications,
                    onClick = {
                        onRequestNotificationPermission()
                        PermissionHelper.openNotificationSettings(context)
                    }
                )
                PermissionRow(
                    title = "Batteria senza restrizioni",
                    description = "Evita che Android (o Samsung One UI) fermi il controllo in background.",
                    granted = permissions.batteryUnrestricted,
                    onClick = { PermissionHelper.openBatteryOptimizationSettings(context) }
                )

                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TempoColors.SurfaceVariant,
                    border = BorderStroke(1.dp, TempoColors.Divider)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Compatibilità Google Play Protect",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TempoColors.TextPrimary
                        )
                        Text(
                            "Accessibilità e Amministratore Dispositivo sono stati rimossi nella v1.2 per evitare blocchi antifrode di Play Protect. Il rilevamento usa solo Dati di utilizzo (ritardo tipico ~2–3s); la protezione dalla disinstallazione si affida a Google Family Link e al PIN genitore.",
                            fontSize = 11.sp,
                            color = TempoColors.TextSecondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onRefresh()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = TempoColors.Primary)
            ) {
                Text("Fatto")
            }
        },
        dismissButton = {
            TextButton(onClick = onRefresh) { Text("Aggiorna stato") }
        }
    )
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(
                1.dp,
                if (granted) TempoColors.Success.copy(alpha = 0.35f) else TempoColors.Danger.copy(alpha = 0.3f),
                RoundedCornerShape(14.dp)
            )
            .background(if (granted) TempoColors.SuccessContainer.copy(alpha = 0.45f) else TempoColors.DangerContainer.copy(alpha = 0.35f))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TempoColors.TextPrimary)
            Text(description, fontSize = 11.sp, color = TempoColors.TextSecondary)
        }
        Spacer(Modifier.width(8.dp))
        StatusPill(
            text = if (granted) "Attivo" else "Attiva",
            textColor = if (granted) TempoColors.Success else TempoColors.Danger,
            backgroundColor = Color.White
        )
    }
}
