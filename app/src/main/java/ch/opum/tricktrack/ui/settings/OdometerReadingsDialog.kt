package ch.opum.tricktrack.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.opum.tricktrack.R
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.ui.ThousandsSeparatorTransformation
import ch.opum.tricktrack.util.DistanceFormatter
import ch.opum.tricktrack.util.OdometerInput

/**
 * Shown when odometer mode is turned on. Trips in normal mode don't move a vehicle's odometer reading, so it may be
 * behind the car's real one; the next trip would then absorb that gap. The user confirms or corrects each reading
 * (never below the stored one) before the mode is switched on. [onConfirm] gets the new readings in km by vehicle id.
 */
@Composable
fun OdometerReadingsDialog(
    vehicles: List<VehicleEntity>,
    distanceUnit: DistanceUnit,
    onConfirm: (Map<Int, Double>) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = remember(vehicles) {
        mutableStateMapOf<Int, String>().apply {
            vehicles.forEach { put(it.id, OdometerInput.format(it.currentOdometer, distanceUnit)) }
        }
    }
    val readings = vehicles.associate { it.id to OdometerInput.resolve(texts[it.id] ?: "", it.currentOdometer, distanceUnit) }
    val isBelowStored = { v: VehicleEntity -> readings[v.id]?.let { it < v.currentOdometer - 0.001 } ?: true }
    val allValid = vehicles.none(isBelowStored)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.odometer_readings_dialog_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.odometer_readings_dialog_text),
                    style = MaterialTheme.typography.bodyMedium
                )
                vehicles.forEach { vehicle ->
                    val invalid = isBelowStored(vehicle)
                    OutlinedTextField(
                        value = texts[vehicle.id] ?: "",
                        onValueChange = { if (OdometerInput.isValidInput(it)) texts[vehicle.id] = it },
                        label = { Text(vehicle.licensePlate) },
                        isError = invalid,
                        supportingText = if (invalid) {
                            {
                                Text(
                                    stringResource(
                                        R.string.odometer_readings_dialog_below_stored,
                                        DistanceFormatter.format(vehicle.currentOdometer, distanceUnit)
                                    )
                                )
                            }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        visualTransformation = ThousandsSeparatorTransformation(),
                        suffix = { Text(DistanceFormatter.getUnitSuffix(distanceUnit)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(readings.mapNotNull { (id, km) -> km?.let { id to it } }.toMap()) },
                enabled = allValid,
                shapes = ButtonDefaults.shapes()
            ) {
                Text(stringResource(R.string.odometer_readings_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.button_cancel))
            }
        }
    )
}
