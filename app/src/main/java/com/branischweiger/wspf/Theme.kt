package com.branischweiger.wspf

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Inter — как в макете (Segoe UI/Inter/system-ui), вместо дефолтного Roboto. */
private val InterFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** M3-типографика на Inter; заголовок — с трекингом макета (-0.5sp). */
private val WspfTypography: Typography = run {
    val base = Typography()
    fun TextStyle.inter() = copy(fontFamily = InterFamily)
    Typography(
        displayLarge = base.displayLarge.inter(),
        displayMedium = base.displayMedium.inter(),
        displaySmall = base.displaySmall.inter(),
        headlineLarge = base.headlineLarge.inter(),
        headlineMedium = base.headlineMedium.inter().let { it.copy(letterSpacing = (-0.5).sp) },
        headlineSmall = base.headlineSmall.inter(),
        titleLarge = base.titleLarge.inter(),
        titleMedium = base.titleMedium.inter(),
        titleSmall = base.titleSmall.inter(),
        bodyLarge = base.bodyLarge.inter(),
        bodyMedium = base.bodyMedium.inter(),
        bodySmall = base.bodySmall.inter(),
        labelLarge = base.labelLarge.inter(),
        labelMedium = base.labelMedium.inter(),
        labelSmall = base.labelSmall.inter(),
    )
}

/**
 * Фирменная палитра wspf (макет docs/wspf-redesign.fig):
 * тёмно-синий акцент на холодной бумаге, светлая и тёмная темы.
 * Динамический цвет не используем — дизайн утверждён с точными цветами.
 */
private val WspfLightScheme = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEAF1F8),
    onPrimaryContainer = Color(0xFF0D47A1),
    secondary = Color(0xFF5A7184),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEAF1F8),
    onSecondaryContainer = Color(0xFF43596B),
    background = Color(0xFFF2F6FA),
    onBackground = Color(0xFF17364F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17364F),
    surfaceVariant = Color(0xFFEAF1F8),
    onSurfaceVariant = Color(0xFF5A7184),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F6FA),
    outline = Color(0xFFB9C7D3),
    outlineVariant = Color(0xFFDCE5ED),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val WspfDarkScheme = darkColorScheme(
    primary = Color(0xFF64B5F6),
    onPrimary = Color(0xFF08243E),
    primaryContainer = Color(0xFF1C2A38),
    onPrimaryContainer = Color(0xFF6EC1FF),
    secondary = Color(0xFF9FB3C4),
    onSecondary = Color(0xFF1B2A36),
    secondaryContainer = Color(0xFF243441),
    onSecondaryContainer = Color(0xFFC9D8E4),
    background = Color(0xFF0E141B),
    onBackground = Color(0xFFE6EDF4),
    surface = Color(0xFF171F28),
    onSurface = Color(0xFFE6EDF4),
    surfaceVariant = Color(0xFF1C2A38),
    onSurfaceVariant = Color(0xFF8CA0B3),
    surfaceContainer = Color(0xFF1C2A38),
    surfaceContainerLow = Color(0xFF0E141B),
    outline = Color(0xFF3A4A5A),
    outlineVariant = Color(0xFF2A3644),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun PortsForwardsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) WspfDarkScheme else WspfLightScheme,
        typography = WspfTypography,
        content = content,
    )
}