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
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.LimitSliderPolicy
import it.mereu.tempofamiglia.domain.LimitValueKind
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.PinVerifyResult
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.harmonizedCategoryContainer
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun ChildAvatar(name: String, colorHex: String, size: Dp = 44.dp) {
    val bg = parseHexColor(colorHex, MaterialTheme.colorScheme.primary)
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P"
    val cd = stringResource(R.string.common_avatar_cd, name)
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .semantics { contentDescription = cd },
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
            "utility" -> {
                val r = w * 0.16f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.28f, h * 0.28f),
                    cornerRadius = CornerRadius(r * 0.4f, r * 0.4f),
                    style = stroke
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.56f, h * 0.16f),
                    size = Size(w * 0.28f, h * 0.28f),
                    cornerRadius = CornerRadius(r * 0.4f, r * 0.4f),
                    style = stroke
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.56f),
                    size = Size(w * 0.28f, h * 0.28f),
                    cornerRadius = CornerRadius(r * 0.4f, r * 0.4f),
                    style = stroke
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.56f, h * 0.56f),
                    size = Size(w * 0.28f, h * 0.28f),
                    cornerRadius = CornerRadius(r * 0.4f, r * 0.4f),
                    style = stroke
                )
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
            contentDescription = stringResource(R.string.common_app_icon_cd, label),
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
    scopeLabel: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val isLightBg = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val titleColor = if (isLightBg) {
        if (!TempoTheme.extended.isDark) TempoTheme.extended.sectionHeaderText else Color(0xFF16191D)
    } else {
        if (TempoTheme.extended.isDark) TempoTheme.extended.sectionHeaderText else Color(0xFFECEEF5)
    }
    val scopeColor = if (isLightBg) {
        if (!TempoTheme.extended.isDark) TempoTheme.extended.sectionHeaderScope else Color(0xFF1A73E8)
    } else {
        if (TempoTheme.extended.isDark) TempoTheme.extended.sectionHeaderScope else Color(0xFFA8C7FA)
    }
    CompositionLocalProvider(LocalContentColor provides titleColor) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = titleColor,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = titleColor,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
                if (!scopeLabel.isNullOrBlank()) {
                    Text(
                        text = scopeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = scopeColor
                        ),
                        color = scopeColor
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
    }
}

@Composable
fun HierarchyRuleBanner(modifier: Modifier = Modifier) {
    OutlinedSectionCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        borderColor = TempoTheme.extended.cardBorder
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.hierarchy_rule_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun DetailPageHeader(
    breadcrumb: String,
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scopeBadge: String? = null,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.size(56.dp),
            contentAlignment = Alignment.Center
        ) {
            icon()
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = breadcrumb,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!scopeBadge.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                StatusBadge(
                    text = scopeBadge,
                    textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                )
            }
            if (extraContent != null) {
                Spacer(Modifier.height(2.dp))
                extraContent()
            }
        }
    }
}

@Composable
fun UnifiedLimitSlider(
    limitMinutes: Int?,
    onLimitChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    unlimitedLabel: String? = null,
    enabled: Boolean = true
) {
    val ext = TempoTheme.extended
    val lastIdx = LimitSliderPolicy.SLIDER_STOPS_MINUTES.lastIndex
    val stopIndex = LimitSliderPolicy.limitToStopIndex(limitMinutes)
    val kind = LimitSliderPolicy.classify(limitMinutes)
    val norm = LimitSliderPolicy.normalizeStoredLimit(limitMinutes)

    val valueBadgeText = when (kind) {
        LimitValueKind.BLOCKED -> stringResource(R.string.limit_slider_blocked_value)
        LimitValueKind.UNLIMITED -> unlimitedLabel ?: stringResource(R.string.limit_slider_unlimited_value)
        LimitValueKind.TIMED -> stringResource(
            R.string.limit_slider_per_day_value,
            LimitEngine.formatDuration((norm ?: 0) * 60)
        )
    }
    val shortValueText = when (kind) {
        LimitValueKind.BLOCKED -> stringResource(R.string.limit_slider_blocked_value)
        LimitValueKind.UNLIMITED -> stringResource(R.string.limit_slider_unlimited_short)
        LimitValueKind.TIMED -> LimitEngine.formatDuration((norm ?: 0) * 60)
    }
    val badgeBg = when (kind) {
        LimitValueKind.BLOCKED -> MaterialTheme.colorScheme.errorContainer
        LimitValueKind.UNLIMITED -> ext.successContainer
        LimitValueKind.TIMED -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeFg = when (kind) {
        LimitValueKind.BLOCKED -> MaterialTheme.colorScheme.onErrorContainer
        LimitValueKind.UNLIMITED -> ext.onSuccessContainer
        LimitValueKind.TIMED -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val canStepDown = enabled && kind != LimitValueKind.BLOCKED
    val canStepUp = enabled && kind != LimitValueKind.UNLIMITED

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
            }
            StatusBadge(
                text = valueBadgeText,
                textColor = badgeFg,
                backgroundColor = badgeBg
            )
        }

        Slider(
            value = stopIndex.toFloat(),
            onValueChange = { raw ->
                val nextIdx = raw.roundToInt().coerceIn(0, lastIdx)
                onLimitChange(LimitSliderPolicy.stopIndexToLimit(nextIdx))
            },
            valueRange = 0f..lastIdx.toFloat(),
            steps = (lastIdx - 1).coerceAtLeast(0),
            enabled = enabled
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.limit_slider_scale_min),
                style = MaterialTheme.typography.labelSmall,
                color = if (kind == LimitValueKind.BLOCKED) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.limit_slider_scale_mid),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.limit_slider_scale_max),
                style = MaterialTheme.typography.labelSmall,
                color = if (kind == LimitValueKind.UNLIMITED) ext.success
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val decCd = stringResource(R.string.limit_slider_decrease_cd)
            val incCd = stringResource(R.string.limit_slider_increase_cd)
            OutlinedButton(
                onClick = { onLimitChange(LimitSliderPolicy.stepDown(limitMinutes)) },
                enabled = canStepDown,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = decCd },
                contentPadding = PaddingValues(horizontal = 18.dp)
            ) {
                Text(stringResource(R.string.common_minus_sign), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = shortValueText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = when (kind) {
                    LimitValueKind.BLOCKED -> MaterialTheme.colorScheme.error
                    LimitValueKind.UNLIMITED -> ext.success
                    LimitValueKind.TIMED -> MaterialTheme.colorScheme.primary
                }
            )
            OutlinedButton(
                onClick = { onLimitChange(LimitSliderPolicy.stepUp(limitMinutes)) },
                enabled = canStepUp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = incCd },
                contentPadding = PaddingValues(horizontal = 18.dp)
            ) {
                Text(stringResource(R.string.common_plus_sign), style = MaterialTheme.typography.titleMedium)
            }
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
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp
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
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 250),
        label = "usage_bar_progress"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
    ) {
        drawRect(color = trackColor, size = size)
        if (animatedProgress > 0f) {
            val minFillPx = if (clamped > 0f) 2.dp.toPx().coerceAtMost(size.width) else 0f
            val fillWidth = (size.width * animatedProgress).coerceAtLeast(minFillPx).coerceIn(0f, size.width)
            drawRect(
                color = color,
                size = Size(width = fillWidth, height = size.height)
            )
        }
    }
}

@Composable
fun PeriodBarChart(
    entries: List<Pair<String, Int>>,
    modifier: Modifier = Modifier,
    highlightLast: Boolean = true
) {
    val maxSeconds = StatsEngine.niceYAxisMaxSeconds(entries.maxOfOrNull { it.second } ?: 0)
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
    isSelfMode: Boolean = false,
    title: String? = null,
    subtitle: String? = null,
    verifyPin: (String) -> PinVerifyResult,
    getLockoutRemainingSeconds: () -> Int,
    onForgotPin: (() -> Unit)? = null,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockoutSec by remember { mutableIntStateOf(getLockoutRemainingSeconds()) }
    val resolvedTitle = title ?: stringResource(
        if (isSelfMode) R.string.pin_verify_title_self else R.string.pin_verify_title_minor
    )
    val resolvedSubtitle = subtitle ?: stringResource(
        if (isSelfMode) R.string.pin_verify_subtitle_self else R.string.pin_verify_subtitle_minor
    )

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
        title = { Text(resolvedTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    resolvedSubtitle,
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
                    label = { Text(stringResource(R.string.pin_input_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    enabled = lockoutSec <= 0,
                    isError = error != null || lockoutSec > 0,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                val displayedError = if (lockoutSec > 0) {
                    UiStrings.pinLockoutMessage(context, lockoutSec)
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
                        Text(stringResource(R.string.pin_forgot))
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
                            UiStrings.pinLockoutMessage(context, result.lockedRemainingSeconds)
                        } else {
                            context.getString(R.string.pin_wrong)
                        }
                        pin = ""
                    }
                },
                enabled = lockoutSec <= 0
            ) {
                Text(stringResource(R.string.common_unlock))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun ForgotPinDialog(
    isPaired: Boolean,
    isSelfMode: Boolean = false,
    onVerifyAndSetPin: suspend (familyCode: String, newPin: String) -> ApiResult<Unit>,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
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
        title = {
            Text(
                stringResource(
                    if (isSelfMode) R.string.pin_forgot_title_self else R.string.pin_forgot_title_minor
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isPaired) {
                    Text(
                        stringResource(R.string.pin_forgot_local_msg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        stringResource(R.string.pin_forgot_paired_msg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = familyCode,
                        onValueChange = { familyCode = it; error = null },
                        label = { Text(stringResource(R.string.onb_group_code_label)) },
                        placeholder = { Text(stringResource(R.string.onb_group_code_placeholder)) },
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
                        label = { Text(stringResource(R.string.pin_new_label)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { confirmPin = it; error = null } },
                        label = { Text(stringResource(R.string.pin_confirm_new_label)) },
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
                Button(onClick = onDismiss) { Text(stringResource(R.string.common_understood)) }
            } else {
                Button(
                    onClick = {
                        error = null
                        when {
                            !AuthValidation.isValidFamilyCode(familyCode) ->
                                error = context.getString(R.string.repo_err_invalid_group_code)
                            !PinCrypto.isValidPinFormat(newPin) ->
                                error = context.getString(R.string.pin_err_new_format)
                            newPin != confirmPin ->
                                error = context.getString(R.string.pin_err_new_mismatch)
                            else -> {
                                busy = true
                                scope.launch {
                                    when (val r = onVerifyAndSetPin(familyCode, newPin)) {
                                        is ApiResult.Ok -> {
                                            onSuccess()
                                            onDismiss()
                                        }
                                        is ApiResult.Err -> {
                                            error = UiStrings.authErrorMessage(context, r.code, r.message)
                                        }
                                    }
                                    busy = false
                                }
                            }
                        }
                    },
                    enabled = !busy
                ) {
                    Text(
                        stringResource(
                            if (busy) R.string.common_verifying else R.string.pin_set_new_button
                        )
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun ChangePinDialog(
    isSelfMode: Boolean = false,
    verifyCurrent: (String) -> PinVerifyResult,
    getLockoutRemainingSeconds: () -> Int,
    onSaveNewPin: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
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
        title = {
            Text(
                stringResource(
                    if (isSelfMode) R.string.pin_change_title_self else R.string.pin_change_title_minor
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) currentPin = it },
                    label = { Text(stringResource(R.string.pin_current_label)) },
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
                    label = { Text(stringResource(R.string.pin_new_label)) },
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
                    label = { Text(stringResource(R.string.pin_confirm_new_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    enabled = lockoutSec <= 0,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                val displayedError = if (lockoutSec > 0) {
                    UiStrings.pinLockoutMessage(context, lockoutSec)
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
                                UiStrings.pinLockoutMessage(context, res.lockedRemainingSeconds)
                            } else {
                                context.getString(R.string.pin_err_current_wrong)
                            }
                        }
                        !PinCrypto.isValidPinFormat(newPin) -> error = context.getString(R.string.pin_err_new_format)
                        newPin != confirmPin -> error = context.getString(R.string.pin_err_new_mismatch)
                        else -> {
                            onSaveNewPin(newPin)
                            onDismiss()
                        }
                    }
                },
                enabled = lockoutSec <= 0
            ) {
                Text(stringResource(R.string.pin_save_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun SetPinDialog(
    onSaveNewPin: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text(stringResource(R.string.pin_set_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.pin_set_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { newPin = it; error = null } },
                    label = { Text(stringResource(R.string.pin_new_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { confirmPin = it; error = null } },
                    label = { Text(stringResource(R.string.pin_confirm_new_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        !PinCrypto.isValidPinFormat(newPin) -> error = context.getString(R.string.pin_err_format)
                        newPin != confirmPin -> error = context.getString(R.string.pin_err_mismatch)
                        else -> {
                            onSaveNewPin(newPin)
                            onDismiss()
                        }
                    }
                }
            ) {
                Text(stringResource(R.string.pin_save_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun RemovePinDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.pin_remove_title)) },
        text = { Text(stringResource(R.string.pin_remove_message)) },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.common_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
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
                    text = stringResource(R.string.extra_time_title, targetName),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.extra_time_subtitle),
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
                        Text(stringResource(R.string.common_plus_minutes, mins), maxLines = 1)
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
                            stringResource(R.string.extra_time_custom),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            stringResource(R.string.common_minutes_label, customMinutes),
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
                        ) { Text(stringResource(R.string.common_minus_5_min)) }
                        OutlinedButton(
                            onClick = { if (customMinutes < 240) customMinutes += 5 },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.common_plus_5_min)) }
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
                Text(stringResource(R.string.extra_time_add_button, customMinutes))
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.common_close))
            }
        }
    }
}

@Composable
fun PermissionsChecklistDialog(
    permissions: PermissionSnapshot,
    isSelfMode: Boolean = false,
    onRefresh: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
        title = { Text(stringResource(R.string.perm_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    stringResource(
                        if (isSelfMode) R.string.perm_dialog_intro_self else R.string.perm_dialog_intro_minor
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                PermissionRow(
                    title = stringResource(R.string.perm_usage_title),
                    description = stringResource(R.string.perm_usage_desc),
                    granted = permissions.usageStats,
                    onClick = { PermissionHelper.openUsageStatsSettings(context) }
                )
                PermissionRow(
                    title = stringResource(R.string.perm_overlay_title),
                    description = stringResource(R.string.perm_overlay_desc),
                    granted = permissions.overlay,
                    onClick = { PermissionHelper.openOverlaySettings(context) }
                )
                PermissionRow(
                    title = stringResource(R.string.perm_notifications_title),
                    description = stringResource(R.string.perm_notifications_desc),
                    granted = permissions.notifications,
                    onClick = {
                        onRequestNotificationPermission()
                        PermissionHelper.openNotificationSettings(context)
                    }
                )
                PermissionRow(
                    title = stringResource(R.string.perm_battery_title),
                    description = stringResource(R.string.perm_battery_desc),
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
                            stringResource(R.string.perm_play_protect_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            stringResource(
                                if (isSelfMode) R.string.perm_play_protect_desc_self
                                else R.string.perm_play_protect_desc_minor
                            ),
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
                Text(stringResource(R.string.common_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onRefresh) { Text(stringResource(R.string.perm_refresh_state)) }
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
                    contentDescription = stringResource(
                        if (granted) R.string.perm_granted_cd else R.string.perm_missing_cd
                    ),
                    tint = badgeColor
                )
            },
            trailingContent = {
                StatusBadge(
                    text = stringResource(if (granted) R.string.perm_active else R.string.perm_enable),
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
    showLocalModeNote: Boolean = true,
    onOpenGuideFailed: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = TempoTheme.extended
    val benefits = remember(context) { UiStrings.serverGuideBenefits(context) }
    val guideLabel = stringResource(R.string.server_guide_button)
    val guideCd = stringResource(R.string.server_guide_button_cd, guideLabel)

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
                    text = stringResource(R.string.server_guide_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                benefits.forEach { benefit ->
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
                    .semantics { contentDescription = guideCd }
            ) {
                Text(guideLabel)
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = stringResource(
                    if (showLocalModeNote) R.string.server_guide_local_note
                    else R.string.server_guide_parent_note
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
