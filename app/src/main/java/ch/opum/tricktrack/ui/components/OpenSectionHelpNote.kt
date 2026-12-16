package ch.opum.tricktrack.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.opum.tricktrack.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shown on the settings page while inline help is on but every group is closed: the help notes sit inside the
 * groups, so without this, turning help on seems to do nothing.
 */
@Composable
fun OpenSectionHelpNote(modifier: Modifier = Modifier) {
    val ink = helpInk
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
            .graphicsLayer(rotationZ = -1.5f),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.Bottom
    ) {
        Text(
            text = stringResource(R.string.settings_help_open_section),
            style = HandwritingTextStyle.copy(fontSize = 16.sp),
            color = ink,
            modifier = Modifier.weight(1f, fill = false)
        )
        // Arrow curling from the end of the text down to the groups
        Canvas(modifier = Modifier.size(width = 26.dp, height = 30.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val tipX = w * 0.55f
            val tipY = h - 1.dp.toPx()
            // Last control point: the curve arrives at the tip coming from here.
            val c2x = w * 1.0f
            val c2y = h * 0.45f
            drawPath(
                Path().apply {
                    moveTo(2.dp.toPx(), h * 0.35f)
                    cubicTo(w * 0.7f, h * 0.05f, c2x, c2y, tipX, tipY)
                },
                color = ink,
                style = stroke
            )
            // Arrowhead along the curve's end direction: two strokes, 30° either side of the way back.
            val backAngle = atan2(c2y - tipY, c2x - tipX)
            val spread = Math.toRadians(30.0).toFloat()
            val barb = 7.dp.toPx()
            drawPath(
                Path().apply {
                    moveTo(tipX + barb * cos(backAngle + spread), tipY + barb * sin(backAngle + spread))
                    lineTo(tipX, tipY)
                    lineTo(tipX + barb * cos(backAngle - spread), tipY + barb * sin(backAngle - spread))
                },
                color = ink,
                style = stroke
            )
        }
    }
}
