package it.mereu.tempofamiglia.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object TempoColors {
    val Primary = Color(0xFF1A73E8)
    val PrimaryDark = Color(0xFF1557B0)
    val PrimaryContainer = Color(0xFFE8F0FE)
    val OnPrimaryContainer = Color(0xFF174EA6)

    val Background = Color(0xFFFFFFFF)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceVariant = Color(0xFFF8F9FA)
    val SurfaceTint = Color(0xFFF1F3F4)
    val Outline = Color(0xFFDADCE0)
    val Divider = Color(0xFFE8EAED)

    val TextPrimary = Color(0xFF202124)
    val TextSecondary = Color(0xFF5F6368)
    val TextTertiary = Color(0xFF80868B)

    val Success = Color(0xFF1E8E3E)
    val SuccessContainer = Color(0xFFE6F4EA)
    val Warning = Color(0xFFE37400)
    val WarningContainer = Color(0xFFFEF7E0)
    val Danger = Color(0xFFD93025)
    val DangerContainer = Color(0xFFFCE8E6)
}

private val TempoLightColorScheme = lightColorScheme(
    primary = TempoColors.Primary,
    onPrimary = Color.White,
    primaryContainer = TempoColors.PrimaryContainer,
    onPrimaryContainer = TempoColors.OnPrimaryContainer,
    secondary = TempoColors.Success,
    onSecondary = Color.White,
    secondaryContainer = TempoColors.SuccessContainer,
    onSecondaryContainer = TempoColors.Success,
    tertiary = TempoColors.Warning,
    error = TempoColors.Danger,
    errorContainer = TempoColors.DangerContainer,
    background = TempoColors.Background,
    onBackground = TempoColors.TextPrimary,
    surface = TempoColors.Surface,
    onSurface = TempoColors.TextPrimary,
    surfaceVariant = TempoColors.SurfaceVariant,
    onSurfaceVariant = TempoColors.TextSecondary,
    outline = TempoColors.Outline
)

private val TempoTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        color = TempoColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        color = TempoColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = TempoColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = TempoColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = TempoColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

private val TempoShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TempoFamigliaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TempoLightColorScheme,
        typography = TempoTypography,
        shapes = TempoShapes,
        content = content
    )
}

fun parseHexColor(hex: String?, fallback: Color = TempoColors.Primary): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        val clean = hex.trim().removePrefix("#")
        val value = when (clean.length) {
            6 -> 0xFF000000L or clean.toLong(16)
            8 -> clean.toLong(16)
            else -> return fallback
        }
        Color(value.toInt())
    } catch (_: Throwable) {
        fallback
    }
}
