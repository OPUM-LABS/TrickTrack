package ch.opum.tricktrack.ui.trips

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.opum.tricktrack.R
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.ui.LicensePlateBadge
import ch.opum.tricktrack.ui.StyledAddress
import ch.opum.tricktrack.ui.TimelineNode
import ch.opum.tricktrack.ui.components.FullscreenMapSheet
import ch.opum.tricktrack.ui.components.TripMapView
import ch.opum.tricktrack.ui.components.snowObstacle
import ch.opum.tricktrack.util.DistanceFormatter
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

@Composable
fun TripItem(
    tripWithVehicle: TripWithVehicle,
    onClick: () -> Unit,
    expenseTrackingEnabled: Boolean,
    expenseRatePerKm: Float,
    expenseCurrency: String,
    distanceUnit: ch.opum.tricktrack.data.DistanceUnit,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    isOdometerMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onUpdatePolyline: ((String) -> Unit)? = null,
    onResolvedCoords: ((Double, Double, Double, Double, String?) -> Unit)? = null,
    onRefreshMap: (() -> Unit)? = null,
    shape: Shape = CardDefaults.shape
) {
    val trip = tripWithVehicle.trip
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "tripContainerColor"
    )
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .snowObstacle("trip_${trip.id}")
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column {
                // Header Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val isBusiness = trip.type == "Business"
                    val typeColor = MaterialTheme.colorScheme.primary
                    val typeIcon = if (isBusiness) Icons.Default.Work else Icons.Default.Person

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isSelectionMode) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = if (isBusiness) stringResource(R.string.trip_type_business) else stringResource(R.string.trip_type_personal),
                            tint = typeColor,
                            modifier = Modifier.size(20.dp)
                        )
                        val vehicle = tripWithVehicle.vehicle
                        if (vehicle != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            LicensePlateBadge(vehicle)
                        }
                        
                        if (!trip.isAutomatic) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = "Manual Trip",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        } else if (trip.trigger == "BLUETOOTH") {
                             Spacer(modifier = Modifier.width(8.dp))
                             Icon(
                                imageVector = Icons.Default.Bluetooth,
                                contentDescription = "Bluetooth Triggered",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    val effectiveDist = trip.getEffectiveDistance(isOdometerMode)
                    if (expenseTrackingEnabled) {
                        val tripCost = effectiveDist.toFloat() * expenseRatePerKm
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = DistanceFormatter.format(effectiveDist, distanceUnit),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = String.format(LocalLocale.current.platformLocale, "%.2f %s", tripCost, expenseCurrency),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            text = DistanceFormatter.format(effectiveDist, distanceUnit),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = 0.5.dp
                )

                val hasMapData = trip.startLoc.isNotBlank() || trip.endLoc.isNotBlank() || (trip.startLat != null && trip.startLon != null)
                var isMapExpanded by rememberSaveable { mutableStateOf(false) }
                var showFullscreenMap by rememberSaveable { mutableStateOf(false) }
                val bringIntoViewRequester = remember { BringIntoViewRequester() }

                LaunchedEffect(isMapExpanded) {
                    if (isMapExpanded) {
                        delay(200.milliseconds)
                        bringIntoViewRequester.bringIntoView()
                    }
                }

                // Timeline Content Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Column 1: Visual Timeline
                    TimelineNode()

                    // Column 2: Data
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val timeFormatter = SimpleDateFormat("HH:mm", LocalLocale.current.platformLocale)

                        // Start Point
                        StyledAddress(
                            time = timeFormatter.format(trip.date),
                            address = trip.startLoc
                        )

                        // End Point Row with Inline Map Button (if no note)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                StyledAddress(
                                    time = timeFormatter.format(Date(trip.endDate)),
                                    address = trip.endLoc
                                )
                            }
                            if (hasMapData && trip.description.isNullOrBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    onClick = { isMapExpanded = !isMapExpanded },
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = if (isMapExpanded) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (isMapExpanded) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Map,
                                            contentDescription = stringResource(R.string.action_view_map),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Icon(
                                            imageVector = if (isMapExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                            contentDescription = stringResource(R.string.action_view_map),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!trip.description.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Notes,
                                    contentDescription = stringResource(R.string.description_cd),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = trip.description,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontStyle = FontStyle.Italic,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (hasMapData) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                onClick = { isMapExpanded = !isMapExpanded },
                                shape = MaterialTheme.shapes.extraSmall,
                                color = if (isMapExpanded) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = if (isMapExpanded) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Map,
                                        contentDescription = stringResource(R.string.action_view_map),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = if (isMapExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.action_view_map),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isMapExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                    modifier = Modifier.bringIntoViewRequester(bringIntoViewRequester)
                ) {
                    TripMapView(
                        startLat = trip.startLat,
                        startLon = trip.startLon,
                        endLat = trip.endLat,
                        endLon = trip.endLon,
                        startAddress = trip.startLoc,
                        endAddress = trip.endLoc,
                        routePolyline = trip.routePolyline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        shape = RectangleShape, // the card clips the map to its own corners
                        border = null,
                        isInteractive = false,
                        onRouteCalculated = onUpdatePolyline,
                        onResolvedCoords = onResolvedCoords,
                        onRefresh = onRefreshMap,
                        onClick = { showFullscreenMap = true }
                    )
                }

                    if (showFullscreenMap) {
                        FullscreenMapSheet(
                            startLat = trip.startLat,
                            startLon = trip.startLon,
                            endLat = trip.endLat,
                            endLon = trip.endLon,
                            startAddress = trip.startLoc,
                            endAddress = trip.endLoc,
                            routePolyline = trip.routePolyline,
                            title = stringResource(R.string.trip_map_title),
                            onRouteCalculated = onUpdatePolyline,
                            onResolvedCoords = onResolvedCoords,
                            onRefresh = onRefreshMap,
                            onDismiss = { showFullscreenMap = false }
                        )
                    }
            }
        }
    }
}

/**
 * Shape of a trip card inside one day's group: the group reads as one block with
 * large outer corners and small corners between its cards.
 */
@Composable
fun tripGroupShape(index: Int, count: Int): Shape {
    val outer = MaterialTheme.shapes.large.topStart
    val inner = MaterialTheme.shapes.extraSmall.topStart
    return RoundedCornerShape(
        topStart = if (index == 0) outer else inner,
        topEnd = if (index == 0) outer else inner,
        bottomStart = if (index == count - 1) outer else inner,
        bottomEnd = if (index == count - 1) outer else inner
    )
}
