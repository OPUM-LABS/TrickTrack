package ch.opum.tricktrack.ui.review

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import ch.opum.tricktrack.ui.components.snowObstacle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.opum.tricktrack.LocationService
import ch.opum.tricktrack.R
import ch.opum.tricktrack.data.CarBrandHelper
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.ui.LicensePlateBadge
import ch.opum.tricktrack.ui.StyledAddress
import ch.opum.tricktrack.ui.ThousandsSeparatorTransformation
import ch.opum.tricktrack.ui.TimelineNode
import ch.opum.tricktrack.ui.TripType
import ch.opum.tricktrack.ui.components.FullscreenMapSheet
import ch.opum.tricktrack.ui.components.TripMapView
import ch.opum.tricktrack.util.DistanceFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReviewScreen(
    viewModel: ReviewViewModel,
    onEditTrip: (Trip) -> Unit = {}
) {
    val groupedTrips by viewModel.groupedReviewTrips.collectAsStateWithLifecycle()
    val isOdometerModeEnabled by viewModel.isOdometerModeEnabled.collectAsStateWithLifecycle()
    val allVehicles by viewModel.allVehicles.collectAsStateWithLifecycle()
    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
    val pendingDiscardedTrips by viewModel.pendingDiscardedTrips.collectAsStateWithLifecycle()
    val expenseTrackingEnabled by viewModel.expenseTrackingEnabled.collectAsStateWithLifecycle()
    val expenseRatePerKm by viewModel.expenseRatePerKm.collectAsStateWithLifecycle()
    val expenseCurrency by viewModel.expenseCurrency.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val singleDiscardText = stringResource(R.string.review_trip_discarded_single)
    val multipleDiscardFormat = stringResource(R.string.review_trips_discarded_multiple)
    val undoText = stringResource(R.string.action_undo)

    // Commit any pending discards when navigating away from the Review screen
    DisposableEffect(Unit) {
        onDispose {
            viewModel.commitPendingDiscards()
        }
    }

    // Trigger Snackbar whenever pendingDiscardedTrips count changes
    LaunchedEffect(pendingDiscardedTrips.size) {
        if (pendingDiscardedTrips.isNotEmpty()) {
            val count = pendingDiscardedTrips.size
            val message = if (count == 1) {
                singleDiscardText
            } else {
                String.format(Locale.getDefault(), multipleDiscardFormat, count)
            }

            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = undoText,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoDiscardTrips()
            } else {
                viewModel.commitPendingDiscards()
            }
        }
    }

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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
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
                                imageVector = Icons.AutoMirrored.Filled.FactCheck,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.review_no_trips),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.review_empty_help),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    groupedTrips.forEach { group ->
                        val dailyTotalCost = if (expenseTrackingEnabled) {
                            group.trips.sumOf { it.trip.getEffectiveDistance(isOdometerModeEnabled) }.toFloat() * expenseRatePerKm
                        } else {
                            0.0f
                        }
                        stickyHeader {
                            ReviewListHeader(
                                date = group.date,
                                tripCount = group.trips.size,
                                totalDistance = group.totalDistance,
                                distanceUnit = distanceUnit,
                                dailyTotalCost = dailyTotalCost,
                                expenseTrackingEnabled = expenseTrackingEnabled,
                                expenseCurrency = expenseCurrency
                            )
                        }
                        items(group.trips, key = { it.trip.id }) { tripWithVehicle ->
                            ReviewTripCard(
                                tripWithVehicle = tripWithVehicle,
                                allVehicles = allVehicles,
                                isOdometerModeEnabled = isOdometerModeEnabled,
                                distanceUnit = distanceUnit,
                                expenseTrackingEnabled = expenseTrackingEnabled,
                                expenseRatePerKm = expenseRatePerKm,
                                expenseCurrency = expenseCurrency,
                                onEditTrip = onEditTrip,
                                onApprove = { finalType, selectedVehicle, endOdometer, description ->
                                    viewModel.approveTrip(
                                        trip = tripWithVehicle.trip.copy(vehicleId = selectedVehicle?.id),
                                        finalType = finalType,
                                        endOdometer = endOdometer,
                                        description = description
                                    )
                                },
                                onDiscard = {
                                    viewModel.stageDiscardTrip(tripWithVehicle)
                                },
                                onUpdatePolyline = { polyline ->
                                    viewModel.updateTripPolyline(tripWithVehicle.trip.id, polyline)
                                },
                                onResolvedCoords = { sLat, sLon, eLat, eLon, polyline ->
                                    viewModel.updateTripResolvedData(tripWithVehicle.trip.id, sLat, sLon, eLat, eLon, polyline)
                                },
                                onRefreshMap = {
                                    viewModel.refreshTripMap(tripWithVehicle.trip.id)
                                },
                                isPendingAddress = { viewModel.isPendingAddress(it) },
                                onResolvePendingAddresses = { viewModel.resolvePendingOfflineAddresses() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReviewListHeader(
    date: Long,
    tripCount: Int,
    totalDistance: Double,
    distanceUnit: DistanceUnit,
    modifier: Modifier = Modifier,
    dailyTotalCost: Float = 0f,
    expenseTrackingEnabled: Boolean = false,
    expenseCurrency: String = ""
) {
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) { SimpleDateFormat("EEE, d MMM yy", locale) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(vertical = 16.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = dateFormatter.format(Date(date)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.weight(1f))
        val formattedDistance = DistanceFormatter.format(totalDistance, distanceUnit)
        val distanceText = pluralStringResource(R.plurals.review_trip_count_and_distance, tripCount, tripCount, formattedDistance)
        if (expenseTrackingEnabled && dailyTotalCost > 0f) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = distanceText,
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
            Text(
                text = distanceText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}


@Composable
fun ReviewTripCard(
    tripWithVehicle: TripWithVehicle,
    allVehicles: List<VehicleEntity>,
    isOdometerModeEnabled: Boolean,
    distanceUnit: DistanceUnit,
    expenseTrackingEnabled: Boolean,
    expenseRatePerKm: Float,
    expenseCurrency: String,
    onApprove: (TripType, VehicleEntity?, Double?, String?) -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
    onEditTrip: (Trip) -> Unit = {},
    onUpdatePolyline: ((String) -> Unit)? = null,
    onResolvedCoords: ((Double, Double, Double, Double, String?) -> Unit)? = null,
    onRefreshMap: (() -> Unit)? = null,
    isPendingAddress: ((String?) -> Boolean)? = null,
    onResolvePendingAddresses: (() -> Unit)? = null
) {
    val trip = tripWithVehicle.trip
    var selectedType by remember { mutableStateOf(if (trip.type == "Business") TripType.BUSINESS else TripType.PERSONAL) }
    var selectedVehicle by remember(tripWithVehicle) { mutableStateOf(tripWithVehicle.vehicle) }
    var vehicleExpanded by rememberSaveable { mutableStateOf(value = false) }
    var odometerText by remember(tripWithVehicle, distanceUnit) { 
        mutableStateOf(
            trip.endOdometer?.let {
                val converted = DistanceFormatter.convert(it, distanceUnit)
                "%.0f".format(converted)
            } ?: ""
        ) 
    }
    var note by rememberSaveable { mutableStateOf("") }

    val context = LocalContext.current
    val activeVehicle = selectedVehicle?.let { sel ->
        allVehicles.find { it.id == sel.id } ?: sel
    } ?: tripWithVehicle.vehicle?.let { v ->
        allVehicles.find { it.id == v.id } ?: v
    }
    val odometerValue = odometerText.toDoubleOrNull() ?: 0.0
    val vehicleOdoConverted = activeVehicle?.let { DistanceFormatter.convert(it.currentOdometer, distanceUnit) } ?: 0.0
    val isOdometerError = isOdometerModeEnabled && (
        activeVehicle == null ||
        odometerText.isBlank() ||
        (odometerValue < vehicleOdoConverted)
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .snowObstacle("review_trip_${trip.id}"),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            // Header: Type, Vehicle, and Distance
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (selectedType == TripType.BUSINESS) Icons.Default.Work else Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))

                    Box {
                        Box(
                            modifier = Modifier
                                .clickable { vehicleExpanded = true }
                        ) {
                            if (activeVehicle != null) {
                                LicensePlateBadge(activeVehicle, showDropdownIndicator = true)
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DirectionsCar,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = stringResource(R.string.favourites_tab_vehicles),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = vehicleExpanded,
                            onDismissRequest = { vehicleExpanded = false }
                        ) {
                            allVehicles.forEach { vehicle ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val itemIconResId = vehicle.brand?.let { CarBrandHelper.getBrandIconResId(context, it) } ?: 0
                                            if (itemIconResId != 0) {
                                                Icon(
                                                    painter = painterResource(id = itemIconResId),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(24.dp),
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            Text(vehicle.licensePlate)
                                        }
                                    },
                                    onClick = {
                                        selectedVehicle = vehicle
                                        vehicleExpanded = false
                                    }
                                )
                            }
                            if (selectedVehicle != null) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.clear_text), color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        selectedVehicle = null
                                        vehicleExpanded = false
                                    }
                                )
                            }
                        }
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

                if (isOdometerModeEnabled) {
                    OutlinedTextField(
                        value = odometerText,
                        onValueChange = { newValue ->
                            if ((newValue.length <= 8) && newValue.all { char -> char.isDigit() }) {
                                odometerText = newValue
                            }
                        },
                        label = { Text(stringResource(R.string.end_odometer_label)) },
                        modifier = Modifier.width(140.dp),
                        isError = isOdometerError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        visualTransformation = ThousandsSeparatorTransformation(),
                        suffix = { Text(DistanceFormatter.getUnitSuffix(distanceUnit)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                } else {
                    val displayDist = trip.getEffectiveDistance(false)
                    if (expenseTrackingEnabled) {
                        val tripCost = displayDist.toFloat() * expenseRatePerKm
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = DistanceFormatter.format(displayDist, distanceUnit),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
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
                            text = DistanceFormatter.format(displayDist, distanceUnit),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (isOdometerModeEnabled && activeVehicle != null) {
                val endOdoKm = DistanceFormatter.toKm(odometerValue, distanceUnit)
                val vehicleOdoKm = activeVehicle.currentOdometer
                val calcDistanceKm = (endOdoKm - vehicleOdoKm).coerceAtLeast(0.0)
                val formattedCalc = DistanceFormatter.format(calcDistanceKm, distanceUnit)
                val tripCost = calcDistanceKm.toFloat() * expenseRatePerKm
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, end = 16.dp)
                ) {
                    Text(
                        text = "Calculated: $formattedCalc",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOdometerError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    if (expenseTrackingEnabled && !isOdometerError && odometerText.isNotBlank()) {
                        Text(
                            text = String.format(LocalLocale.current.platformLocale, "%.2f %s", tripCost, expenseCurrency),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                val tripTypes = listOf(stringResource(R.string.trip_type_business), stringResource(R.string.trip_type_personal))
                val icons = listOf(Icons.Default.Work, Icons.Default.Person)
                tripTypes.forEachIndexed { index, label ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = tripTypes.size
                        ),
                        onClick = { selectedType = if (index == 0) TripType.BUSINESS else TripType.PERSONAL },
                        selected = (index == 0) == (selectedType == TripType.BUSINESS),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            activeBorderColor = Color.Transparent,
                            inactiveContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            disabledActiveBorderColor = Color.Transparent,
                            disabledInactiveBorderColor = Color.Transparent
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        icon = {
                            Icon(
                                imageVector = icons[index],
                                contentDescription = label,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        }
                    ) {
                        Text(label)
                    }
                }
            }

            val interruptedBannerRes = when (trip.stopReason) {
                LocationService.STOP_REASON_SHUTDOWN -> R.string.trip_interrupted_shutdown_banner
                LocationService.STOP_REASON_SERVICE_STOPPED -> R.string.trip_interrupted_service_stopped_banner
                else -> null
            }
            if (interruptedBannerRes != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(interruptedBannerRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onEditTrip(trip) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = MaterialTheme.shapes.extraSmall,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_edit_interrupted_destination),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Timeline Content
            Row(
                modifier = Modifier
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Column 1: Visual Timeline
                TimelineNode()

                // Column 2: Data
                Column(
                    modifier = Modifier.padding(start = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val timeFormatter = SimpleDateFormat("HH:mm", LocalLocale.current.platformLocale)

                    // Start Point
                    StyledAddress(
                        time = timeFormatter.format(trip.date),
                        address = trip.startLoc
                    )

                    // End Point
                    StyledAddress(
                        time = timeFormatter.format(Date(trip.endDate)),
                        address = trip.endLoc
                    )

                    val canRetryLookup = (trip.startLat != null && trip.startLon != null && isPendingAddress?.invoke(trip.startLoc) == true) ||
                            (trip.endLat != null && trip.endLon != null && isPendingAddress?.invoke(trip.endLoc) == true)
                    if (canRetryLookup) {
                        AssistChip(
                            onClick = { onResolvePendingAddresses?.invoke() },
                            label = { Text(stringResource(R.string.action_retry_address_lookup)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.action_retry_address_lookup),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }

            var showFullscreenMap by rememberSaveable { mutableStateOf(false) }
            val hasMapData = trip.startLoc.isNotBlank() || trip.endLoc.isNotBlank() || (trip.startLat != null && trip.startLon != null)

            if (hasMapData) {
                Spacer(modifier = Modifier.height(4.dp))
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
                        .height(130.dp)
                        .padding(horizontal = 16.dp),
                    isInteractive = false,
                    onRouteCalculated = onUpdatePolyline,
                    onResolvedCoords = onResolvedCoords,
                    onRefresh = onRefreshMap,
                    onClick = { showFullscreenMap = true }
                )
                Spacer(modifier = Modifier.height(8.dp))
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


            // Footer Action Area
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Notes,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (note.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.review_note_placeholder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                            BasicTextField(
                                value = note,
                                onValueChange = { note = it },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(
                        onClick = onDiscard,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.review_discard_button),
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val endOdometerKm = if (isOdometerModeEnabled && activeVehicle != null && odometerText.isNotBlank()) {
                        DistanceFormatter.toKm(odometerValue, distanceUnit)
                    } else {
                        null
                    }

                    FilledIconButton(
                        onClick = { onApprove(selectedType, activeVehicle, endOdometerKm, note) },
                        enabled = !isOdometerError,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = stringResource(R.string.review_approve_trip),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}
