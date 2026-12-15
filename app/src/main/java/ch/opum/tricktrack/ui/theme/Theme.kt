package ch.opum.tricktrack.ui.theme

import android.app.Activity
import android.os.Build
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.pow
import kotlin.time.Duration.Companion.minutes

private fun sRgbToLinear(c: Float): Float {
    return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
}

fun calculateLuminance(color: Color): Float {
    return 0.2126f * sRgbToLinear(color.red) + 0.7152f * sRgbToLinear(color.green) + 0.0722f * sRgbToLinear(color.blue)
}

fun calculateContrast(c1: Color, c2: Color): Float {
    val l1 = calculateLuminance(c1)
    val l2 = calculateLuminance(c2)
    val lighter = maxOf(l1, l2)
    val darker = minOf(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/** The accent colour as set in Appearance; 0 means the default purple. */
fun accentColor(accentColorLong: Long): Color =
    if (accentColorLong == 0L) Color(DEFAULT_ACCENT) else Color(accentColorLong.toInt())

const val DEFAULT_ACCENT = 0xFF6750A4L

/** The green for "granted" and "valid" (permission rows, server test), matching the light or dark theme. */
val LocalSuccessColors = staticCompositionLocalOf { AccentScheme.success(dark = false) }

@Composable
fun rememberCurrentHour(): Int {
    val hourState = produceState(initialValue = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        while (true) {
            delay(1.minutes)
            value = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        }
    }
    return hourState.value
}

@Composable
fun TrickTrackTheme(
    themeMode: String = "SYSTEM",
    accentColorHex: Long = 0xFF6750A4L,
    dynamicColor: Boolean = false,
    specialTheme: String = SpecialThemeHelper.THEME_NONE,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemInDarkTheme()
    }
    
    val currentHour = rememberCurrentHour()
    val headerGradient = SpecialThemeHelper.getHeaderGradient(specialTheme, currentHour)

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        specialTheme != SpecialThemeHelper.THEME_NONE ->
            AccentScheme.colorScheme(SpecialThemeHelper.getPrimaryColor(specialTheme, accentColorHex, currentHour), darkTheme)
        else -> AccentScheme.colorScheme(accentColor(accentColorHex), darkTheme)
    }

    val isHeaderBackgroundDark = if (dynamicColor) {
        darkTheme
    } else if (headerGradient != null) {
        SpecialThemeHelper.isGradientDark(headerGradient)
    } else {
        val rawAccent = accentColor(accentColorHex)
        (0.299f * rawAccent.red + 0.587f * rawAccent.green + 0.114f * rawAccent.blue) < 0.6f
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isHeaderBackgroundDark
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    // Material 3 Expressive: springs that settle with a small bounce, one corner scale, and the full type scale.
    CompositionLocalProvider(LocalSuccessColors provides AccentScheme.success(darkTheme)) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = TrickTrackShapes,
            typography = Typography,
            content = content
        )
    }
}
