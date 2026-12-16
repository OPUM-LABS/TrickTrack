package ch.opum.tricktrack.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ch.opum.tricktrack.R

/**
 * Caveat (SIL Open Font License, licence in assets/licenses/Caveat-OFL.txt), bundled so the help notes look
 * handwritten on every phone: the system's FontFamily.Cursive depends on the maker and can be a plain font.
 * Loaded from the app, never downloaded at runtime (no request to Google).
 */
val HandwritingFont = FontFamily(
    Font(R.font.caveat, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.caveat, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.caveat, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600)))
)

/** The "pen" the help notes are written with. */
val helpInk: Color
    @Composable @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.primary

/** For short hints only (a few words): longer texts in handwriting are hard to read. Caveat is small for its size. */
val HandwritingTextStyle = TextStyle(
    fontFamily = HandwritingFont,
    fontWeight = FontWeight.Medium,
    fontSize = 18.sp,
    lineHeight = 21.sp
)
