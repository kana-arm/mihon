package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

internal object WebtoonColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFF00D564),
        onPrimary = Color(0xFF00210C),
        primaryContainer = Color(0xFF00B956),
        onPrimaryContainer = Color(0xFF00210C),
        secondary = Color(0xFF00D564),
        onSecondary = Color(0xFF00210C),
        secondaryContainer = Color(0xFF0D3B22),
        onSecondaryContainer = Color(0xFF8CF5B4),
        tertiary = Color(0xFF4BE3A0),
        onTertiary = Color(0xFF00210F),
        background = Color(0xFF0D0D0D),
        onBackground = Color(0xFFF2F2F2),
        surface = Color(0xFF0D0D0D),
        onSurface = Color(0xFFF2F2F2),
        surfaceVariant = Color(0xFF1D201E),
        onSurfaceVariant = Color(0xFFA0A8A2),
        outline = Color(0xFF505852),
        surfaceContainerLowest = Color(0xFF0D0D0D),
        surfaceContainerLow = Color(0xFF121413),
        surfaceContainer = Color(0xFF181B19),
        surfaceContainerHigh = Color(0xFF202421),
        surfaceContainerHighest = Color(0xFF292E2A),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF007A38),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF00D564),
        onPrimaryContainer = Color(0xFF00210C),
        secondary = Color(0xFF007A38),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFC4F5D7),
        onSecondaryContainer = Color(0xFF00210C),
        tertiary = Color(0xFF00875A),
        onTertiary = Color(0xFFFFFFFF),
        background = Color(0xFFFFFFFF),
        onBackground = Color(0xFF141414),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF141414),
        surfaceVariant = Color(0xFFE8EFEA),
        onSurfaceVariant = Color(0xFF505A53),
        outline = Color(0xFF7A847D),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7FAF8),
        surfaceContainer = Color(0xFFF0F5F2),
        surfaceContainerHigh = Color(0xFFE9F0EC),
        surfaceContainerHighest = Color(0xFFE2EBE5),
    )
}
