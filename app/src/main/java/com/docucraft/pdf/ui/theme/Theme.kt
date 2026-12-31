package com.docucraft.pdf.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.docucraft.pdf.data.ThemeMode

val BrandCrimson = Color(0xFFD93829)
val BrandCrimsonSoft = Color(0xFFFFE9E6)
val BrandIndigo = Color(0xFF3B5BDB)
val BrandIndigoSoft = Color(0xFFE8EDFF)
val VerifiedEmerald = Color(0xFF15803D)
val VerifiedEmeraldSoft = Color(0xFFDCFCE7)
val CautionAmber = Color(0xFFB45309)
val CautionAmberSoft = Color(0xFFFEF3C7)
val ToolTeal = Color(0xFF0F766E)
val ToolPurple = Color(0xFF7C3AED)
val ToolSlate = Color(0xFF475569)

private val LightColors = lightColorScheme(
    primary = BrandCrimson,
    onPrimary = Color.White,
    primaryContainer = BrandCrimsonSoft,
    onPrimaryContainer = Color(0xFF6E120A),
    secondary = BrandIndigo,
    onSecondary = Color.White,
    secondaryContainer = BrandIndigoSoft,
    onSecondaryContainer = Color(0xFF14276E),
    tertiary = ToolTeal,
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF141926),
    surface = Color.White,
    onSurface = Color(0xFF141926),
    surfaceVariant = Color(0xFFECEFF6),
    onSurfaceVariant = Color(0xFF525D73),
    outline = Color(0xFFD5DCE8),
    outlineVariant = Color(0xFFE5EAF2),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF6B5B),
    onPrimary = Color(0xFF490B04),
    primaryContainer = Color(0xFF6E1B12),
    onPrimaryContainer = Color(0xFFFFDAD5),
    secondary = Color(0xFF8FA7FF),
    onSecondary = Color(0xFF0B1C5C),
    secondaryContainer = Color(0xFF20327A),
    onSecondaryContainer = Color(0xFFDBE2FF),
    tertiary = Color(0xFF5EEAD4),
    background = Color(0xFF0E1118),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF161B26),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF222938),
    onSurfaceVariant = Color(0xFFA0AEC0),
    outline = Color(0xFF333D52),
    outlineVariant = Color(0xFF262E3F),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF5F1515)
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun DocuCraftTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (isDark) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = AppTypography,
        content = content
    )
}
