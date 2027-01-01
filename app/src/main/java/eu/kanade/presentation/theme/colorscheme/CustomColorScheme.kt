package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

internal class CustomColorScheme(
    main: Color,
    accent: Color,
) : BaseColorScheme() {

    override val darkScheme = build(main, accent, isDark = true)

    override val lightScheme = build(main, accent, isDark = false)

    private fun build(main: Color, accent: Color, isDark: Boolean): ColorScheme {
        val background = if (isDark) Color(0xFF16191B) else Color.White
        val text = if (isDark) Color(0xFFEEF4FD) else Color(0xFF16191B)
        val base = if (isDark) darkColorScheme() else lightColorScheme()

        fun tint(color: Color, amount: Float) = lerp(background, color, amount)
        fun on(color: Color) = if (color.luminance() > 0.22f) Color(0xFF16191B) else Color.White

        return base.copy(
            primary = main,
            onPrimary = on(main),
            primaryContainer = tint(main, 0.3f),
            onPrimaryContainer = text,
            inversePrimary = main,
            secondary = main,
            onSecondary = on(main),
            secondaryContainer = tint(accent, 0.3f),
            onSecondaryContainer = text,
            tertiary = accent,
            onTertiary = on(accent),
            tertiaryContainer = tint(accent, 0.3f),
            onTertiaryContainer = text,
            background = background,
            onBackground = text,
            surface = background,
            onSurface = text,
            surfaceVariant = tint(main, 0.14f),
            onSurfaceVariant = lerp(text, background, 0.2f),
            surfaceTint = main,
            inverseSurface = text,
            inverseOnSurface = background,
            outline = lerp(text, background, 0.45f),
            outlineVariant = lerp(text, background, 0.75f),
            surfaceContainerLowest = background,
            surfaceContainerLow = tint(main, 0.04f),
            surfaceContainer = tint(main, 0.08f),
            surfaceContainerHigh = tint(main, 0.11f),
            surfaceContainerHighest = tint(main, 0.15f),
        )
    }
}
