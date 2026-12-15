package ch.opum.tricktrack.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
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

/** Corner radius at the outer ends of a connected group (matches `large`). */
val ConnectedOuterCorner: Dp = 20.dp

/** Corner radius between the items of a connected group (matches `extraSmall`). */
val ConnectedInnerCorner: Dp = 8.dp

/** Top and bottom corner radius of item [index] in a group of [count] items shown as one connected block. */
fun connectedCorners(index: Int, count: Int): Pair<Dp, Dp> {
    val top = if (index <= 0) ConnectedOuterCorner else ConnectedInnerCorner
    val bottom = if (index >= count - 1) ConnectedOuterCorner else ConnectedInnerCorner
    return top to bottom
}

/** Shape of item [index] in a group of [count] items shown as one connected block. */
fun connectedShape(index: Int, count: Int): Shape {
    val (top, bottom) = connectedCorners(index, count)
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
