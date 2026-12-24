package it.mereu.tempofamiglia.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.PinLockoutPolicy
import it.mereu.tempofamiglia.domain.PinVerifyResult
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

@Composable
fun ChildAvatar(name: String, colorHex: String, size: Dp = 44.dp) {
    val bg = parseHexColor(colorHex, MaterialTheme.colorScheme.primary)
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "B"
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .semantics { contentDescription = "Avatar di $name" },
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
    val accent = parseHexColor(colorHex, MaterialTheme.colorScheme.primary)
    val bg = harmonizedCategoryContainer(accent, TempoTheme.extended.isDark)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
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
            contentDescription = "Icona di $label",
            modifier = Modifier
                .size(size)
                .clip(MaterialTheme.shapes.medium)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    containerColor: Color = TempoTheme.extended.cardContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = if (containerColor == TempoTheme.extended.cardContainer) {
        BorderStroke(1.dp, TempoTheme.extended.cardBorder)
    } else null,
    content: @Composable ColumnScope.() -> Unit
) {
    val elevation = if (containerColor == TempoTheme.extended.cardContainer && !TempoTheme.extended.isDark) {
        1.dp
    } else {
        0.dp
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        content = content
    )
}

@Composable
fun ElevatedHeroCard(
    modifier: Modifier = Modifier,
    containerColor: Color = TempoTheme.extended.cardContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    val border = if (containerColor == TempoTheme.extended.cardContainer) {
        BorderStroke(1.dp, TempoTheme.extended.cardBorder)
    } else null
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        content = content
    )
}

@Composable
fun OutlinedSectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = TempoTheme.extended.cardContainer,
    borderColor: Color = TempoTheme.extended.cardBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.outlinedCardColors(
            containerColor = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = backgroundColor,
        contentColor = textColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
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
    size: Dp = 176.dp
) {
    val rawProgress = when {
        limitSeconds == null -> if (usedSeconds > 0) 0.18f else 0f
        limitSeconds <= 0 -> 1f
        else -> (usedSeconds.toFloat() / limitSeconds.toFloat()).coerceIn(0f, 1f)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 450),
        label = "usage_ring_progress"
    )
    Box(
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = "$centerTitle, $centerSubtitle" },
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier.fillMaxSize(),
            color = accentColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeWidth = 14.dp,
            strokeCap = StrokeCap.Round
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Text(
                text = centerTitle,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = centerSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun HorizontalUsageBar(progress: Float, color: Color, height: Dp = 8.dp) {
    val clamped = progress.coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { clamped },
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        strokeCap = StrokeCap.Round,
        drawStopIndicator = {}
    )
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
    val primary = MaterialTheme.colorScheme.primary
    val inactiveBar = MaterialTheme.colorScheme.surfaceContainerHighest
    val activeHistoryBar = primary.copy(alpha = 0.42f)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp)
                .padding(horizontal = 4.dp)
        ) {
            if (entries.isEmpty()) return@Canvas
            val count = entries.size
            val slotW = size.width / count
            val barW = (slotW * (if (showAllLabels) 0.52f else 0.72f)).coerceAtLeast(3.dp.toPx())
            entries.forEachIndexed { idx, (_, secs) ->
                val frac = (secs.toFloat() / maxSeconds.toFloat()).coerceIn(0f, 1f)
                val barH = if (secs <= 0) 4.dp.toPx() else (size.height * frac).coerceAtLeast(6.dp.toPx())
                val x = idx * slotW + (slotW - barW) / 2f
                val y = size.height - barH
                val isLast = highlightLast && idx == entries.lastIndex
                drawRoundRect(
                    color = when {
                        isLast -> primary
                        secs > 0 -> activeHistoryBar
                        else -> inactiveBar
                    },
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            entries.forEachIndexed { idx, (label, secs) ->
                val show = showAllLabels || idx == 0 || idx == entries.lastIndex || idx % labelStep == 0
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (show) label else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (showAllLabels) {
                        Text(
                            text = LimitEngine.formatDuration(secs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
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
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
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
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                val displayedError = if (lockoutSec > 0) {
                    PinLockoutPolicy.formatLockoutMessage(lockoutSec)
                } else {
                    error
                }
                if (displayedError != null) {
                    Text(
                        displayedError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (onForgotPin != null) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onForgotPin()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("PIN dimenticato?")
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
                enabled = lockoutSec <= 0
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
    onVerifyAndSetPin: suspend (familyCode: String, newPin: String) -> ApiResult<Unit>,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var familyCode by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text("Recupera PIN genitore") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isPaired) {
                    Text(
                        "Il recupero del PIN è disponibile solo se hai collegato una famiglia con codice famiglia in Dispositivi. In modalità locale non esiste un bypass del PIN.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "Inserisci il codice famiglia per verificare la proprietà e impostare un nuovo PIN locale su questo dispositivo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = familyCode,
                        onValueChange = { familyCode = it; error = null },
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
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { newPin = it; error = null } },
                        label = { Text("Nuovo PIN (4–6 cifre)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { confirmPin = it; error = null } },
                        label = { Text("Conferma nuovo PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (error != null) {
                        Text(
                            error!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!isPaired) {
                Button(onClick = onDismiss) { Text("Ho capito") }
            } else {
                Button(
                    onClick = {
                        error = null
                        when {
                            !AuthValidation.isValidFamilyCode(familyCode) ->
                                error = "Inserisci un codice famiglia valido (es. TF-XXXX-XXXX-XXXX)."
                            !PinCrypto.isValidPinFormat(newPin) ->
                                error = "Il nuovo PIN deve avere 4–6 cifre."
                            newPin != confirmPin ->
                                error = "I due nuovi PIN non coincidono."
                            else -> {
                                busy = true
                                scope.launch {
                                    when (val r = onVerifyAndSetPin(familyCode, newPin)) {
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
                    enabled = !busy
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
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text("Cambia PIN genitore") },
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
                    shape = MaterialTheme.shapes.medium,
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
                    shape = MaterialTheme.shapes.medium,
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
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                val displayedError = if (lockoutSec > 0) {
                    PinLockoutPolicy.formatLockoutMessage(lockoutSec)
                } else {
                    error
                }
                if (displayedError != null) {
                    Text(
                        displayedError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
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
                enabled = lockoutSec <= 0
            ) {
                Text("Salva PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtraTimeBottomSheet(
    targetName: String,
    onGrant: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var customMinutes by remember { mutableIntStateOf(20) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = TempoTheme.extended.sheetContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Tempo extra per $targetName",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Vale solo per oggi (si azzera automaticamente a mezzanotte, fuso Europe/Rome).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(15, 30, 45).forEach { mins ->
                    FilledTonalButton(
                        onClick = {
                            onGrant(mins)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text("+$mins min", maxLines = 1)
                    }
                }
            }

            SurfaceCard(
                containerColor = TempoTheme.extended.cardNestedContainer,
                border = BorderStroke(1.dp, TempoTheme.extended.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Personalizzato",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "$customMinutes min",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = customMinutes.toFloat(),
                        onValueChange = { customMinutes = ((it / 5f).toInt() * 5).coerceIn(5, 240) },
                        valueRange = 5f..240f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        OutlinedButton(
                            onClick = { if (customMinutes > 5) customMinutes -= 5 },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("−5 min") }
                        OutlinedButton(
                            onClick = { if (customMinutes < 240) customMinutes += 5 },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("+5 min") }
                    }
                }
            }

            Button(
                onClick = {
                    onGrant(customMinutes)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("Aggiungi +$customMinutes min")
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
            ) {
                Text("Chiudi")
            }
        }
    }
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
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
        title = { Text("Permessi e protezione") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Attiva questi permessi SOLO nel profilo secondario della bambina. Il profilo primario dei genitori non viene toccato.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

                SurfaceCard(
                containerColor = TempoTheme.extended.cardNestedContainer,
                border = BorderStroke(1.dp, TempoTheme.extended.cardBorder)
            ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Compatibilità Google Play Protect",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Accessibilità e Amministratore Dispositivo sono stati rimossi nella v1.2 per evitare blocchi antifrode di Play Protect. Il rilevamento usa solo Dati di utilizzo (ritardo tipico ~2–3s); la protezione dalla disinstallazione si affida a Google Family Link e al PIN genitore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                }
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
    val ext = TempoTheme.extended
    val container = if (granted) ext.successContainer else MaterialTheme.colorScheme.errorContainer
    val onContainer = if (granted) ext.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer
    val badgeColor = if (granted) ext.success else MaterialTheme.colorScheme.error

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container)
    ) {
        ListItem(
            headlineContent = {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = onContainer
                )
            },
            supportingContent = {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = onContainer.copy(alpha = 0.85f)
                )
            },
            leadingContent = {
                Icon(
                    imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = if (granted) "Permesso attivo" else "Permesso mancante",
                    tint = badgeColor
                )
            },
            trailingContent = {
                StatusBadge(
                    text = if (granted) "Attivo" else "Attiva",
                    textColor = badgeColor,
                    backgroundColor = MaterialTheme.colorScheme.surfaceContainerLowest
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

fun openServerGuide(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ServerGuideInfo.GUIDE_URL)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

@Composable
fun PersonalServerBenefitsCard(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onOpenGuideFailed: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = TempoTheme.extended

    SurfaceCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = ServerGuideInfo.CARD_TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ServerGuideInfo.BENEFITS.forEach { benefit ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = ext.success,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = benefit,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            FilledTonalButton(
                onClick = {
                    if (!openServerGuide(context)) {
                        onOpenGuideFailed?.invoke()
                    }
                },
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = "${ServerGuideInfo.GUIDE_BUTTON_LABEL}, apre nel browser"
                    }
            ) {
                Text(ServerGuideInfo.GUIDE_BUTTON_LABEL)
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = ServerGuideInfo.LOCAL_MODE_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
