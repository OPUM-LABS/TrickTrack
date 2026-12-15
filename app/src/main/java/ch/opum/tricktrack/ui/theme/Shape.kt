package ch.opum.tricktrack.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * One corner scale for the whole app: small controls 8 dp, chips and text fields 12 dp, cards 16 dp, large cards
 * 20 dp, sheets and dialogs 28 dp. Material components pick these up by size; own drawing uses MaterialTheme.shapes.
 */
val TrickTrackShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
