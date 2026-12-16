package ch.opum.tricktrack.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A surface snow can settle on: its bounds on screen and the radius of its top corners. */
class SnowSurface(val bounds: Rect, val topCornerPx: Float)

/**
 * The surfaces of the shown screen that snow settles on. Read and written on the main thread only (layout and draw),
 * so plain maps: the overlay redraws every frame anyway.
 */
class SnowObstacleRegistry {
    val obstacles = LinkedHashMap<String, SnowSurface>()
    private val touched = HashSet<String>()

    fun updateObstacle(id: String, surface: SnowSurface) {
        obstacles[id] = surface
    }

    fun removeObstacle(id: String) {
        obstacles.remove(id)
    }

    /** The user touched the surface: its snow falls off. */
    fun clearObstacle(id: String) {
        touched += id
    }

    /** Whether [id] was touched since the last call (and forgets it). */
    fun takeTouched(id: String): Boolean = touched.remove(id)
}

val LocalSnowObstacleRegistry = compositionLocalOf<SnowObstacleRegistry?> { null }

/**
 * Lets snow settle on this element's top edge in winter mode. The snow stays until the element moves (scrolling,
 * a layout change) or is touched. [topCorner] is the radius of the element's top corners, where less snow fits.
 */
@Composable
fun Modifier.snowObstacle(id: String, topCorner: Dp = 20.dp): Modifier {
    val registry = LocalSnowObstacleRegistry.current ?: return this
    val cornerPx = with(LocalDensity.current) { topCorner.toPx() }
    DisposableEffect(id) {
        onDispose {
            registry.removeObstacle(id)
        }
    }
    return this
        .pointerInput(id) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    registry.clearObstacle(id)
                }
            }
        }
        .onGloballyPositioned { coordinates ->
            if (coordinates.isAttached) {
                // boundsInRoot is clipped by the scrolling parents: an element moving under a bar counts as moving.
                registry.updateObstacle(id, SnowSurface(coordinates.boundsInRoot(), cornerPx))
            }
        }
}

private class Snowflake {
    var x = 0f
    var y = 0f
    var radius = 3f
    var speedY = 2f
    var driftAngle = 0f
    var driftSpeed = 0.02f
    var driftAmplitude = 1.2f
    var alpha = 0.8f

    fun reset(width: Float, height: Float, density: Float, startAnywhereY: Boolean = false) {
        x = Random.nextFloat() * width
        y = if (startAnywhereY) Random.nextFloat() * height else -10f - Random.nextFloat() * 30f
        radius = (1.1f + Random.nextFloat() * 1.1f) * density
        speedY = (0.5f + Random.nextFloat() * 0.7f) * density
        driftAngle = Random.nextFloat() * 6.28f
        driftSpeed = 0.015f + Random.nextFloat() * 0.025f
        driftAmplitude = (0.3f + Random.nextFloat() * 0.45f) * density
        alpha = 0.7f + Random.nextFloat() * 0.3f
    }
}

/** The snow lying on one surface: a height for every column along its top edge. */
private class SnowCap(surface: SnowSurface, stepPx: Float) {
    var bounds: Rect = surface.bounds
    var cornerPx: Float = surface.topCornerPx
    val heights = FloatArray(max(2, (surface.bounds.width / stepPx).toInt() + 1))
    var hasSnow = false
    /** -1 while the snow lies; 0..1 while it melts away. */
    var melt = -1f

    val step: Float get() = bounds.width / (heights.size - 1)

    fun columnAt(x: Float): Int = ((x - bounds.left) / step).toInt().coerceIn(0, heights.size - 1)

    fun xOf(i: Int): Float = bounds.left + i * step

    /** Where the surface itself is at column [i]: lower near the rounded corners. */
    fun baseY(i: Int): Float {
        val dx = min(i * step, bounds.width - i * step)
        if (cornerPx <= 0f || dx >= cornerPx) return bounds.top
        val d = cornerPx - dx
        return bounds.top + cornerPx - sqrt(max(0f, cornerPx * cornerPx - d * d))
    }

    /** How much snow fits at column [i] when at most [maxHeight] fits: less towards the edges. */
    fun limit(i: Int, maxHeight: Float): Float {
        val dx = min(i * step, bounds.width - i * step)
        val taperWidth = max(cornerPx, 6f) * 1.3f
        return maxHeight * (dx / taperWidth).coerceIn(0f, 1f)
    }

    fun isAt(surface: SnowSurface): Boolean =
        abs(surface.bounds.top - bounds.top) < 2f &&
            abs(surface.bounds.left - bounds.left) < 2f &&
            abs(surface.bounds.width - bounds.width) < 2f
}

@Composable
fun SnowOverlay(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val registry = LocalSnowObstacleRegistry.current
    val flakes = remember { List(FLAKE_COUNT) { Snowflake() } }
    val caps = remember { HashMap<String, SnowCap>() }
    val initialized = remember { booleanArrayOf(false) }
    var frameTrigger by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { time -> frameTrigger = time }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        // Read frameTrigger so the canvas redraws on every frame.
        if (frameTrigger < 0L) return@Canvas

        if (!initialized[0]) {
            flakes.forEach { it.reset(width, height, density, startAnywhereY = true) }
            initialized[0] = true
        }

        val maxSnowPx = MAX_SNOW.toPx()
        val surfaces = registry?.obstacles ?: emptyMap()
        val headroom = updateCaps(caps, surfaces, registry, maxSnowPx, COLUMN_STEP.toPx(), MIN_ROOM.toPx())
        // The lying snow first: falling flakes pass in front of it, not behind.
        caps.values.forEach { drawCap(it, isDarkTheme) }

        for (flake in flakes) {
            val previousY = flake.y
            flake.driftAngle += flake.driftSpeed
            flake.x += sin(flake.driftAngle) * flake.driftAmplitude
            flake.y += flake.speedY

            if (settle(flake, previousY, caps, headroom)) {
                flake.reset(width, height, density)
                continue
            }
            if (flake.y > height + 20f) flake.reset(width, height, density)
            if (flake.x < -15f) flake.x = width + 15f
            if (flake.x > width + 15f) flake.x = -15f

            drawFlake(flake, isDarkTheme)
        }

    }
}

/**
 * Brings the caps in line with the surfaces: a surface that moved or was touched loses its snow (it melts), one that
 * is gone loses its cap. Returns, per surface, how much snow fits on it: no more than the gap to a surface right
 * above it (connected cards have hardly any).
 */
private fun updateCaps(
    caps: HashMap<String, SnowCap>,
    surfaces: Map<String, SnowSurface>,
    registry: SnowObstacleRegistry?,
    maxSnowPx: Float,
    stepPx: Float,
    minRoomPx: Float,
): Map<String, Float> {
    caps.keys.retainAll(surfaces.keys)
    val headroom = HashMap<String, Float>(surfaces.size)
    for ((id, surface) in surfaces) {
        var cap = caps[id]
        if (cap == null || (cap.melt < 0f && !cap.hasSnow && !cap.isAt(surface))) {
            cap = SnowCap(surface, stepPx)
            caps[id] = cap
        }
        val touched = registry?.takeTouched(id) == true
        if (cap.melt < 0f && cap.hasSnow && (touched || !cap.isAt(surface))) cap.melt = 0f
        if (cap.melt >= 0f) {
            // Melting snow follows its surface while it fades, then a fresh cap starts.
            cap.bounds = surface.bounds
            cap.cornerPx = surface.topCornerPx
            cap.melt += MELT_PER_FRAME
            for (i in cap.heights.indices) cap.heights[i] *= 0.9f
            if (cap.melt >= 1f) caps[id] = SnowCap(surface, stepPx)
        }

        val b = surface.bounds
        var room = min(maxSnowPx, b.top)
        for ((otherId, other) in surfaces) {
            if (otherId == id) continue
            val o = other.bounds
            if (o.left < b.right && o.right > b.left && o.bottom <= b.top + 1f && o.bottom > b.top - maxSnowPx) {
                room = min(room, b.top - o.bottom)
            }
        }
        // A narrow seam (cards shown as one connected block) gets no snow at all.
        headroom[id] = if (room < minRoomPx) 0f else room
    }
    return headroom
}

/** Lets [flake] land on the first surface it falls onto, if snow still fits there. Returns whether it landed. */
private fun settle(flake: Snowflake, previousY: Float, caps: Map<String, SnowCap>, headroom: Map<String, Float>): Boolean {
    for ((id, cap) in caps) {
        if (cap.melt >= 0f) continue
        val b = cap.bounds
        if (flake.x < b.left || flake.x > b.right) continue
        val i = cap.columnAt(flake.x)
        val surfaceY = cap.baseY(i) - cap.heights[i]
        if (previousY > surfaceY || flake.y < surfaceY) continue
        val maxHeight = headroom[id] ?: 0f
        if (cap.heights[i] >= cap.limit(i, maxHeight) - 0.5f) continue // full here: falls past
        if (Random.nextFloat() > LANDING_CHANCE) continue
        addSnow(cap, i, flake.radius, maxHeight)
        return true
    }
    return false
}

/** A small mound around column [center], so the snow grows in soft lumps until the cap is full. */
private fun addSnow(cap: SnowCap, center: Int, flakeRadius: Float, maxHeight: Float) {
    val spread = max(2, (flakeRadius * 5f / cap.step).toInt())
    val peak = flakeRadius * 1.4f
    for (j in -spread..spread) {
        val i = center + j
        if (i !in cap.heights.indices) continue
        val weight = 0.5f * (1f + cos(PI.toFloat() * j / (spread + 1)))
        cap.heights[i] = min(cap.limit(i, maxHeight), cap.heights[i] + peak * weight)
    }
    cap.hasSnow = true
}

private fun DrawScope.drawFlake(flake: Snowflake, isDarkTheme: Boolean) {
    val center = Offset(flake.x, flake.y)
    if (isDarkTheme) {
        drawCircle(DARK_HALO.copy(alpha = flake.alpha * 0.35f), radius = flake.radius * 1.6f, center = center)
        drawCircle(Color.White.copy(alpha = flake.alpha), radius = flake.radius, center = center)
    } else {
        // White on a light screen needs a blue-grey shadow and rim to be seen.
        drawCircle(LIGHT_SHADOW.copy(alpha = flake.alpha * 0.30f), radius = flake.radius * 1.75f, center = center)
        drawCircle(Color.White.copy(alpha = flake.alpha), radius = flake.radius, center = center)
        drawCircle(
            LIGHT_RIM.copy(alpha = flake.alpha * 0.9f),
            radius = flake.radius,
            center = center,
            style = Stroke(width = max(1.2f, flake.radius * 0.3f))
        )
    }
}

private fun DrawScope.drawCap(cap: SnowCap, isDarkTheme: Boolean) {
    if (!cap.hasSnow) return
    val alpha = if (cap.melt >= 0f) (1f - cap.melt).coerceIn(0f, 1f) else 1f
    if (alpha <= 0f) return

    // The rim only where snow lies, not along the bare corners.
    val top = Path()
    val last = cap.heights.size - 1
    var drawing = false
    for (i in 0..last) {
        if (cap.heights[i] > RIM_MIN_HEIGHT) {
            val x = cap.xOf(i)
            val y = cap.baseY(i) - cap.heights[i]
            if (drawing) top.lineTo(x, y) else top.moveTo(x, y)
            drawing = true
        } else {
            drawing = false
        }
    }

    val fill = Path().apply {
        moveTo(cap.xOf(0), cap.baseY(0) - cap.heights[0])
        for (i in 1..last) lineTo(cap.xOf(i), cap.baseY(i) - cap.heights[i])
        for (i in last downTo 0) lineTo(cap.xOf(i), cap.baseY(i))
        close()
    }
    if (isDarkTheme) {
        drawPath(fill, Color.White.copy(alpha = 0.92f * alpha))
    } else {
        drawPath(fill, LIGHT_SNOW.copy(alpha = alpha))
        drawPath(top, LIGHT_RIM.copy(alpha = 0.55f * alpha), style = Stroke(width = 1.3f * density))
    }
}

private const val FLAKE_COUNT = 70
private const val LANDING_CHANCE = 0.6f
private const val MELT_PER_FRAME = 0.06f
private const val RIM_MIN_HEIGHT = 1.5f
private val MAX_SNOW = 7.dp
private val COLUMN_STEP = 1.5.dp
private val MIN_ROOM = 4.dp

private val DARK_HALO = Color(0xFFE1F5FE)
private val LIGHT_SHADOW = Color(0xFF5F7898)
private val LIGHT_RIM = Color(0xFF7D93B2)
private val LIGHT_SNOW = Color(0xFFFBFDFF)
