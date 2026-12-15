package ch.opum.tricktrack.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.DynamicColor
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeFidelity
import com.google.android.material.color.utilities.TonalPalette

/**
 * The full Material 3 colour scheme from the accent colour (or a special theme's colour), built with Google's Material
 * Color Utilities. The "fidelity" variant keeps the colour's own saturation; backgrounds and cards get light tints of
 * it (dark ones in the dark theme), so text stays readable.
 */
object AccentScheme {

    /** Contrast the accent needs against the background and cards to be used as is (WCAG AA for text). */
    const val EXACT_PRIMARY_MIN_CONTRAST = 4.5f

    private val cache = HashMap<Pair<Int, Boolean>, ColorScheme>()

    fun colorScheme(seed: Color, dark: Boolean): ColorScheme {
        val argb = seed.copy(alpha = 1f).toArgb()
        synchronized(cache) { cache[argb to dark]?.let { return it } }
        return build(argb, dark).also { synchronized(cache) { cache[argb to dark] = it } }
    }

    private fun build(seed: Int, dark: Boolean): ColorScheme {
        val scheme = SchemeFidelity(Hct.fromInt(seed), dark, 0.0)
        val roles = MaterialDynamicColors()
        fun c(role: DynamicColor) = Color(role.getArgb(scheme))

        val surface = c(roles.surface())
        // The chosen colour itself on buttons, switches and highlights when it reads well on the background and on
        // every card shade;
        // otherwise (e.g. pale yellow in the light theme) the scheme's darker or lighter primary.
        val seedColor = Color(seed)
        val backgrounds = listOf(surface, c(roles.background()), c(roles.surfaceContainerHighest()))
        val useSeed = backgrounds.all { calculateContrast(seedColor, it) >= EXACT_PRIMARY_MIN_CONTRAST }
        val primary = if (useSeed) seedColor else c(roles.primary())
        val onPrimary = if (useSeed) {
            if (calculateContrast(Color.White, seedColor) >= calculateContrast(Color.Black, seedColor)) Color.White else Color.Black
        } else c(roles.onPrimary())

        val primaryContainer = c(roles.primaryContainer())
        val onPrimaryContainer = c(roles.onPrimaryContainer())
        val inversePrimary = c(roles.inversePrimary())
        val secondary = c(roles.secondary())
        val onSecondary = c(roles.onSecondary())
        val secondaryContainer = c(roles.secondaryContainer())
        val onSecondaryContainer = c(roles.onSecondaryContainer())
        val tertiary = c(roles.tertiary())
        val onTertiary = c(roles.onTertiary())
        val tertiaryContainer = c(roles.tertiaryContainer())
        val onTertiaryContainer = c(roles.onTertiaryContainer())
        val background = c(roles.background())
        val onBackground = c(roles.onBackground())
        val onSurface = c(roles.onSurface())
        val surfaceVariant = c(roles.surfaceVariant())
        val onSurfaceVariant = c(roles.onSurfaceVariant())
        val inverseSurface = c(roles.inverseSurface())
        val inverseOnSurface = c(roles.inverseOnSurface())
        val error = c(roles.error())
        val onError = c(roles.onError())
        val errorContainer = c(roles.errorContainer())
        val onErrorContainer = c(roles.onErrorContainer())
        val outline = c(roles.outline())
        val outlineVariant = c(roles.outlineVariant())
        val scrim = c(roles.scrim())
        val surfaceBright = c(roles.surfaceBright())
        val surfaceContainer = c(roles.surfaceContainer())
        val surfaceContainerHigh = c(roles.surfaceContainerHigh())
        val surfaceContainerHighest = c(roles.surfaceContainerHighest())
        val surfaceContainerLow = c(roles.surfaceContainerLow())
        val surfaceContainerLowest = c(roles.surfaceContainerLowest())
        val surfaceDim = c(roles.surfaceDim())

        return if (dark) darkColorScheme(
            primary = primary, onPrimary = onPrimary, primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer, inversePrimary = inversePrimary,
            secondary = secondary, onSecondary = onSecondary, secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary, onTertiary = onTertiary, tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background, onBackground = onBackground, surface = surface, onSurface = onSurface,
            surfaceVariant = surfaceVariant, onSurfaceVariant = onSurfaceVariant, surfaceTint = primary,
            inverseSurface = inverseSurface, inverseOnSurface = inverseOnSurface,
            error = error, onError = onError, errorContainer = errorContainer, onErrorContainer = onErrorContainer,
            outline = outline, outlineVariant = outlineVariant, scrim = scrim,
            surfaceBright = surfaceBright, surfaceContainer = surfaceContainer, surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest, surfaceContainerLow = surfaceContainerLow,
            surfaceContainerLowest = surfaceContainerLowest, surfaceDim = surfaceDim,
        ) else lightColorScheme(
            primary = primary, onPrimary = onPrimary, primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer, inversePrimary = inversePrimary,
            secondary = secondary, onSecondary = onSecondary, secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary, onTertiary = onTertiary, tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background, onBackground = onBackground, surface = surface, onSurface = onSurface,
            surfaceVariant = surfaceVariant, onSurfaceVariant = onSurfaceVariant, surfaceTint = primary,
            inverseSurface = inverseSurface, inverseOnSurface = inverseOnSurface,
            error = error, onError = onError, errorContainer = errorContainer, onErrorContainer = onErrorContainer,
            outline = outline, outlineVariant = outlineVariant, scrim = scrim,
            surfaceBright = surfaceBright, surfaceContainer = surfaceContainer, surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest, surfaceContainerLow = surfaceContainerLow,
            surfaceContainerLowest = surfaceContainerLowest, surfaceDim = surfaceDim,
        )
    }

    /** A green for "granted" and "valid", in the tones Material uses for primary, so it fits light and dark. */
    fun success(dark: Boolean): SuccessColors {
        val palette = TonalPalette.fromInt(SUCCESS_SEED)
        fun t(tone: Int) = Color(palette.tone(tone))
        return if (dark) SuccessColors(t(80), t(20), t(30), t(90)) else SuccessColors(t(40), t(100), t(90), t(10))
    }

    private const val SUCCESS_SEED = 0xFF2E7D32.toInt()
}

data class SuccessColors(val success: Color, val onSuccess: Color, val successContainer: Color, val onSuccessContainer: Color)
