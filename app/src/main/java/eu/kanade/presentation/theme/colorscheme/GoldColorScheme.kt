package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal object GoldColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFFFB800),
        onPrimary = Color(0xFF1A1200),
        primaryContainer = Color(0xFFFFA000),
        onPrimaryContainer = Color(0xFF1A1200),
        secondary = Color(0xFFFFB800),
        onSecondary = Color(0xFF1A1200),
        secondaryContainer = Color(0xFF3A2C0A),
        onSecondaryContainer = Color(0xFFFFD978),
        tertiary = Color(0xFFFF9800),
        onTertiary = Color(0xFF1F1100),
        background = Color(0xFF0A0A0A),
        onBackground = Color(0xFFF2F2F2),
        surface = Color(0xFF0A0A0A),
        onSurface = Color(0xFFF2F2F2),
        surfaceVariant = Color(0xFF1F1D1A),
        onSurfaceVariant = Color(0xFFA8A39A),
        outline = Color(0xFF5C564C),
        surfaceContainerLowest = Color(0xFF0A0A0A),
        surfaceContainerLow = Color(0xFF121110),
        surfaceContainer = Color(0xFF1A1816),
        surfaceContainerHigh = Color(0xFF22201D),
        surfaceContainerHighest = Color(0xFF2B2824),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF8A5A00),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFB800),
        onPrimaryContainer = Color(0xFF1A1200),
        secondary = Color(0xFF8A5A00),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFE7A8),
        onSecondaryContainer = Color(0xFF2A1C00),
        tertiary = Color(0xFFB35F00),
        onTertiary = Color(0xFFFFFFFF),
        background = Color(0xFFFFFBF4),
        onBackground = Color(0xFF1E1B16),
        surface = Color(0xFFFFFBF4),
        onSurface = Color(0xFF1E1B16),
        surfaceVariant = Color(0xFFF1E7D5),
        onSurfaceVariant = Color(0xFF5E574A),
        outline = Color(0xFF8A8272),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFCF5E9),
        surfaceContainer = Color(0xFFF7EFE0),
        surfaceContainerHigh = Color(0xFFF1E9D9),
        surfaceContainerHighest = Color(0xFFEBE2D1),
    )
}
