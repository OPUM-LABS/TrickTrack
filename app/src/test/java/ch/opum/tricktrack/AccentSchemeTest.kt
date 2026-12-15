package ch.opum.tricktrack

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import ch.opum.tricktrack.ui.theme.AccentScheme
import ch.opum.tricktrack.ui.theme.calculateContrast
import com.google.android.material.color.utilities.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

/** The colour scheme built from the accent colour (and the special themes' colours) stays readable. */
class AccentSchemeTest {

    private val seeds = mapOf(
        "default purple" to Color(0xFF6750A4),
        "night" to Color(0xFF1A2A6C),
        "evening" to Color(0xFF8A2387),
        "ocean" to Color(0xFF0099FF),
        "aurora" to Color(0xFF00C9FF),
        "sunset" to Color(0xFFE94057),
        "lime" to Color(0xFF39FF14),
        "yellow" to Color(0xFFFFFF00),
        "cyan" to Color(0xFF00FFFF),
        "pink" to Color(0xFFFF80DF),
        "black" to Color(0xFF000000),
        "white" to Color(0xFFFFFFFF),
    )

    private fun assertReadable(label: String, foreground: Color, background: Color, minimum: Double = 4.5) {
        val contrast = calculateContrast(foreground, background)
        assertTrue("$label: contrast $contrast is below $minimum", contrast >= minimum)
    }

    @Test
    fun everyAccent_keepsTextAndButtonsReadable() {
        for ((name, seed) in seeds) for (dark in listOf(false, true)) {
            val s = AccentScheme.colorScheme(seed, dark)
            val label = "$name ${if (dark) "dark" else "light"}"
            assertReadable("$label primary on surface", s.primary, s.surface)
            assertReadable("$label primary on background", s.primary, s.background)
            assertReadable("$label primary on card", s.primary, s.surfaceContainerHigh)
            assertReadable("$label text on primary", s.onPrimary, s.primary)
            assertReadable("$label text on surface", s.onSurface, s.surface, minimum = 7.0)
            assertReadable("$label secondary text on card", s.onSurfaceVariant, s.surfaceContainerHighest)
            assertReadable("$label text on primary container", s.onPrimaryContainer, s.primaryContainer)
            assertReadable("$label text on error", s.onError, s.error)
        }
    }

    @Test
    fun readableAccent_isUsedExactly() {
        val purple = Color(0xFF6750A4)
        assertEquals(purple.toArgb(), AccentScheme.colorScheme(purple, dark = false).primary.toArgb())
        val ocean = Color(0xFF00C9FF)
        assertEquals(ocean.toArgb(), AccentScheme.colorScheme(ocean, dark = true).primary.toArgb())
    }

    @Test
    fun paleAccentInLightTheme_getsADarkerPrimaryOfTheSameHue() {
        val yellow = Color(0xFFFFFF00)
        val primary = AccentScheme.colorScheme(yellow, dark = false).primary
        assertNotEquals(yellow.toArgb(), primary.toArgb())
        assertSameHue("yellow", yellow, primary)
    }

    @Test
    fun darkTheme_keepsTheAccentHue() {
        for (name in listOf("default purple", "night", "evening", "ocean", "sunset")) {
            val seed = seeds.getValue(name)
            assertSameHue(name, seed, AccentScheme.colorScheme(seed, dark = true).primary)
        }
    }

    @Test
    fun success_isReadableInBothThemes() {
        for (dark in listOf(false, true)) {
            val s = AccentScheme.success(dark)
            assertReadable("text on success", s.onSuccess, s.success)
            assertReadable("text on success container", s.onSuccessContainer, s.successContainer)
            assertReadable("success on surface", s.success, AccentScheme.colorScheme(Color(0xFF6750A4), dark).surface, minimum = 3.0)
        }
    }

    private fun assertSameHue(label: String, a: Color, b: Color) {
        val diff = abs(Hct.fromInt(a.toArgb()).hue - Hct.fromInt(b.toArgb()).hue)
        val wrapped = min(diff, 360 - diff)
        assertTrue("$label: hue moved by $wrapped°", wrapped < 15.0)
    }
}
