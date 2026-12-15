package ch.opum.tricktrack.ui.trips

import androidx.compose.material3.ExperimentalMaterial3Api
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.opum.tricktrack.R
import ch.opum.tricktrack.data.CarBrandHelper
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.ui.CalculationError
import ch.opum.tricktrack.ui.ClearableTextField
import ch.opum.tricktrack.ui.DialogAcceptButton
import ch.opum.tricktrack.ui.DialogDeclineButton
import ch.opum.tricktrack.ui.ThousandsSeparatorTransformation
import ch.opum.tricktrack.ui.TimePickerDialog
import ch.opum.tricktrack.ui.TripEditViewModel
import ch.opum.tricktrack.ui.clearFocusOnTap
import ch.opum.tricktrack.ui.place.FavouritesViewModel
import ch.opum.tricktrack.util.DistanceFormatter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTripDialog(
    trip: Trip?,
    onDismiss: () -> Unit,
    onSave: (Trip) -> Unit,
    onDelete: () -> Unit,
    favouritesViewModel: FavouritesViewModel,
    editViewModel: TripEditViewModel
) {
    val isEditMode = trip != null
    val defaultIsBusiness by editViewModel.defaultIsBusiness.collectAsStateWithLifecycle()
    var startText by rememberSaveable { mutableStateOf(trip?.startLoc ?: "") }
    var endText by rememberSaveable { mutableStateOf(trip?.endLoc ?: "") }
    var startLat by rememberSaveable { mutableStateOf(trip?.startLat) }
    var startLon by rememberSaveable { mutableStateOf(trip?.startLon) }
    var endLat by rememberSaveable { mutableStateOf(trip?.endLat) }
    var endLon by rememberSaveable { mutableStateOf(trip?.endLon) }
    var routePolyline by rememberSaveable { mutableStateOf(trip?.routePolyline) }
    var tripType by remember {
        mutableStateOf(
            trip?.type ?: if (defaultIsBusiness) "Business" else "Personal"
        )
    }
    var description by rememberSaveable { mutableStateOf(trip?.description ?: "") }
    var isError by rememberSaveable { mutableStateOf(false) }

    val isOdometerModeEnabled by editViewModel.isOdometerModeEnabled.collectAsStateWithLifecycle()
    val distanceUnit by editViewModel.distanceUnit.collectAsStateWithLifecycle()
    val expenseTrackingEnabled by editViewModel.expenseTrackingEnabled.collectAsStateWithLifecycle()
    val expenseRatePerKm by editViewModel.expenseRatePerKm.collectAsStateWithLifecycle()
    val expenseCurrency by editViewModel.expenseCurrency.collectAsStateWithLifecycle()

    // State for Start Date and Time
    val startCalendar = Calendar.getInstance().apply {
        trip?.let {
            time = it.date
        }
    }
    val selectedStartDate = remember { mutableStateOf(startCalendar) }
    val showDatePicker = rememberSaveable { mutableStateOf(false) }
    val showStartTimePicker = rememberSaveable { mutableStateOf(false) }

    // State for End Time
    val endCalendar = Calendar.getInstance().apply {
        trip?.let {
            timeInMillis = it.endDate
        } ?: run {
            time = startCalendar.time
            add(Calendar.MINUTE, 15)
        }
    }
    val selectedEndDate = remember { mutableStateOf(endCalendar) }
    val showEndTimePicker = rememberSaveable { mutableStateOf(value = false) }

    val allVehicles by editViewModel.allVehicles.collectAsStateWithLifecycle()
    var selectedVehicle by remember(trip, allVehicles) {
        mutableStateOf(
            value = trip?.vehicleId?.let { id -> allVehicles.find { it.id == id } }
                ?: editViewModel.defaultVehicle.value
                ?: allVehicles.firstOrNull()
        )
    }
    var vehicleExpanded by rememberSaveable { mutableStateOf(false) }

    val previousTrip = remember(selectedVehicle, selectedStartDate.value.timeInMillis, trip) {
        editViewModel.getPreviousConfirmedTrip(
            trip = trip,
            vehicleId = selectedVehicle?.id,
            tripDate = selectedStartDate.value.time
        )
    }
    val minAllowedStartOdoKm = previousTrip?.endOdometer

    val initialStartOdoKm = remember(trip, selectedVehicle, distanceUnit, selectedStartDate.value.timeInMillis) {
        editViewModel.getStartOdometerForTrip(
            trip = trip,
            vehicleId = selectedVehicle?.id,
            tripDate = trip?.date ?: selectedStartDate.value.time
        )
    }

    var startOdometerText by remember(trip, distanceUnit, selectedVehicle) {
        mutableStateOf(
            value = (trip?.startOdometer ?: initialStartOdoKm)?.let {
                val converted = DistanceFormatter.convert(it, distanceUnit)
                "%.0f".format(converted)
            } ?: ""
        )
    }

    var odometerText by remember(trip, distanceUnit, selectedVehicle) {
        mutableStateOf(
            value = trip?.endOdometer?.let {
                val converted = DistanceFormatter.convert(it, distanceUnit)
                "%.0f".format(converted) // Odometer usually doesn't show decimals in input
            } ?: run {
                val dist = trip?.gpsDistance ?: trip?.distance ?: 0.0
                if (trip != null && dist > 0 && initialStartOdoKm != null) {
                    val endKm = initialStartOdoKm + dist
                    val converted = DistanceFormatter.convert(endKm, distanceUnit)
                    "%.0f".format(converted)
                } else ""
            }
        )
    }

    val defaultChainStartKm = minAllowedStartOdoKm ?: selectedVehicle?.currentOdometer ?: 0.0
    val defaultChainStartConverted = DistanceFormatter.convert(defaultChainStartKm, distanceUnit)
    val defaultChainStartFormatted = "%.0f".format(defaultChainStartConverted)

    val startOdometerValue = startOdometerText.toDoubleOrNull()
    val endOdometerValue = odometerText.toDoubleOrNull()

    val enteredStartOdoKm = startOdometerValue?.let { DistanceFormatter.toKm(it, distanceUnit) }
    val effectiveStartOdoKm = enteredStartOdoKm ?: if (startOdometerText.isBlank()) defaultChainStartKm else null

    val endOdoKm = endOdometerValue?.let { DistanceFormatter.toKm(it, distanceUnit) }

    val isStartOdoBelowPrevious = minAllowedStartOdoKm != null && effectiveStartOdoKm != null && (effectiveStartOdoKm < minAllowedStartOdoKm - 0.001)
    val isEndOdoBelowStart = effectiveStartOdoKm != null && endOdoKm != null && (endOdoKm < effectiveStartOdoKm - 0.001)

    val isOdoError = isOdometerModeEnabled && (
        selectedVehicle == null ||
        effectiveStartOdoKm == null ||
        endOdoKm == null ||
        isEndOdoBelowStart ||
        isStartOdoBelowPrevious
    )

    // Use the ViewModel's distanceInput for the text field
    var distanceText by remember(editViewModel.distanceInput) { mutableStateOf(editViewModel.distanceInput) }

    LaunchedEffect(trip, distanceUnit) {
        trip?.let {
            val dist = it.gpsDistance ?: it.distance
            val converted = DistanceFormatter.convert(dist, distanceUnit)
            distanceText = "%.2f".format(converted)
        }
    }

    // Clean up the ViewModel's distance when the dialog is dismissed
    DisposableEffect(Unit) {
        onDispose {
            editViewModel.distanceInput = ""
        }
    }

    val addressSuggestions by favouritesViewModel.addressSuggestions.collectAsStateWithLifecycle()
    var startTextFieldSize by remember { mutableStateOf(Size.Zero) }
    var endTextFieldSize by remember { mutableStateOf(Size.Zero) }
    var activeDropdown by rememberSaveable { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val endTimeBeforeStartTimeToast = stringResource(R.string.end_time_before_start_time_toast)
    val calculateMissingBothAddressesToast = stringResource(R.string.calculate_missing_both_addresses)
    val calculateMissingStartAddressToast = stringResource(R.string.calculate_missing_start_address)
    val calculateMissingEndAddressToast = stringResource(R.string.calculate_missing_end_address)
    val calculateNoInternetToast = stringResource(R.string.calculate_no_internet)
    val calculateAddressNotFoundToast = stringResource(R.string.calculate_address_not_found)
    val calculateRoutingFailedToast = stringResource(R.string.calculate_routing_failed)

    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    if (showDatePicker.value) {
        val datePickerState =
            rememberDatePickerState(initialSelectedDateMillis = selectedStartDate.value.timeInMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker.value = false },
            confirmButton = {
                Button(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { dateMillis ->
                            val newCal = Calendar.getInstance().apply { timeInMillis = dateMillis }
                            selectedStartDate.value.apply {
                                timeInMillis = newCal.timeInMillis
                            }
                            selectedEndDate.value.apply {
                                timeInMillis = newCal.timeInMillis
                            }
                        }
                        showDatePicker.value = false
                    }
                ) {
                    Text(stringResource(R.string.button_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker.value = false }) {
                    Text(stringResource(R.string.button_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showStartTimePicker.value) {
        val timePickerState = rememberTimePickerState(
            initialHour = selectedStartDate.value[Calendar.HOUR_OF_DAY],
            initialMinute = selectedStartDate.value[Calendar.MINUTE]
        )
        TimePickerDialog(
            onDismissRequest = { showStartTimePicker.value = false },
            title = stringResource(R.string.start_time_label),
            confirmButton = {
                Button(onClick = {
                    selectedStartDate.value[Calendar.HOUR_OF_DAY] = timePickerState.hour
                    selectedStartDate.value[Calendar.MINUTE] = timePickerState.minute
                    showStartTimePicker.value = false
                }) {
                    Text(stringResource(R.string.button_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStartTimePicker.value = false }) {
                    Text(stringResource(R.string.button_cancel))
                }
            },
            content = {
                TimePicker(state = timePickerState)
            }
        )
    }

    if (showEndTimePicker.value) {
        val timePickerState = rememberTimePickerState(
            initialHour = selectedEndDate.value[Calendar.HOUR_OF_DAY],
            initialMinute = selectedEndDate.value[Calendar.MINUTE]
        )
        TimePickerDialog(
            onDismissRequest = { showEndTimePicker.value = false },
            title = stringResource(R.string.end_time_label),
            confirmButton = {
                Button(onClick = {
                    selectedEndDate.value[Calendar.HOUR_OF_DAY] = timePickerState.hour
                    selectedEndDate.value[Calendar.MINUTE] = timePickerState.minute
                    showEndTimePicker.value = false
                }) {
                    Text(stringResource(R.string.button_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndTimePicker.value = false }) {
                    Text(stringResource(R.string.button_cancel))
                }
            },
            content = {
                TimePicker(state = timePickerState)
            }
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTap()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isEditMode) stringResource(R.string.edit_trip_title) else stringResource(R.string.add_manual_trip_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                if (isEditMode) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete_trip_cd),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            val dateFormat = remember { SimpleDateFormat("EEE, d MMM yy", Locale.getDefault()) }

            // Card 1: Date Card
            Box(modifier = Modifier.fillMaxWidth().clearFocusOnTap()) {
                TextField(
                    value = dateFormat.format(selectedStartDate.value.time),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.date_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = stringResource(R.string.date_label)
                        )
                    }
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable { showDatePicker.value = true }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Card 2: Departure Card (Start Time + Start Address)
            Surface(
                modifier = Modifier.fillMaxWidth().clearFocusOnTap(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Start Time Column (~22%)
                    Column(
                        modifier = Modifier
                            .weight(0.22f)
                            .fillMaxHeight()
                            .clickable { showStartTimePicker.value = true }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.start_time_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = timeFormatter.format(selectedStartDate.value.time),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    VerticalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Start Address Column (~78%)
                    Box(
                        modifier = Modifier
                            .weight(0.78f)
                            .padding(4.dp)
                    ) {
                        ClearableTextField(
                            value = startText,
                            onValueChange = {
                                startText = it
                                favouritesViewModel.searchAddress(it)
                                activeDropdown = "start"
                            },
                            label = { Text(stringResource(R.string.start_address_label)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coordinates ->
                                    startTextFieldSize = coordinates.size.toSize()
                                },
                            singleLine = false,
                            isFilled = true,
                            shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                        )
                        DropdownMenu(
                            expanded = addressSuggestions.isNotEmpty() && activeDropdown == "start",
                            onDismissRequest = { favouritesViewModel.clearAddressSuggestions() },
                            properties = PopupProperties(focusable = false),
                            offset = DpOffset(x = 0.dp, y = 4.dp),
                            modifier = Modifier
                                .width(with(LocalDensity.current) { startTextFieldSize.width.toDp() })
                                .requiredSizeIn(maxHeight = 200.dp)
                        ) {
                            addressSuggestions.forEach { suggestion ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (suggestion.isFavorite) {
                                                Icon(
                                                    Icons.Default.Star,
                                                    contentDescription = stringResource(R.string.place_favorite_cd),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                            Column {
                                                Text(
                                                    suggestion.title,
                                                    fontWeight = if (suggestion.isFavorite) FontWeight.Bold else FontWeight.Normal
                                                )
                                                if (suggestion.subtitle.isNotEmpty()) {
                                                    Text(
                                                        suggestion.subtitle,
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        startText = suggestion.fullAddress
                                        startLat = suggestion.latitude
                                        startLon = suggestion.longitude
                                        favouritesViewModel.clearAddressSuggestions()
                                        activeDropdown = null
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Card 3: Arrival Card (End Time + End Address)
            Surface(
                modifier = Modifier.fillMaxWidth().clearFocusOnTap(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // End Time Column (~22%)
                    Column(
                        modifier = Modifier
                            .weight(0.22f)
                            .fillMaxHeight()
                            .clickable { showEndTimePicker.value = true }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.end_time_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = timeFormatter.format(selectedEndDate.value.time),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    VerticalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // End Address Column (~78%)
                    Box(
                        modifier = Modifier
                            .weight(0.78f)
                            .padding(4.dp)
                    ) {
                        ClearableTextField(
                            value = endText,
                            onValueChange = {
                                endText = it
                                favouritesViewModel.searchAddress(it)
                                activeDropdown = "end"
                            },
                            label = { Text(stringResource(R.string.end_address_label)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coordinates ->
                                    endTextFieldSize = coordinates.size.toSize()
                                },
                            singleLine = false,
                            isFilled = true,
                            shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                        )
                        DropdownMenu(
                            expanded = addressSuggestions.isNotEmpty() && activeDropdown == "end",
                            onDismissRequest = { favouritesViewModel.clearAddressSuggestions() },
                            properties = PopupProperties(focusable = false),
                            offset = DpOffset(x = 0.dp, y = 4.dp),
                            modifier = Modifier
                                .width(with(LocalDensity.current) { endTextFieldSize.width.toDp() })
                                .requiredSizeIn(maxHeight = 200.dp)
                        ) {
                            addressSuggestions.forEach { suggestion ->
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (suggestion.isFavorite) {
                                                Icon(
                                                    Icons.Default.Star,
                                                    contentDescription = stringResource(R.string.place_favorite_cd),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                            Column {
                                                Text(
                                                    suggestion.title,
                                                    fontWeight = if (suggestion.isFavorite) FontWeight.Bold else FontWeight.Normal
                                                )
                                                if (suggestion.subtitle.isNotEmpty()) {
                                                    Text(
                                                        suggestion.subtitle,
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        endText = suggestion.fullAddress
                                        endLat = suggestion.latitude
                                        endLon = suggestion.longitude
                                        favouritesViewModel.clearAddressSuggestions()
                                        activeDropdown = null
                                    }
                                )
                            }
                        }
                    }
                }
            }

            val canRetryLookup = trip != null && (
                (startLat != null && startLon != null && editViewModel.isPendingAddress(startText)) ||
                (endLat != null && endLon != null && editViewModel.isPendingAddress(endText))
            )

            if (canRetryLookup) {
                Spacer(modifier = Modifier.height(8.dp))
                AssistChip(
                    onClick = {
                        scope.launch {
                            val resolvedStart = if (editViewModel.isPendingAddress(startText) && startLat != null && startLon != null) {
                                editViewModel.getAddressFromLocation(startLat, startLon)
                            } else startText
                            val resolvedEnd = if (editViewModel.isPendingAddress(endText) && endLat != null && endLon != null) {
                                editViewModel.getAddressFromLocation(endLat, endLon)
                            } else endText

                            if (resolvedStart.isNotBlank() && !editViewModel.isPendingAddress(resolvedStart)) {
                                startText = resolvedStart
                            }
                            if (resolvedEnd.isNotBlank() && !editViewModel.isPendingAddress(resolvedEnd)) {
                                endText = resolvedEnd
                            }
                        }
                    },
                    label = { Text(stringResource(R.string.action_retry_address_lookup)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.action_retry_address_lookup),
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (isOdometerModeEnabled) {
                TextField(
                    value = startOdometerText,
                    onValueChange = { newValue ->
                        if ((newValue.length <= 8) && newValue.all { char -> char.isDigit() }) {
                            startOdometerText = newValue
                            isError = false
                        }
                    },
                    label = { Text(stringResource(R.string.start_odometer_label)) },
                    placeholder = { Text(defaultChainStartFormatted) },
                    isError = isError || isStartOdoBelowPrevious,
                    supportingText = {
                        if (isStartOdoBelowPrevious) {
                            val minFormatted = DistanceFormatter.format(minAllowedStartOdoKm, distanceUnit)
                            Text(
                                text = stringResource(R.string.error_start_odometer_less_than_previous, minFormatted),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (!focusState.isFocused && startOdometerText.isBlank()) {
                                startOdometerText = defaultChainStartFormatted
                                val currentDistKm = if (trip != null) {
                                    if (trip.startOdometer != null && trip.endOdometer != null) {
                                        trip.endOdometer - trip.startOdometer
                                    } else {
                                        trip.gpsDistance ?: trip.distance
                                    }
                                } else null
                                if (currentDistKm != null && currentDistKm > 0) {
                                    val newEndKm = defaultChainStartKm + currentDistKm
                                    val convertedEnd = DistanceFormatter.convert(newEndKm, distanceUnit)
                                    odometerText = "%.0f".format(convertedEnd)
                                }
                            }
                        },
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    visualTransformation = ThousandsSeparatorTransformation(),
                    suffix = { Text(DistanceFormatter.getUnitSuffix(distanceUnit)) },
                    trailingIcon = {
                        if (startOdometerText.isNotEmpty()) {
                            IconButton(onClick = {
                                if (startOdometerText != defaultChainStartFormatted) {
                                    val oldStartKm = startOdometerValue?.let { DistanceFormatter.toKm(it, distanceUnit) }
                                    startOdometerText = defaultChainStartFormatted
                                    val currentDistKm = if (trip != null) {
                                        if (trip.startOdometer != null && trip.endOdometer != null) {
                                            trip.endOdometer - trip.startOdometer
                                        } else {
                                            trip.gpsDistance ?: trip.distance
                                        }
                                    } else if (oldStartKm != null && endOdoKm != null && endOdoKm >= oldStartKm) {
                                        endOdoKm - oldStartKm
                                    } else null
                                    if (currentDistKm != null && currentDistKm > 0) {
                                        val newEndKm = defaultChainStartKm + currentDistKm
                                        val convertedEnd = DistanceFormatter.convert(newEndKm, distanceUnit)
                                        odometerText = "%.0f".format(convertedEnd)
                                    }
                                } else {
                                    startOdometerText = ""
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.clear_text)
                                )
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                TextField(
                    value = odometerText,
                    onValueChange = { newValue ->
                        if ((newValue.length <= 8) && newValue.all { char -> char.isDigit() }) {
                            odometerText = newValue
                            isError = false
                        }
                    },
                    label = { Text(stringResource(R.string.end_odometer_label)) },
                    isError = isError || isEndOdoBelowStart,
                    supportingText = {
                        if (isEndOdoBelowStart) {
                            Text(
                                text = stringResource(R.string.error_end_odometer_less_than_start),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = TextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    visualTransformation = ThousandsSeparatorTransformation(),
                    suffix = { Text(DistanceFormatter.getUnitSuffix(distanceUnit)) },
                    trailingIcon = {
                        if (odometerText.isNotEmpty()) {
                            IconButton(onClick = { odometerText = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.clear_text)
                                )
                            }
                        }
                    }
                )
                if (selectedVehicle != null) {
                    val calcDistanceKm = if (effectiveStartOdoKm != null && endOdoKm != null && endOdoKm >= effectiveStartOdoKm) {
                        endOdoKm - effectiveStartOdoKm
                    } else {
                        0.0
                    }
                    val formattedCalc = DistanceFormatter.format(calcDistanceKm, distanceUnit)
                    val tripCost = calcDistanceKm.toFloat() * expenseRatePerKm
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, end = 4.dp)
                    ) {
                        Text(
                            text = "Calculated: $formattedCalc",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOdoError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        if (expenseTrackingEnabled && !isOdoError && odometerText.isNotBlank() && startOdometerText.isNotBlank()) {
                            Text(
                                text = String.format(LocalLocale.current.platformLocale, "%.2f %s", tripCost, expenseCurrency),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClearableTextField(
                        value = distanceText,
                        onValueChange = {
                            val sanitizedText =
                                it.replace(',', '.').filter { char -> char == '.' || char.isDigit() }
                            val dotCount = sanitizedText.count { char -> char == '.' }
                            if (dotCount <= 1) {
                                distanceText = sanitizedText
                            }
                            isError = false
                        },
                        label = { Text(stringResource(R.string.distance_km_label)) },
                        placeholder = { Text("0.0") },
                        isError = isError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(0.68f),
                        suffix = { Text(DistanceFormatter.getUnitSuffix(distanceUnit)) },
                        isFilled = true,
                        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp, topEnd = 0.dp, bottomEnd = 0.dp)
                    )
                    if (editViewModel.isCalculating) {
                        Box(
                            modifier = Modifier
                                .weight(0.32f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    } else {
                        Surface(
                            onClick = {
                                val startBlank = startText.isBlank()
                                val endBlank = endText.isBlank()
                                if (startBlank && endBlank) {
                                    Toast.makeText(
                                        context,
                                        calculateMissingBothAddressesToast,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Surface
                                } else if (startBlank) {
                                    Toast.makeText(
                                        context,
                                        calculateMissingStartAddressToast,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Surface
                                } else if (endBlank) {
                                    Toast.makeText(
                                        context,
                                        calculateMissingEndAddressToast,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@Surface
                                }

                                val sLat = startLat
                                val sLon = startLon
                                val eLat = endLat
                                val eLon = endLon
                                val startBias = if (sLat != null && sLon != null) Pair(sLat, sLon) else null
                                val endBias = if (eLat != null && eLon != null) Pair(eLat, eLon) else null

                                editViewModel.calculateDistance(
                                    startAddress = startText,
                                    endAddress = endText,
                                    startCoordsBias = startBias,
                                    endCoordsBias = endBias,
                                    onSuccess = { _, sLat, sLon, eLat, eLon, polyline ->
                                        startLat = sLat
                                        startLon = sLon
                                        endLat = eLat
                                        endLon = eLon
                                        routePolyline = polyline
                                        isError = false
                                    },
                                    onError = { error ->
                                        val msg = when (error) {
                                            CalculationError.NO_INTERNET -> calculateNoInternetToast
                                            CalculationError.ADDRESS_NOT_FOUND -> calculateAddressNotFoundToast
                                            CalculationError.ROUTING_FAILED -> calculateRoutingFailedToast
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                )
                            },
                            modifier = Modifier
                                .weight(0.32f)
                                .fillMaxHeight(),
                            shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp, topStart = 0.dp, bottomStart = 0.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Calculate,
                                    contentDescription = stringResource(R.string.calculate_distance_button),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.calculate_distance_button),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            }
                        }
                    }
                }
                if (expenseTrackingEnabled && distanceText.isNotBlank()) {
                    val dist = distanceText.toDoubleOrNull() ?: 0.0
                    val distKm = DistanceFormatter.toKm(dist, distanceUnit)
                    val tripCost = distKm.toFloat() * expenseRatePerKm
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, end = 4.dp)
                    ) {
                        Text(
                            text = String.format(LocalLocale.current.platformLocale, "%.2f %s", tripCost, expenseCurrency),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            val tripTypes = listOf(stringResource(R.string.trip_type_business), stringResource(R.string.trip_type_personal))
            val icons = listOf(Icons.Default.Work, Icons.Default.Person)

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                tripTypes.forEachIndexed { index, label ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = tripTypes.size
                        ),
                        onClick = { tripType = if (index == 0) "Business" else "Personal" },
                        selected = (if (index == 0) "Business" else "Personal") == tripType,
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
            Spacer(modifier = Modifier.height(16.dp))

            ExposedDropdownMenuBox(
                expanded = vehicleExpanded,
                onExpandedChange = { vehicleExpanded = it }
            ) {
                val context = LocalContext.current
                TextField(
                    value = selectedVehicle?.licensePlate ?: "",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.favourites_tab_vehicles)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true),
                    shape = MaterialTheme.shapes.medium,
                    colors = ExposedDropdownMenuDefaults.textFieldColors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    ),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectedVehicle != null) {
                                IconButton(onClick = { selectedVehicle = null }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.clear_text)
                                    )
                                }
                            }
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = vehicleExpanded)
                        }
                    },
                    leadingIcon = {
                        val iconResId = selectedVehicle?.brand?.let { CarBrandHelper.getBrandIconResId(context, it) } ?: 0
                        if (iconResId != 0) {
                            Icon(
                                painter = painterResource(id = iconResId),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Icon(Icons.Default.DirectionsCar, contentDescription = null)
                        }
                    }
                )
                ExposedDropdownMenu(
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
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            ClearableTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.description_optional_label)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                isFilled = true
            )

            Spacer(modifier = Modifier.height(32.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogDeclineButton(onClick = onDismiss)
                Spacer(modifier = Modifier.width(12.dp))
                DialogAcceptButton(
                    enabled = !isOdoError,
                    onClick = {
                        if (selectedEndDate.value.before(selectedStartDate.value)) {
                            Toast.makeText(
                                context,
                                endTimeBeforeStartTimeToast,
                                Toast.LENGTH_SHORT
                            ).show()
                            return@DialogAcceptButton
                        }
                        val updatedDistance = if (isOdometerModeEnabled) {
                            if (effectiveStartOdoKm == null || endOdoKm == null || selectedVehicle == null || isEndOdoBelowStart || isStartOdoBelowPrevious) {
                                null
                            } else {
                                (endOdoKm - effectiveStartOdoKm).coerceAtLeast(0.0)
                            }
                        } else {
                            val inputDistance = distanceText.toDoubleOrNull()
                            inputDistance?.let { DistanceFormatter.toKm(it, distanceUnit) }
                        }

                        if (updatedDistance == null) {
                            isError = true
                        } else {
                        val tripToSave = trip?.copy(
                            startLoc = startText, // Pass String directly
                            endLoc = endText, // Pass String directly
                            type = tripType,
                            description = description,
                            distance = updatedDistance,
                            gpsDistance = if (isOdometerModeEnabled) (trip.gpsDistance ?: trip.distance) else updatedDistance,
                            date = selectedStartDate.value.time,
                            endDate = selectedEndDate.value.timeInMillis,
                            startLat = startLat,
                            startLon = startLon,
                            endLat = endLat,
                            endLon = endLon,
                            routePolyline = routePolyline,
                            vehicleId = selectedVehicle?.id,
                            stopReason = null,
                            startOdometer = if (isOdometerModeEnabled) {
                                effectiveStartOdoKm
                            } else {
                                trip.startOdometer
                            },
                            endOdometer = if (isOdometerModeEnabled) {
                                endOdoKm
                            } else {
                                trip.endOdometer
                            }
                        ) ?: Trip(
                            startLoc = startText,
                            endLoc = endText,
                            distance = updatedDistance,
                            gpsDistance = updatedDistance,
                            type = tripType,
                            description = description,
                            date = selectedStartDate.value.time,
                            endDate = selectedEndDate.value.timeInMillis,
                            startLat = startLat,
                            startLon = startLon,
                            endLat = endLat,
                            endLon = endLon,
                            routePolyline = routePolyline,
                            isConfirmed = true, // Default for manual add/edit
                            vehicleId = selectedVehicle?.id,
                            startOdometer = if (isOdometerModeEnabled) {
                                effectiveStartOdoKm
                            } else {
                                null
                            },
                            endOdometer = if (isOdometerModeEnabled) {
                                endOdoKm
                            } else {
                                null
                            }
                        )
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            if (!sheetState.isVisible) {
                                onSave(tripToSave)
                            }
                        }
                    }
                })
            }
        }
    }
}
