package ch.opum.tricktrack.ui.trips

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.opum.tricktrack.R
import ch.opum.tricktrack.ui.ConfirmationBottomSheet
import ch.opum.tricktrack.ui.MergeValidationResult
import ch.opum.tricktrack.ui.TripListViewModel
import ch.opum.tricktrack.ui.components.BulkEditTripsDialog
import ch.opum.tricktrack.ui.components.MergeTripsDialog

/**
 * Floating toolbar with the actions for the selected trips (edit, merge, delete),
 * shown at the bottom of the trip list while trips are selected.
 */
@Composable
fun TripSelectionToolbar(
    listViewModel: TripListViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedTripIds by listViewModel.selectedTripIds.collectAsStateWithLifecycle()
    val confirmedTrips by listViewModel.confirmedTrips.collectAsStateWithLifecycle()
    val distanceUnit by listViewModel.distanceUnit.collectAsStateWithLifecycle()
    val isOdometerModeEnabled by listViewModel.isOdometerModeEnabled.collectAsStateWithLifecycle()
    val allVehicles by listViewModel.allVehicles.collectAsStateWithLifecycle()

    var showBulkEditDialog by rememberSaveable { mutableStateOf(false) }
    var showMergeDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirmationDialog by rememberSaveable { mutableStateOf(false) }

    val selectedTripsList = remember(selectedTripIds, confirmedTrips) {
        confirmedTrips
            .map { it.trip }
            .filter { it.id in selectedTripIds }
            .sortedBy { it.date.time }
    }

    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    ) {
        IconButton(onClick = { showBulkEditDialog = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = stringResource(R.string.action_bulk_edit_trips)
            )
        }
        IconButton(
            onClick = {
                when (listViewModel.validateMerge(selectedTripsList)) {
                    is MergeValidationResult.Valid -> showMergeDialog = true
                    is MergeValidationResult.DifferentVehicles ->
                        Toast.makeText(context, R.string.merge_trips_same_vehicle_warning, Toast.LENGTH_SHORT).show()
                    is MergeValidationResult.TooFewTrips,
                    is MergeValidationResult.NotConsecutive ->
                        Toast.makeText(context, R.string.merge_trips_consecutive_warning, Toast.LENGTH_SHORT).show()
                }
            },
            shapes = IconButtonDefaults.shapes()
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.MergeType,
                contentDescription = stringResource(R.string.action_merge_trips)
            )
        }
        IconButton(onClick = { showDeleteConfirmationDialog = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(R.string.action_delete)
            )
        }
    }

    if (showDeleteConfirmationDialog) {
        ConfirmationBottomSheet(
            title = stringResource(R.string.delete_selected_trips_title),
            message = pluralStringResource(
                R.plurals.delete_selected_trips_confirmation,
                selectedTripIds.size,
                selectedTripIds.size
            ),
            icon = Icons.Default.Delete,
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                listViewModel.deleteSelectedTrips()
                showDeleteConfirmationDialog = false
            },
            onDismiss = { showDeleteConfirmationDialog = false }
        )
    }

    if (showBulkEditDialog) {
        BulkEditTripsDialog(
            selectedTrips = selectedTripsList,
            allVehicles = allVehicles,
            onDismiss = { showBulkEditDialog = false },
            onConfirm = { targetType, updateType, targetVehicleId, updateVehicle, targetDescription, updateDescription ->
                listViewModel.bulkUpdateSelectedTrips(
                    targetType = targetType,
                    updateType = updateType,
                    targetVehicleId = targetVehicleId,
                    updateVehicle = updateVehicle,
                    targetDescription = targetDescription,
                    updateDescription = updateDescription
                )
                showBulkEditDialog = false
            }
        )
    }

    if (showMergeDialog) {
        val vehicle = remember(selectedTripsList, allVehicles) {
            val vehicleId = selectedTripsList.firstOrNull()?.vehicleId
            allVehicles.find { it.id == vehicleId }
        }
        MergeTripsDialog(
            selectedTrips = selectedTripsList,
            vehicle = vehicle,
            distanceUnit = distanceUnit,
            isOdometerMode = isOdometerModeEnabled,
            onDismiss = { showMergeDialog = false },
            onConfirm = { finalType, finalDesc ->
                listViewModel.mergeSelectedTrips(
                    selected = selectedTripsList,
                    finalType = finalType,
                    finalDescription = finalDesc,
                    isOdometerMode = isOdometerModeEnabled
                )
                showMergeDialog = false
            }
        )
    }
}
