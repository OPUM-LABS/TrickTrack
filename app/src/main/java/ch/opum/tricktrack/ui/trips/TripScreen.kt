package ch.opum.tricktrack.ui.trips

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import ch.opum.tricktrack.R
import ch.opum.tricktrack.ui.theme.connectedShape
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.ui.AppViewModel
import ch.opum.tricktrack.ui.TripListViewModel
import ch.opum.tricktrack.ui.TripType
import ch.opum.tricktrack.ui.components.snowObstacle
import ch.opum.tricktrack.ui.navigation.Route
import ch.opum.tricktrack.util.DistanceFormatter
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TripScreen(
    listViewModel: TripListViewModel,
    appViewModel: AppViewModel,
    onTripClick: (Trip) -> Unit,
    onStartTrip: () -> Unit,
    navController: androidx.navigation.NavHostController
) {
    val groupedTrips by listViewModel.groupedTrips.collectAsStateWithLifecycle()
    val selectedTripIds by listViewModel.selectedTripIds.collectAsStateWithLifecycle()
    val isSelectionMode = selectedTripIds.isNotEmpty()
    val isFilterActive by listViewModel.isFilterActive.collectAsStateWithLifecycle()
    val currentFilterState by listViewModel.filterState.collectAsStateWithLifecycle()
    val distance by appViewModel.liveDistance.collectAsStateWithLifecycle()
    val isTracking by appViewModel.isTracking.collectAsStateWithLifecycle()
    val expenseTrackingEnabled by listViewModel.expenseTrackingEnabled.collectAsStateWithLifecycle()
    val expenseRatePerKm by listViewModel.expenseRatePerKm.collectAsStateWithLifecycle()
    val expenseCurrency by listViewModel.expenseCurrency.collectAsStateWithLifecycle()
    val totalExpense by listViewModel.totalExpense.collectAsStateWithLifecycle()
    val distanceUnit by listViewModel.distanceUnit.collectAsStateWithLifecycle()
    val totalDistanceFormatted by listViewModel.totalDistanceFormatted.collectAsStateWithLifecycle()
    val tripCount by listViewModel.tripCount.collectAsStateWithLifecycle()
    val pendingDeletedTrips by listViewModel.pendingDeletedTrips.collectAsStateWithLifecycle()
    val isOdometerModeEnabled by listViewModel.isOdometerModeEnabled.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val singleDeleteText = stringResource(R.string.trips_trip_deleted_single)
    val multipleDeleteFormat = stringResource(R.string.trips_trips_deleted_multiple)
    val undoText = stringResource(R.string.action_undo)

    // Commit any pending deletions when navigating away from TripScreen
    DisposableEffect(Unit) {
        onDispose {
            listViewModel.commitPendingDeletions()
        }
    }

    // Trigger Snackbar whenever pendingDeletedTrips count changes
    LaunchedEffect(pendingDeletedTrips.size) {
        if (pendingDeletedTrips.isNotEmpty()) {
            val count = pendingDeletedTrips.size
            val message = if (count == 1) {
                singleDeleteText
            } else {
                String.format(Locale.getDefault(), multipleDeleteFormat, count)
            }

            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = undoText,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                listViewModel.undoDeleteTrips()
            } else {
                listViewModel.commitPendingDeletions()
            }
        }
    }

    val listState = rememberLazyListState()
    var isAllCollapsed by rememberSaveable { mutableStateOf(value = false) }

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 16.dp)
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.Transparent
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
        // Fixed Top Header
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .snowObstacle("total_distance_summary", topCorner = 0.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = stringResource(R.string.total_distance_overline),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = totalDistanceFormatted,
                        style = MaterialTheme.typography.headlineMediumEmphasized
                    )
                    val subLineText = if (expenseTrackingEnabled) {
                        pluralStringResource(R.plurals.trips_count_with_expenses, tripCount, tripCount, totalExpense, expenseCurrency)
                    } else {
                        pluralStringResource(R.plurals.trips_count_label, tripCount, tripCount)
                    }
                    Text(
                        text = subLineText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                val buttonColors = if (isTracking) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                } else {
                    ButtonDefaults.filledTonalButtonColors()
                }
                val density = LocalDensity.current
                val buttonDensity = remember(density) {
                    Density(
                        density = density.density,
                        fontScale = density.fontScale.coerceAtMost(1.25f)
                    )
                }

                CompositionLocalProvider(LocalDensity provides buttonDensity) {
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = {
                            if (isTracking) {
                                appViewModel.stopTrip()
                                navController.navigate(Route.Review) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            } else {
                                onStartTrip()
                            }
                        },
                        colors = buttonColors,
                        modifier = Modifier
                            .width(135.dp)
                            .heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = if (isTracking) 2.dp else 4.dp)
                    ) {
                        val formattedLiveDistance = DistanceFormatter.formatShort(distance / 1000.0, distanceUnit)
                        if (isTracking) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = stringResource(R.string.stop),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(
                                    horizontalAlignment = Alignment.Start,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.stop),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            lineHeight = 14.sp
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = formattedLiveDistance,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            lineHeight = 12.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DirectionsCar,
                                    contentDescription = stringResource(R.string.start_trip_button),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.start_trip_button),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Fixed Active Filter Chips Bar
        if (isFilterActive) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentFilterState.type != TripType.ALL) {
                        InputChip(
                            selected = true,
                            onClick = { listViewModel.updateFilter(currentFilterState.copy(type = TripType.ALL)) },
                            label = { Text(currentFilterState.type.name) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.remove_filter_cd)
                                )
                            }
                        )
                    }
                    if (currentFilterState.keyword.isNotEmpty()) {
                        InputChip(
                            selected = true,
                            onClick = { listViewModel.updateFilter(currentFilterState.copy(keyword = "")) },
                            label = { Text(currentFilterState.keyword) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.remove_filter_cd)
                                )
                            }
                        )
                    }
                    val filterStart = currentFilterState.startDate
                    if (filterStart != null) {
                        val locale = LocalLocale.current.platformLocale
                        val formatter = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
                        val date = formatter.format(Date(filterStart))
                        InputChip(
                            selected = true,
                            onClick = {
                                listViewModel.updateFilter(
                                    currentFilterState.copy(
                                        startDate = null
                                    )
                                )
                            },
                            label = { Text(stringResource(R.string.from_date_label, date)) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.remove_filter_cd)
                                )
                            }
                        )
                    }
                    val filterEnd = currentFilterState.endDate
                    if (filterEnd != null) {
                        val locale = LocalLocale.current.platformLocale
                        val formatter = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
                        val date = formatter.format(Date(filterEnd))
                        InputChip(
                            selected = true,
                            onClick = { listViewModel.updateFilter(currentFilterState.copy(endDate = null)) },
                            label = { Text(stringResource(R.string.to_date_label, date)) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.remove_filter_cd)
                                )
                            }
                        )
                    }
                    if (currentFilterState.vehicleIds.isNotEmpty()) {
                        val allVehicles by listViewModel.allVehicles.collectAsStateWithLifecycle()
                        val displayText = if (currentFilterState.vehicleIds.size == 1) {
                            allVehicles.find { it.id == currentFilterState.vehicleIds.first() }?.licensePlate ?: ""
                        } else {
                            stringResource(R.string.vehicles_selected_count, currentFilterState.vehicleIds.size)
                        }
                        InputChip(
                            selected = true,
                            onClick = { listViewModel.updateFilter(currentFilterState.copy(vehicleIds = emptySet())) },
                            label = { Text(displayText) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.remove_filter_cd)
                                )
                            }
                        )
                    }
                }
            }
        }

        // Scrollable List area with overlay button
        Box(modifier = Modifier.fillMaxSize().weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                var groupIndexCounter = 0
                groupedTrips.forEach { group ->
                    val currentHeaderIndex = groupIndexCounter
                    stickyHeader(key = group.date) {
                        val dailyTotalCost = if (expenseTrackingEnabled) {
                            group.trips.sumOf { it.trip.getEffectiveDistance(isOdometerModeEnabled) }.toFloat() * expenseRatePerKm
                        } else {
                            0.0f
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background)
                                .clickable {
                                if (isAllCollapsed) {
                                    isAllCollapsed = false
                                    scope.launch {
                                        // Yield to let the list recompose with expanded items
                                        kotlinx.coroutines.yield()
                                        // Continuous lock for the duration of the unfold animation
                                        repeat(40) {
                                            listState.scrollToItem(currentHeaderIndex)
                                            delay(16.milliseconds)
                                        }
                                    }
                                } else {
                                    isAllCollapsed = true
                                }
                            }
                                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left side: Date
                            val dateFormat = SimpleDateFormat("EEE, d MMM yy", LocalLocale.current.platformLocale)
                            Text(
                                text = dateFormat.format(Date(group.date)),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Spacer(modifier = Modifier.weight(1f)) // Pushes content to the right

                            // Right side: Trip count, total distance, and optional total expense
                            if (expenseTrackingEnabled && dailyTotalCost > 0f) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val formattedDistance = DistanceFormatter.format(group.totalDistance, distanceUnit)
                                    Text(
                                        text = pluralStringResource(R.plurals.trip_count_and_distance_label, group.trips.size, group.trips.size, formattedDistance),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = String.format(LocalLocale.current.platformLocale, "%.2f %s", dailyTotalCost, expenseCurrency),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            } else {
                                val formattedDistance = DistanceFormatter.format(group.totalDistance, distanceUnit)
                                Text(
                                    text = pluralStringResource(R.plurals.trip_count_and_distance_label, group.trips.size, group.trips.size, formattedDistance),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    
                item(key = "group_content_${group.date}") {
                    Column {
                        AnimatedVisibility(
                            visible = !isAllCollapsed,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column {
                                group.trips.forEachIndexed { index, tripWithVehicle ->
                                    val isTripSelected = tripWithVehicle.trip.id in selectedTripIds
                                    TripItem(
                                        tripWithVehicle = tripWithVehicle,
                                        shape = connectedShape(index, group.trips.size),
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isTripSelected,
                                        isOdometerMode = isOdometerModeEnabled,
                                        onClick = {
                                            if (isSelectionMode) {
                                                listViewModel.toggleTripSelection(tripWithVehicle.trip.id)
                                            } else {
                                                onTripClick(tripWithVehicle.trip)
                                            }
                                        },
                                        onLongClick = {
                                            if (isSelectionMode) {
                                                listViewModel.toggleTripSelection(tripWithVehicle.trip.id)
                                            } else {
                                                listViewModel.startTripSelection(tripWithVehicle.trip.id)
                                            }
                                        },
                                        expenseTrackingEnabled = expenseTrackingEnabled,
                                        expenseRatePerKm = expenseRatePerKm,
                                        expenseCurrency = expenseCurrency,
                                        distanceUnit = distanceUnit,
                                        onUpdatePolyline = { polyline ->
                                            listViewModel.updateTripPolyline(tripWithVehicle.trip.id, polyline)
                                        },
                                        onResolvedCoords = { sLat, sLon, eLat, eLon, polyline ->
                                            listViewModel.updateTripResolvedData(tripWithVehicle.trip.id, sLat, sLon, eLat, eLon, polyline)
                                        },
                                        onRefreshMap = {
                                            listViewModel.refreshTripMap(tripWithVehicle.trip.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                    groupIndexCounter += 2
                }

                // Overscroll Spacer: Allows any header to reach the top
                item {
                    Spacer(modifier = Modifier.height(800.dp)) 
                }
            }

            // Centered Empty State Overlay
            if (groupedTrips.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Route,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.trips_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.trips_empty_help),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Floating "Scroll to Top" button
            val showButton by remember {
                derivedStateOf { listState.firstVisibleItemIndex > 0 }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
            ) {
                AnimatedVisibility(
                    visible = showButton && !isSelectionMode,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Button(
                        onClick = {
                            scope.launch {
                                listState.animateScrollToItem(0)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.scroll_to_top),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Actions for the selected trips (full name: the Box sits in a Column, whose
            // scoped AnimatedVisibility would otherwise be picked)
            androidx.compose.animation.AnimatedVisibility(
                visible = isSelectionMode,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = FloatingToolbarDefaults.ScreenOffset),
                enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                    scaleIn(MaterialTheme.motionScheme.fastSpatialSpec(), initialScale = 0.8f),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                    scaleOut(MaterialTheme.motionScheme.fastSpatialSpec(), targetScale = 0.8f)
            ) {
                TripSelectionToolbar(listViewModel = listViewModel)
            }
        }
    }
}
}
