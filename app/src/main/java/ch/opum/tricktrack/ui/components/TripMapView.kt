package ch.opum.tricktrack.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.toColorInt
import ch.opum.tricktrack.R
import ch.opum.tricktrack.GeocoderHelper
import ch.opum.tricktrack.TripApplication
import ch.opum.tricktrack.data.repository.DistanceRepository
import ch.opum.tricktrack.util.PolylineUtils
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.math.abs

val LocalMapTheme = compositionLocalOf { "AUTO" }

private val DarkMapColorFilter: ColorMatrixColorFilter by lazy {
    // Inverts luminance while rotating hue by 180° so features retain their natural colors:
    // - Highways and primary roads stay warm amber/orange
    // - Water bodies stay deep navy/slate blue
    // - Forests and parks stay deep evergreen
    // - Land and buildings invert into a modern dark slate/charcoal background (#222224)
    val colorMatrix = ColorMatrix(
        floatArrayOf(
             0.49f, -1.22f, -0.12f, 0f, 235f,
            -0.36f, -0.37f, -0.12f, 0f, 238f,
            -0.36f, -1.22f,  0.73f, 0f, 245f,
                0f,     0f,     0f, 1f,   0f
        )
    )
    ColorMatrixColorFilter(colorMatrix)
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun TripMapView(
    startLat: Double?,
    startLon: Double?,
    endLat: Double?,
    endLon: Double?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    startAddress: String? = null,
    endAddress: String? = null,
    routePolyline: String? = null,
    isInteractive: Boolean = false,
    mapTheme: String = LocalMapTheme.current,
    onRouteCalculated: ((String) -> Unit)? = null,
    onResolvedCoords: ((Double, Double, Double, Double, String?) -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isAppDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isMapDark = when (mapTheme) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isAppDark
    }

    remember {
        Configuration.getInstance().userAgentValue = context.packageName
        true
    }

    fun isValidCoord(lat: Double?, lon: Double?): Boolean {
        return lat != null && lon != null && (abs(lat) > 0.001 || abs(lon) > 0.001)
    }

    fun validPoint(lat: Double?, lon: Double?): GeoPoint? =
        if (lat != null && lon != null && isValidCoord(lat, lon)) GeoPoint(lat, lon) else null

    var resolvedStart by remember(startLat, startLon, startAddress) {
        mutableStateOf(validPoint(startLat, startLon))
    }
    var resolvedEnd by remember(endLat, endLon, endAddress) {
        mutableStateOf(validPoint(endLat, endLon))
    }

    var osrmPoints by remember(startLat, startLon, endLat, endLon, routePolyline) { mutableStateOf<List<GeoPoint>?>(null) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var lastHandledRecenter by remember { mutableIntStateOf(0) }

    // Asynchronously resolve missing coordinates or route geometries
    LaunchedEffect(startLat, startLon, endLat, endLon, startAddress, endAddress, routePolyline) {
        val geocoder = GeocoderHelper(context)
        // "Pending address (Offline)" is no place: searching for it would put a wrong point on the map.
        val resolver = (context.applicationContext as TripApplication).pendingAddressResolver

        var sPoint = resolvedStart
        if (sPoint == null && !startAddress.isNullOrBlank() && !resolver.isPendingAddress(startAddress)) {
            val coords = geocoder.getCoordinatesFromAddress(startAddress)
            if (coords != null && isValidCoord(coords.first, coords.second)) {
                sPoint = GeoPoint(coords.first, coords.second)
                resolvedStart = sPoint
            }
        }

        var ePoint = resolvedEnd
        if (ePoint == null && !endAddress.isNullOrBlank() && !resolver.isPendingAddress(endAddress)) {
            val coords = geocoder.getCoordinatesFromAddress(
                address = endAddress,
                biasLat = sPoint?.latitude,
                biasLon = sPoint?.longitude
            )
            if (coords != null && isValidCoord(coords.first, coords.second)) {
                ePoint = GeoPoint(coords.first, coords.second)
                resolvedEnd = ePoint
            }
        }

        if (sPoint != null && isValidCoord(sPoint.latitude, sPoint.longitude) && ePoint != null && isValidCoord(ePoint.latitude, ePoint.longitude)) {
            if (routePolyline.isNullOrBlank()) {
                val repository = DistanceRepository(context)
                val roadPoints = if (sPoint != ePoint) {
                    repository.getOsrmRouteGeometry(sPoint.latitude, sPoint.longitude, ePoint.latitude, ePoint.longitude)
                } else null

                if (!roadPoints.isNullOrEmpty()) {
                    osrmPoints = roadPoints
                    val encoded = PolylineUtils.encode(roadPoints)
                    onRouteCalculated?.invoke(encoded)
                    onResolvedCoords?.invoke(sPoint.latitude, sPoint.longitude, ePoint.latitude, ePoint.longitude, encoded)
                } else {
                    onResolvedCoords?.invoke(sPoint.latitude, sPoint.longitude, ePoint.latitude, ePoint.longitude, null)
                }
            } else if (!isValidCoord(startLat, startLon) || !isValidCoord(endLat, endLon)) {
                onResolvedCoords?.invoke(sPoint.latitude, sPoint.longitude, ePoint.latitude, ePoint.longitude, routePolyline)
            }
        }
    }

    val startPoint = resolvedStart
    val endPoint = resolvedEnd ?: startPoint

    if (startPoint == null && endPoint == null) {
        return
    }

    val isOnline = rememberIsNetworkAvailable(context)
    var isMapReady by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = shape,
        border = border
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        isTilesScaledToDpi = false
                        tilesScaleFactor = 1.0f
                        setMultiTouchControls(isInteractive)
                        isClickable = isInteractive
                        isFocusable = isInteractive

                        if (isInteractive) {
                            setOnTouchListener { v, event ->
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                                if (event.action == MotionEvent.ACTION_UP) {
                                    v.performClick()
                                }
                                false
                            }
                        }
                    }
                },
                update = { mapView ->
                    mapView.onResume()
                    mapView.overlays.clear()

                    if (isMapDark) {
                        mapView.overlayManager.tilesOverlay.setColorFilter(DarkMapColorFilter)
                        mapView.overlayManager.tilesOverlay.loadingBackgroundColor = "#121212".toColorInt()
                        mapView.overlayManager.tilesOverlay.loadingLineColor = "#2C2C2C".toColorInt()
                    } else {
                        mapView.overlayManager.tilesOverlay.setColorFilter(null)
                        mapView.overlayManager.tilesOverlay.loadingBackgroundColor = "#E0E0E0".toColorInt()
                        mapView.overlayManager.tilesOverlay.loadingLineColor = "#CCCCCC".toColorInt()
                    }

                    val linePoints = mutableListOf<GeoPoint>()

                    // Priority 1: Decoded recorded GPS polyline
                    if (!routePolyline.isNullOrBlank()) {
                        val decoded = PolylineUtils.decode(routePolyline)
                        if (decoded.isNotEmpty()) {
                            linePoints.addAll(decoded)
                        }
                    }

                    // Priority 2: Fetched OSRM road geometry
                    val fetchedPoints = osrmPoints
                    if (linePoints.isEmpty() && !fetchedPoints.isNullOrEmpty()) {
                        linePoints.addAll(fetchedPoints)
                    }

                    // Priority 3: Fallback straight line between start and end
                    if (linePoints.isEmpty()) {
                        startPoint?.let { linePoints.add(it) }
                        endPoint?.let { if (it != startPoint) linePoints.add(it) }
                    }

                    // Add Start Marker
                    val effectiveStart = linePoints.firstOrNull() ?: startPoint
                    if (effectiveStart != null) {
                        val startMarker = Marker(mapView).apply {
                            position = effectiveStart
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            title = "Start"
                            icon = createMapPinDrawable(context, if (isMapDark) "#4CAF50".toColorInt() else "#2E7D32".toColorInt())
                            infoWindow = null
                        }
                        mapView.overlays.add(startMarker)
                    }

                    // Add End Marker
                    val effectiveEnd = linePoints.lastOrNull() ?: endPoint
                    if (effectiveEnd != null && effectiveEnd != effectiveStart) {
                        val endMarker = Marker(mapView).apply {
                            position = effectiveEnd
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            title = "End"
                            icon = createMapPinDrawable(context, if (isMapDark) "#EF5350".toColorInt() else "#C62828".toColorInt())
                            infoWindow = null
                        }
                        mapView.overlays.add(endMarker)
                    }

                    // Draw Route Polyline
                    if (linePoints.size >= 2) {
                        val line = Polyline(mapView).apply {
                            setPoints(linePoints)
                            outlinePaint.color = if (isMapDark) Color(0xFF00B0FF).toArgb() else Color(0xFF1976D2).toArgb()
                            outlinePaint.strokeWidth = 8f
                            infoWindow = null
                        }
                        mapView.overlays.add(line)

                        // Compute Bounding Box
                        val lats = linePoints.map { it.latitude }
                        val lons = linePoints.map { it.longitude }
                        val maxLat = lats.maxOrNull() ?: (startPoint?.latitude ?: 0.0)
                        val minLat = lats.minOrNull() ?: (startPoint?.latitude ?: 0.0)
                        val maxLon = lons.maxOrNull() ?: (startPoint?.longitude ?: 0.0)
                        val minLon = lons.minOrNull() ?: (startPoint?.longitude ?: 0.0)

                        val box = BoundingBox(maxLat + 0.003, maxLon + 0.003, minLat - 0.003, minLon - 0.003)
                        val shouldAnimate = recenterTrigger > lastHandledRecenter
                        if (shouldAnimate) {
                            lastHandledRecenter = recenterTrigger
                        }

                        val applyZoom = {
                            if (mapView.width > 0 && mapView.height > 0) {
                                mapView.zoomToBoundingBox(box, shouldAnimate)
                                isMapReady = true
                            }
                        }

                        if (mapView.isLaidOut && mapView.width > 0 && mapView.height > 0) {
                            mapView.post { applyZoom() }
                        } else {
                            mapView.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                                override fun onLayoutChange(
                                    v: View?,
                                    left: Int, top: Int, right: Int, bottom: Int,
                                    oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
                                ) {
                                    if (mapView.width > 0 && mapView.height > 0) {
                                        mapView.removeOnLayoutChangeListener(this)
                                        mapView.post { applyZoom() }
                                    }
                                }
                            })
                        }
                    } else if (effectiveStart != null) {
                        val applyCenter = {
                            if (recenterTrigger > lastHandledRecenter) {
                                lastHandledRecenter = recenterTrigger
                                mapView.controller.animateTo(effectiveStart)
                            } else {
                                mapView.controller.setZoom(15.0)
                                mapView.controller.setCenter(effectiveStart)
                            }
                            isMapReady = true
                        }

                        if (mapView.isLaidOut && mapView.width > 0 && mapView.height > 0) {
                            mapView.post { applyCenter() }
                        } else {
                            mapView.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                                override fun onLayoutChange(
                                    v: View?,
                                    left: Int, top: Int, right: Int, bottom: Int,
                                    oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
                                ) {
                                    if (mapView.width > 0 && mapView.height > 0) {
                                        mapView.removeOnLayoutChangeListener(this)
                                        mapView.post { applyCenter() }
                                    }
                                }
                            })
                        }
                    }

                    mapView.invalidate()
                }
            )

            if (!isOnline) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Map,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.map_offline_placeholder),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else if (!isMapReady) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.5.dp
                        )
                    }
                }
            }

            // Transparent overlay for non-interactive mini-maps to handle tap and list scrolling
            if (!isInteractive && onClick != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable { onClick.invoke() }
                )
            }

            if (isInteractive) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ) {
                    IconButton(
                        onClick = { recenterTrigger++ },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = stringResource(R.string.action_recenter_map),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            if (isInteractive && onRefresh != null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ) {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.action_refresh_map),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberIsNetworkAvailable(context: Context): Boolean {
    var isOnline by remember { mutableStateOf(isNetworkAvailable(context)) }

    DisposableEffect(context) {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                isOnline = true
            }

            override fun onLost(network: Network) {
                isOnline = isNetworkAvailable(context)
            }
        }

        if (connectivityManager != null) {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            try {
                connectivityManager.registerNetworkCallback(request, callback)
            } catch (_: Exception) {
                isOnline = isNetworkAvailable(context)
            }
        }

        onDispose {
            try {
                connectivityManager?.unregisterNetworkCallback(callback)
            } catch (_: Exception) {}
        }
    }

    return isOnline
}

private fun isNetworkAvailable(context: Context): Boolean {
    val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = connectivityManager.activeNetwork ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

private fun createMapPinDrawable(context: Context, colorInt: Int): Drawable {
    val density = context.resources.displayMetrics.density
    val size = (32 * density).toInt()
    val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    val cx = size / 2f
    val cy = size * 0.38f
    val radius = size * 0.34f

    // 1. Draw pin head background (white border)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(cx, cy, radius, paint)

    // 2. Draw pin head fill (colored)
    paint.color = colorInt
    canvas.drawCircle(cx, cy, radius * 0.82f, paint)

    // 3. Draw center white dot
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(cx, cy, radius * 0.35f, paint)

    // 4. Draw pointer tip
    val path = Path().apply {
        moveTo(cx - radius * 0.45f, cy + radius * 0.45f)
        lineTo(cx, size.toFloat() - 1f)
        lineTo(cx + radius * 0.45f, cy + radius * 0.45f)
        close()
    }
    paint.color = colorInt
    canvas.drawPath(path, paint)

    return bitmap.toDrawable(context.resources)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullscreenMapSheet(
    startLat: Double?,
    startLon: Double?,
    endLat: Double?,
    endLon: Double?,
    title: String,
    modifier: Modifier = Modifier,
    startAddress: String? = null,
    endAddress: String? = null,
    routePolyline: String? = null,
    onRouteCalculated: ((String) -> Unit)? = null,
    onResolvedCoords: ((Double, Double, Double, Double, String?) -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier
    ) {
        // The height goes on the content, not the sheet: a sheet of 90 % height sits at the top of the screen and
        // leaves the bottom bar showing below it.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.button_close))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            TripMapView(
                startLat = startLat,
                startLon = startLon,
                endLat = endLat,
                endLon = endLon,
                startAddress = startAddress,
                endAddress = endAddress,
                routePolyline = routePolyline,
                modifier = Modifier.fillMaxSize(),
                isInteractive = true,
                onRouteCalculated = onRouteCalculated,
                onResolvedCoords = onResolvedCoords,
                onRefresh = onRefresh
            )
        }
    }
}
