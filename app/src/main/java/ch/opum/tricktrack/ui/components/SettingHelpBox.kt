package ch.opum.tricktrack.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A help note next to a setting, like a pen annotation on the screen: text in the ink colour and a hand-drawn curly
 * arrow pointing up at the setting it explains. No box. The text uses the normal font on purpose: whole sentences
 * in handwriting were hard to read; handwriting is kept for the short hints ([PencilHelpHint], [OpenSectionHelpNote]).
 */
@Composable
fun SettingHelpBox(
    helpText: String,
    modifier: Modifier = Modifier
) {
    val primaryColor = helpInk

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 4.dp)
    ) {
        Text(
            text = helpText,
            style = MaterialTheme.typography.bodySmall,
            color = primaryColor,
            modifier = Modifier.padding(start = ARROW_ROOM + 8.dp, top = 4.dp, end = 4.dp)
        )

        // Curved arrow from the start of the note, pointing up-right towards the topic
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .padding(start = ARROW_ROOM)
        ) {
            val startX = 0f
            val startY = 8.dp.toPx()

            val cp1x = (-8).dp.toPx()
            val cp1y = 10.dp.toPx()

            val cp2x = (-10).dp.toPx()
            val cp2y = (-6).dp.toPx()

            val tipX = (-2).dp.toPx()
            val tipY = (-14).dp.toPx()

            // Stem: curves out to the left margin, then sweeps up and arcs toward the topic
            val stemPath = Path().apply {
                moveTo(startX, startY)
                cubicTo(cp1x, cp1y, cp2x, cp2y, tipX, tipY)
            }

            drawPath(
                path = stemPath,
                color = primaryColor,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Dynamic arrowhead aligned with the curve tangent, tilted counter-clockwise
            // so both arrow wings are clearly visible and branch symmetrically relative to the curve.
            val dx = tipX - cp2x
            val dy = tipY - cp2y
            val length = hypot(dx, dy)
            if (length > 0f) {
                val rawUx = dx / length
                val rawUy = dy / length

                // Tilt arrowhead ~18 degrees counter-clockwise in screen coordinates
                val tiltRad = Math.toRadians(18.0).toFloat()
                val cosT = cos(tiltRad)
                val sinT = sin(tiltRad)
                val ux = rawUx * cosT + rawUy * sinT
                val uy = -rawUx * sinT + rawUy * cosT

                val bx = -ux
                val by = -uy

                val nx = -by

                val barbLen = 5.5.dp.toPx()
                val barbWidth = 3.5.dp.toPx()

                val leftBarbX = tipX + barbLen * bx + barbWidth * nx
                val leftBarbY = tipY + barbLen * by + barbWidth * bx

                val rightBarbX = tipX + barbLen * bx - barbWidth * nx
                val rightBarbY = tipY + barbLen * by - barbWidth * bx

                val arrowHead = Path().apply {
                    moveTo(leftBarbX, leftBarbY)
                    lineTo(tipX, tipY)
                    lineTo(rightBarbX, rightBarbY)
                }

                drawPath(
                    path = arrowHead,
                    color = primaryColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

/** Room left of the note for the arrow's curl. */
private val ARROW_ROOM = 12.dp
