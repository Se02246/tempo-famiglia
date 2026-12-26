package it.mereu.tempofamiglia.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class TempoExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val cardContainer: Color,
    val cardNestedContainer: Color,
    val cardBorder: Color,
    val sheetContainer: Color,
    val dialogContainer: Color,
    val navBarContainer: Color,
    val inputContainer: Color,
    val sectionHeaderText: Color,
    val sectionHeaderScope: Color,
    val isDark: Boolean
)

private val LightExtendedColors = TempoExtendedColors(
    success = Color(0xFF137333),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFE6F4EA),
    onSuccessContainer = Color(0xFF0D5324),
    warning = Color(0xFFB06000),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFEF7E0),
    onWarningContainer = Color(0xFF6B3A00),
    cardContainer = Color(0xFFFFFFFF),
    cardNestedContainer = Color(0xFFF1F5FA),
    cardBorder = Color(0xFFC9D3E3),
    sheetContainer = Color(0xFFFFFFFF),
    dialogContainer = Color(0xFFFFFFFF),
    navBarContainer = Color(0xFFFFFFFF),
    inputContainer = Color(0xFFFFFFFF),
    sectionHeaderText = Color(0xFF16191D),
    sectionHeaderScope = Color(0xFF1A73E8),
    isDark = false
)

private val DarkExtendedColors = TempoExtendedColors(
    success = Color(0xFF81C995),
    onSuccess = Color(0xFF06381A),
    successContainer = Color(0xFF154E2A),
    onSuccessContainer = Color(0xFFA8E5B8),
    warning = Color(0xFFFDD663),
    onWarning = Color(0xFF432C00),
    warningContainer = Color(0xFF5C3E00),
    onWarningContainer = Color(0xFFFFE59E),
    cardContainer = Color(0xFF212836),
    cardNestedContainer = Color(0xFF2C3446),
    cardBorder = Color(0xFF364056),
    sheetContainer = Color(0xFF1D2330),
    dialogContainer = Color(0xFF212836),
    navBarContainer = Color(0xFF131720),
    inputContainer = Color(0xFF1D2432),
    sectionHeaderText = Color(0xFFECEEF5),
    sectionHeaderScope = Color(0xFFA8C7FA),
    isDark = true
)

val LocalTempoExtendedColors = staticCompositionLocalOf { LightExtendedColors }

object TempoTheme {
    val extended: TempoExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalTempoExtendedColors.current
}

// Schema colori ufficiale Material Design 3 ancorato al blu identità #1A73E8
private val TempoLightColorScheme = lightColorScheme(
    primary = Color(0xFF1A73E8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF4E5E7A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD8E4FA),
    onSecondaryContainer = Color(0xFF13223A),
    tertiary = Color(0xFF137333),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE6F4EA),
    onTertiaryContainer = Color(0xFF0D5324),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFE6ECF4),
    onBackground = Color(0xFF16191D),
    surface = Color(0xFFE6ECF4),
    onSurface = Color(0xFF16191D),
    surfaceVariant = Color(0xFFDCE3EE),
    onSurfaceVariant = Color(0xFF424752),
    surfaceTint = Color(0xFF1A73E8),
    inverseSurface = Color(0xFF2F3033),
    inverseOnSurface = Color(0xFFF1F0F4),
    inversePrimary = Color(0xFFA8C7FA),
    outline = Color(0xFF646C7C),
    outlineVariant = Color(0xFFC8D2E2),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F6FB),
    surfaceContainer = Color(0xFFE6ECF4),
    surfaceContainerHigh = Color(0xFFDCE4F0),
    surfaceContainerHighest = Color(0xFFCFD9E8)
)

private val TempoDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFFBDC7DC),
    onSecondary = Color(0xFF273141),
    secondaryContainer = Color(0xFF3E4759),
    onSecondaryContainer = Color(0xFFD9E3F8),
    tertiary = Color(0xFF81C995),
    onTertiary = Color(0xFF06381A),
    tertiaryContainer = Color(0xFF154E2A),
    onTertiaryContainer = Color(0xFFA8E5B8),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF080A0E),
    onBackground = Color(0xFFECEEF5),
    surface = Color(0xFF080A0E),
    onSurface = Color(0xFFECEEF5),
    surfaceVariant = Color(0xFF2B3242),
    onSurfaceVariant = Color(0xFFC0C6D5),
    surfaceTint = Color(0xFFA8C7FA),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = Color(0xFF2E3036),
    inversePrimary = Color(0xFF1A73E8),
    outline = Color(0xFF8C94A8),
    outlineVariant = Color(0xFF343D52),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF05070A),
    surfaceContainerLow = Color(0xFF131720),
    surfaceContainer = Color(0xFF191F2B),
    surfaceContainerHigh = Color(0xFF212836),
    surfaceContainerHighest = Color(0xFF2E3648)
)

// Scala tipografica ufficiale Material Design 3 (senza colori hardcoded per light/dark e font scaling)
private val TempoTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

// Scala forme ufficiale Material Design 3
private val TempoShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TempoFamigliaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TempoDarkColorScheme else TempoLightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    CompositionLocalProvider(LocalTempoExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TempoTypography,
            shapes = TempoShapes
        ) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground, content = content)
        }
    }
}

fun parseHexColor(hex: String?, fallback: Color = Color(0xFF1A73E8)): Color {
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

fun harmonizedCategoryContainer(accent: Color, isDark: Boolean): Color =
    accent.copy(alpha = if (isDark) 0.24f else 0.14f)
