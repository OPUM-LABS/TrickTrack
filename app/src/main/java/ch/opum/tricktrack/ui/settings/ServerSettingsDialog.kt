package ch.opum.tricktrack.ui.settings

import ch.opum.tricktrack.ui.theme.LocalSuccessColors
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ch.opum.tricktrack.R
import ch.opum.tricktrack.data.AppPreferences
import ch.opum.tricktrack.data.ServerValidator
import ch.opum.tricktrack.ui.ClearableTextField
import ch.opum.tricktrack.ui.DialogAcceptButton
import ch.opum.tricktrack.ui.DialogDeclineButton
import ch.opum.tricktrack.ui.DialogResetButton
import ch.opum.tricktrack.ui.clearFocusOnTap
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSettingsDialog(
    onDismiss: () -> Unit,
    context: Context,
) {
    val appPreferences = remember { AppPreferences(context) }
    val serverValidator = remember { ServerValidator() }
    val coroutineScope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var osrmUrlInput by rememberSaveable { mutableStateOf("") }
    var photonUrlInput by rememberSaveable { mutableStateOf("") }
    var urlsLoaded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!urlsLoaded) {
            osrmUrlInput = appPreferences.getOsrmUrl()
            photonUrlInput = appPreferences.getPhotonUrl()
            urlsLoaded = true
        }
    }

    var osrmTestIcon by remember { mutableStateOf(Icons.Default.Refresh) }
    var osrmTestColor by remember { mutableStateOf(Color.Unspecified) }
    var isOsrmValid by rememberSaveable { mutableStateOf(value = false) }

    var photonTestIcon by remember { mutableStateOf(Icons.Default.Refresh) }
    var photonTestColor by remember { mutableStateOf(Color.Unspecified) }
    var isPhotonValid by rememberSaveable { mutableStateOf(false) }

    val errorColor = MaterialTheme.colorScheme.error
    val successColor = LocalSuccessColors.current.success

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
            Text(
                text = stringResource(R.string.api_settings_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            
            Spacer(modifier = Modifier.height(24.dp))

            // OSRM Section
            ServerConfigCard(
                title = stringResource(R.string.settings_osrm_server),
                url = osrmUrlInput,
                onUrlChange = {
                    osrmUrlInput = it
                    isOsrmValid = false
                    osrmTestIcon = Icons.Default.Refresh
                    osrmTestColor = Color.Unspecified
                },
                onReset = {
                    osrmUrlInput = AppPreferences.DEFAULT_OSRM_URL
                    isOsrmValid = false
                    osrmTestIcon = Icons.Default.Refresh
                    osrmTestColor = Color.Unspecified
                },
                onTest = {
                    coroutineScope.launch {
                        osrmTestIcon = Icons.Default.Refresh
                        osrmTestColor = Color.Unspecified
                        val valid = serverValidator.validateOsrm(osrmUrlInput)
                        isOsrmValid = valid
                        osrmTestIcon = if (valid) Icons.Default.CheckCircle else Icons.Default.Cancel
                        osrmTestColor = if (valid) successColor else errorColor
                    }
                },
                testIcon = osrmTestIcon,
                testColor = osrmTestColor,
                label = stringResource(R.string.osrm_server_url)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Photon Section
            ServerConfigCard(
                title = stringResource(R.string.settings_photon_geocoder),
                url = photonUrlInput,
                onUrlChange = {
                    photonUrlInput = it
                    isPhotonValid = false
                    photonTestIcon = Icons.Default.Refresh
                    photonTestColor = Color.Unspecified
                },
                onReset = {
                    photonUrlInput = AppPreferences.DEFAULT_PHOTON_URL
                    isPhotonValid = false
                    photonTestIcon = Icons.Default.Refresh
                    photonTestColor = Color.Unspecified
                },
                onTest = {
                    coroutineScope.launch {
                        photonTestIcon = Icons.Default.Refresh
                        photonTestColor = Color.Unspecified
                        val valid = serverValidator.validatePhoton(photonUrlInput)
                        isPhotonValid = valid
                        photonTestIcon = if (valid) Icons.Default.CheckCircle else Icons.Default.Cancel
                        photonTestColor = if (valid) successColor else errorColor
                    }
                },
                testIcon = photonTestIcon,
                testColor = photonTestColor,
                label = stringResource(R.string.photon_server_url)
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogResetButton(
                    onClick = {
                        osrmUrlInput = AppPreferences.DEFAULT_OSRM_URL
                        photonUrlInput = AppPreferences.DEFAULT_PHOTON_URL
                        isOsrmValid = false
                        isPhotonValid = false
                        osrmTestIcon = Icons.Default.Refresh
                        photonTestIcon = Icons.Default.Refresh
                        osrmTestColor = Color.Unspecified
                        photonTestColor = Color.Unspecified
                    }
                )
                Spacer(modifier = Modifier.weight(1f))
                DialogDeclineButton(onClick = onDismiss)
                DialogAcceptButton(
                    onClick = {
                        coroutineScope.launch {
                            appPreferences.setServerUrls(osrmUrlInput, photonUrlInput)
                            sheetState.hide()
                        }.invokeOnCompletion {
                            if (!sheetState.isVisible) onDismiss()
                        }
                    },
                    enabled = isOsrmValid && isPhotonValid
                )
            }
        }
    }
}

@Composable
fun ServerConfigCard(
    title: String,
    url: String,
    label: String,
    onUrlChange: (String) -> Unit,
    onReset: () -> Unit,
    onTest: () -> Unit,
    testIcon: ImageVector,
    testColor: Color
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
            ClearableTextField(
                value = url,
                onValueChange = onUrlChange,
                label = { Text(label) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isFilled = true
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.reset_to_defaults), style = MaterialTheme.typography.labelMedium)
                }
                
                val containerColor = if (testColor == Color.Unspecified) 
                    MaterialTheme.colorScheme.secondaryContainer 
                    else testColor
                val contentColor = if (testColor == Color.Unspecified) 
                    MaterialTheme.colorScheme.onSecondaryContainer 
                    else if (testColor == MaterialTheme.colorScheme.error) MaterialTheme.colorScheme.onError
                    else LocalSuccessColors.current.onSuccess

                Button(
                    onClick = onTest,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = containerColor,
                        contentColor = contentColor
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = testIcon, 
                        contentDescription = null, 
                        modifier = Modifier.size(18.dp), 
                        tint = contentColor
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.test_server), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
