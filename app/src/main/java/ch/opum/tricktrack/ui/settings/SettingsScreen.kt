package ch.opum.tricktrack.ui.settings

import ch.opum.tricktrack.ui.theme.LocalSuccessColors
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import ch.opum.tricktrack.ui.theme.SpecialThemeHelper
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.opum.tricktrack.R
import ch.opum.tricktrack.TripApplication
import ch.opum.tricktrack.data.DaySchedule
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.ScheduleSettings
import ch.opum.tricktrack.data.ScheduleTypeTarget
import ch.opum.tricktrack.logging.DebugExporter
import ch.opum.tricktrack.ui.ClearableTextField
import ch.opum.tricktrack.ui.ConfirmationBottomSheet
import ch.opum.tricktrack.ui.DialogAcceptButton
import ch.opum.tricktrack.ui.DialogDeclineButton
import ch.opum.tricktrack.ui.DialogResetButton
import ch.opum.tricktrack.ui.TimePickerDialog
import ch.opum.tricktrack.ui.ViewModelFactory
import ch.opum.tricktrack.ui.clearFocusOnTap
import ch.opum.tricktrack.ui.components.ColorPickerDialog
import ch.opum.tricktrack.ui.components.ExpandableSettingsGroup
import ch.opum.tricktrack.ui.components.SettingHelpBox
import ch.opum.tricktrack.ui.troubleshooting.TroubleshootingViewModel
import ch.opum.tricktrack.util.DistanceFormatter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

enum class TrackingMode {
    AUTO,
    BLUETOOTH,
    BOTH
}

@Composable
fun rememberPermissionHelper(): (TrackingMode, onSuccess: () -> Unit) -> Unit {
    val context = LocalContext.current
    var showDialog by rememberSaveable { mutableStateOf(value = false) }
    var dialogTitle by rememberSaveable { mutableStateOf("") }
    var dialogMessage by rememberSaveable { mutableStateOf("") }
    var onPositive by remember { mutableStateOf({}) }
    var confirmButtonText by rememberSaveable { mutableStateOf("OK") }

    var currentTrackingMode by rememberSaveable { mutableStateOf(TrackingMode.AUTO) }
    var onSuccessCallback by remember { mutableStateOf<(() -> Unit)?>(null) }
    var isRequestingLocation by rememberSaveable { mutableStateOf(value = false) }

    var checkAndRequest: ((TrackingMode, () -> Unit) -> Unit)? by remember { mutableStateOf(null) }

    val requestMultiplePermissionsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            val successful = if (isRequestingLocation) {
                permissions.entries.any { it.value }
            } else {
                permissions.entries.all { it.value }
            }

            if (successful) {
                onSuccessCallback?.let { callback -> checkAndRequest?.invoke(currentTrackingMode, callback) }
            }
        }

    val permDialogTitleBluetooth = stringResource(R.string.permission_dialog_title_bluetooth)
    val permDialogMessageBluetooth = stringResource(R.string.permission_dialog_message_bluetooth)
    val buttonOk = stringResource(R.string.button_ok)
    val permDialogTitleLocation = stringResource(R.string.permission_dialog_title_location)
    val permDialogMessageLocation = stringResource(R.string.permission_dialog_message_location)
    val permDialogTitleBackgroundLocation = stringResource(R.string.permission_dialog_title_background_location)
    val permDialogMessageBackgroundLocation = stringResource(R.string.permission_dialog_message_background_location)
    val openSettings = stringResource(R.string.open_settings)

    checkAndRequest = check@{ trackingMode, successCallback ->
        currentTrackingMode = trackingMode
        onSuccessCallback = successCallback

        if (needsBluetoothPermission(trackingMode) && !hasBluetoothPermissions(context)) {
            dialogTitle = permDialogTitleBluetooth
            dialogMessage = permDialogMessageBluetooth
            confirmButtonText = buttonOk
            onPositive = {
                isRequestingLocation = false
                requestBluetoothPermissions(requestMultiplePermissionsLauncher)
            }
            showDialog = true
            return@check
        }

        if (!hasForegroundLocationPermission(context)) {
            dialogTitle = permDialogTitleLocation
            dialogMessage = permDialogMessageLocation
            confirmButtonText = buttonOk
            onPositive = {
                isRequestingLocation = true
                requestForegroundLocation(requestMultiplePermissionsLauncher)
            }
            showDialog = true
            return@check
        }

        if (!hasBackgroundLocationPermission(context)) {
            dialogTitle = permDialogTitleBackgroundLocation
            dialogMessage = permDialogMessageBackgroundLocation
            confirmButtonText = openSettings
            onPositive = { openAppSettings(context) }
            showDialog = true
            return@check
        }

        if (!isBatteryOptimizationIgnored(context)) {
            dialogTitle = "Background Reliability"
            dialogMessage = "To ensure trips record while the screen is off, please update the battery setting:\n\n1. Tap 'Open Settings' below.\n2. Tap 'Battery'.\n3. Select 'Unrestricted'."
            confirmButtonText = "Open Settings"
            onPositive = { openAppSettings(context) }
            showDialog = true
            return@check
        }

        successCallback()
    }

    if (showDialog) {
        ConfirmationBottomSheet(
            title = dialogTitle,
            message = dialogMessage,
            onConfirm = {
                onPositive()
                showDialog = false
            },
            onDismiss = {
                showDialog = false
            },
        )
    }

    return { trackingMode, onSuccess -> checkAndRequest?.invoke(trackingMode, onSuccess) }
}

private fun hasForegroundLocationPermission(context: Context): Boolean {
    return (ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED) || (ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED)
}

private fun hasBackgroundLocationPermission(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
}

private fun hasBluetoothPermissions(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
}

private fun needsBluetoothPermission(trackingMode: TrackingMode): Boolean {
    return (trackingMode == TrackingMode.BLUETOOTH) || (trackingMode == TrackingMode.BOTH)
}

private fun requestForegroundLocation(launcher: ActivityResultLauncher<Array<String>>) {
    launcher.launch(
        arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    )
}

private fun requestBluetoothPermissions(launcher: ActivityResultLauncher<Array<String>>) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        launcher.launch(
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT
            )
        )
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    val uri: Uri = Uri.fromParts("package", context.packageName, null)
    intent.data = uri
    context.startActivity(intent)
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}


@SuppressLint("ShowToast")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    troubleshootingViewModel: TroubleshootingViewModel,
    showAboutDialog: Boolean,
    onDismissAboutDialog: () -> Unit,
    showLogsDialog: Boolean,
    onShowLogsDialog: () -> Unit,
    onDismissLogsDialog: () -> Unit
) {
    val context = LocalContext.current
    val application = context.applicationContext as TripApplication
    val backupViewModel: BackupViewModel = viewModel(factory = ViewModelFactory(application))
    val scope = rememberCoroutineScope()

    val isAutoTrackingEnabled by viewModel.isAutoTrackingEnabled.collectAsStateWithLifecycle()
    val isBluetoothTriggerEnabled by viewModel.isBluetoothTriggerEnabled.collectAsStateWithLifecycle()
    val selectedBluetoothDevices by viewModel.selectedBluetoothDevices.collectAsStateWithLifecycle()
    val defaultIsBusiness by viewModel.defaultIsBusiness.collectAsStateWithLifecycle()
    val isAllPermissionsGranted by viewModel.isAllPermissionsGranted.collectAsStateWithLifecycle()
    val expenseTrackingEnabled by viewModel.expenseTrackingEnabled.collectAsStateWithLifecycle()
    val expenseRatePerKm by viewModel.expenseRatePerKm.collectAsStateWithLifecycle()
    val expenseCurrency by viewModel.expenseCurrency.collectAsStateWithLifecycle()
    val isSmartLocationEnabled by viewModel.isSmartLocationEnabled.collectAsStateWithLifecycle()
    val smartLocationRadius by viewModel.smartLocationRadius.collectAsStateWithLifecycle()
    val isScheduleEnabled by viewModel.isScheduleEnabled.collectAsStateWithLifecycle()
    val isDistanceMonitoringEnabled by viewModel.isDistanceMonitoringEnabled.collectAsStateWithLifecycle()
    val distanceMonitoringSummary by viewModel.distanceMonitoringSummary.collectAsStateWithLifecycle()
    val stillnessTimer by viewModel.stillnessTimer.collectAsStateWithLifecycle()
    val minSpeed by viewModel.minSpeed.collectAsStateWithLifecycle()
    val minTripDistance by viewModel.minTripDistance.collectAsStateWithLifecycle()
    var pairedDevices by remember { mutableStateOf<Set<BluetoothDevice>>(emptySet()) }
    var showDeviceDialog by rememberSaveable { mutableStateOf(false) }
    var showPermissionSheet by rememberSaveable { mutableStateOf(false) }
    var showLastMovementSheet by rememberSaveable { mutableStateOf(false) }
    var showScheduleDialog by rememberSaveable { mutableStateOf(false) }
    var showServerSettingsDialog by rememberSaveable { mutableStateOf(false) } // New state for server settings
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }

    val permissionHelper = rememberPermissionHelper()
    var isBatteryOptimizationIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkPermissions(context)
                isBatteryOptimizationIgnored = isBatteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isBluetoothTriggerEnabled) {
        if (isBluetoothTriggerEnabled) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                val bluetoothManager = ContextCompat.getSystemService(context, BluetoothManager::class.java)
                val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter
                pairedDevices = bluetoothAdapter?.bondedDevices ?: emptySet()
            }
        }
    }

    if (showDeviceDialog) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showDeviceDialog = false },
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_bluetooth_select_devices_dialog_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_bluetooth_dialog_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(pairedDevices.toList()) { device ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.toggleBluetoothDevice(device.address)
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = device.name ?: stringResource(R.string.unknown_device),
                                modifier = Modifier.weight(1f)
                            )
                            Checkbox(
                                checked = selectedBluetoothDevices.contains(device.address),
                                onCheckedChange = null
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DialogAcceptButton(
                    onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            if (!sheetState.isVisible) showDeviceDialog = false
                        }
                    }
                )
                }
            }
        }
    }

    if (showPermissionSheet) {
        PermissionBottomSheet(
            onDismiss = { showPermissionSheet = false },
            viewModel = viewModel
        )
    }

    if (showLastMovementSheet) {
        LastMovementBottomSheet(
            viewModel = viewModel,
            onDismiss = { showLastMovementSheet = false }
        )
    }

    if (showLogsDialog) {
        LogsDialog(
            onDismiss = onDismissLogsDialog,
            viewModel = troubleshootingViewModel
        )
    }

    if (showAboutDialog) {
        val osmAttribution = stringResource(id = R.string.about_osm_attribution)
        val osmUrl = "https://www.openstreetmap.org/copyright"
        val osmAnnotatedString = buildAnnotatedString {
            withStyle(style = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)) {
                pushLink(LinkAnnotation.Url(osmUrl))
                append(osmAttribution)
                pop()
            }
        }

        val copyrightText = stringResource(R.string.about_copyright)
        val githubUrl = "https://github.com/OPUM-LABS/TrickTrack"
        val copyrightAnnotatedString = buildAnnotatedString {
            withStyle(style = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)) {
                pushLink(LinkAnnotation.Url(githubUrl))
                append(copyrightText)
                pop()
            }
        }

        val packageInfo = try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        val versionName = packageInfo?.versionName ?: "1.0.0"

        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissAboutDialog,
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.tricktrack_logo),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.about_version, versionName), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.about_license), style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = osmAnnotatedString,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = copyrightAnnotatedString,
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    stringResource(R.string.about_made_with_love), 
                    style = MaterialTheme.typography.labelSmall, 
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = { showPrivacyDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.about_privacy_policy))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            if (!sheetState.isVisible) onDismissAboutDialog()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.button_close))
                }
            }
        }
    }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(
            onDismiss = { showPrivacyDialog = false }
        )
    }

    if (showScheduleDialog) {
        ScheduleBottomSheet(
            viewModel = viewModel,
            onDismiss = { showScheduleDialog = false }
        )
    }

    if (showServerSettingsDialog) {
        ServerSettingsDialog(
            onDismiss = { showServerSettingsDialog = false },
            context = context
        )
    }

    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()

    LaunchedEffect(scrollState.isScrollInProgress) {
        if (scrollState.isScrollInProgress) {
            focusManager.clearFocus()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                })
            }
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val permissionHealth by viewModel.permissionHealth.collectAsStateWithLifecycle()
        if (permissionHealth is PermissionHealthState.Missing) {
            PermissionWarningBanner(onAction = { showPermissionSheet = true })
            Spacer(modifier = Modifier.height(16.dp))
        }

        val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
        val mapTheme by viewModel.mapTheme.collectAsStateWithLifecycle()
        val accentColorHex by viewModel.accentColorHex.collectAsStateWithLifecycle()
        val isDynamicColorEnabled by viewModel.isDynamicColorEnabled.collectAsStateWithLifecycle()
        val specialTheme by viewModel.specialTheme.collectAsStateWithLifecycle()
        val isWinterModeEnabled by viewModel.isWinterModeEnabled.collectAsStateWithLifecycle()
        val showSettingsHelp by viewModel.showSettingsHelp.collectAsStateWithLifecycle()
        var showColorPickerDialog by rememberSaveable { mutableStateOf(false) }

        if (showColorPickerDialog) {
            ColorPickerDialog(
                initialColorLong = accentColorHex,
                initialIsDynamic = isDynamicColorEnabled,
                initialSpecialTheme = specialTheme,
                onDismiss = { showColorPickerDialog = false },
                onSave = { selectedColor, isDynamic, selectedSpecialTheme ->
                    viewModel.setAccentColorHex(selectedColor)
                    viewModel.setIsDynamicColorEnabled(isDynamic)
                    viewModel.setSpecialTheme(selectedSpecialTheme)
                    showColorPickerDialog = false
                }
            )
        }

        ExpandableSettingsGroup(
            title = stringResource(R.string.settings_appearance_title),
            description = stringResource(R.string.settings_appearance_description),
            icon = Icons.Default.Palette,
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            ) {
                Column(Modifier.padding(16.dp)) {
                    val themeOptions = listOf(
                        stringResource(R.string.settings_theme_system) to "SYSTEM",
                        stringResource(R.string.settings_theme_light) to "LIGHT",
                        stringResource(R.string.settings_theme_dark) to "DARK"
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        themeOptions.forEachIndexed { index, (label, mode) ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = themeOptions.size
                                ),
                                onClick = { viewModel.setThemeMode(mode) },
                                selected = themeMode == mode,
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
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Text(label)
                            }
                        }
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_theme))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showColorPickerDialog = true }
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_accent_color_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        val headerGradient = SpecialThemeHelper.getHeaderGradient(specialTheme)
                        val previewModifier = if (headerGradient != null) {
                            Modifier.background(Brush.linearGradient(headerGradient))
                        } else if (isDynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.background(MaterialTheme.colorScheme.primary)
                        } else {
                            Modifier.background(Color(accentColorHex.toInt()))
                        }

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .then(previewModifier)
                                .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), CircleShape)
                        )
                    }

                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_accent_color))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Text(
                        text = stringResource(R.string.settings_map_theme_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val mapThemeOptions = listOf(
                        stringResource(R.string.settings_map_theme_auto) to "AUTO",
                        stringResource(R.string.settings_theme_light) to "LIGHT",
                        stringResource(R.string.settings_theme_dark) to "DARK"
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        mapThemeOptions.forEachIndexed { index, (label, mode) ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = mapThemeOptions.size
                                ),
                                onClick = { viewModel.setMapTheme(mode) },
                                selected = mapTheme == mode,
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
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Text(label)
                            }
                        }
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_map_theme))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.AcUnit,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 16.dp),
                            tint = if (isWinterModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_winter_mode_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.settings_winter_mode_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isWinterModeEnabled,
                            onCheckedChange = { viewModel.setWinterModeEnabled(it) }
                        )
                    }
                }
            }
        }

        ExpandableSettingsGroup(
            title = stringResource(R.string.settings_tracking_settings_title),
            description = stringResource(R.string.settings_tracking_settings_description),
            icon = Icons.Default.Sensors,
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            // Tracking Settings
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_automatic_tracking_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isAutoTrackingEnabled) MaterialTheme.colorScheme.onSurface 
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            )
                            Text(
                                text = stringResource(R.string.settings_automatic_tracking_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isAutoTrackingEnabled) MaterialTheme.colorScheme.onSurfaceVariant 
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                        Switch(
                            checked = isAutoTrackingEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    permissionHelper(TrackingMode.AUTO) {
                                        viewModel.onToggleAutoTracking(true)
                                    }
                                } else {
                                    viewModel.onToggleAutoTracking(false)
                                }
                            }
                        )
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_auto_tracking))
                    }
                    if (isAutoTrackingEnabled && !isBatteryOptimizationIgnored) {
                        Spacer(modifier = Modifier.height(8.dp))
                        BatteryWarningCard {
                            openAppSettings(context)
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val bluetoothSummary by viewModel.bluetoothSummary.collectAsStateWithLifecycle()
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = isBluetoothTriggerEnabled) { showDeviceDialog = true }
                        ) {
                            Text(
                                text = stringResource(R.string.settings_bluetooth_trigger_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isBluetoothTriggerEnabled) MaterialTheme.colorScheme.onSurface 
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            )
                            Text(
                                text = if (isBluetoothTriggerEnabled) bluetoothSummary + stringResource(R.string.settings_tap_to_change)
                                       else stringResource(R.string.settings_bluetooth_trigger_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isBluetoothTriggerEnabled) MaterialTheme.colorScheme.onSurfaceVariant 
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                        Switch(
                            checked = isBluetoothTriggerEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    permissionHelper(TrackingMode.BLUETOOTH) {
                                        viewModel.setBluetoothTriggerEnabled(true)
                                    }
                                } else {
                                    viewModel.setBluetoothTriggerEnabled(false)
                                }
                            }
                        )
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_bluetooth_trigger))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        var showDistanceDialog by rememberSaveable { mutableStateOf(false) }

                        if (showDistanceDialog) {
                            val distanceMonitoringRadius by viewModel.distanceMonitoringRadius.collectAsStateWithLifecycle()
                            val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
                            val displayRadius = DistanceFormatter.convertMetersToDisplayRadius(distanceMonitoringRadius, distanceUnit)
                            val shortUnitLabel = if (distanceUnit == DistanceUnit.KM) stringResource(R.string.unit_meters) else stringResource(R.string.unit_feet)
                            var tempRadius by remember(distanceMonitoringRadius, distanceUnit) { 
                                mutableStateOf(displayRadius.toString()) 
                            }
                            val dSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                            
                            ModalBottomSheet(
                                onDismissRequest = { showDistanceDialog = false },
                                sheetState = dSheetState,
                                dragHandle = { BottomSheetDefaults.DragHandle() }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clearFocusOnTap()
                                        .padding(horizontal = 24.dp)
                                        .padding(bottom = 32.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_distance_monitoring_title),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = stringResource(R.string.settings_distance_monitoring_description),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    ClearableTextField(
                                        value = tempRadius,
                                        onValueChange = { newValue: String -> if (newValue.all { char: Char -> char.isDigit() }) tempRadius = newValue },
                                        label = { Text(stringResource(R.string.settings_distance_monitoring_radius_label, shortUnitLabel.uppercase())) },
                                        modifier = Modifier.fillMaxWidth(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        suffix = { Text(if (distanceUnit == DistanceUnit.KM) "m" else "ft") },
                                        isFilled = true
                                    )
                                    Spacer(modifier = Modifier.height(32.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        DialogDeclineButton(onClick = { showDistanceDialog = false })
                                        Spacer(modifier = Modifier.width(12.dp))
                                        DialogAcceptButton(onClick = {
                                            val inputVal = tempRadius.toIntOrNull() ?: displayRadius
                                            val meters = DistanceFormatter.convertDisplayRadiusToMeters(inputVal, distanceUnit)
                                            viewModel.setDistanceMonitoringRadius(meters)
                                            scope.launch { dSheetState.hide() }.invokeOnCompletion {
                                                if (!dSheetState.isVisible) showDistanceDialog = false
                                            }
                                        })
                                    }
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = isDistanceMonitoringEnabled) { showDistanceDialog = true }
                        ) {
                            Text(
                                text = stringResource(R.string.settings_distance_monitoring_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isDistanceMonitoringEnabled) MaterialTheme.colorScheme.onSurface 
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            )
                            Text(
                                text = if (isDistanceMonitoringEnabled) distanceMonitoringSummary + stringResource(R.string.settings_tap_to_change)
                                       else stringResource(R.string.settings_distance_monitoring_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isDistanceMonitoringEnabled) MaterialTheme.colorScheme.onSurfaceVariant 
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                        Switch(
                            checked = isDistanceMonitoringEnabled,
                            onCheckedChange = { viewModel.setDistanceMonitoringEnabled(it) }
                        )
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_distance_monitoring))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val activeScheduleTarget by viewModel.activeScheduleTypeTarget.collectAsStateWithLifecycle()
                        val scheduleSummary by viewModel.scheduleSummary.collectAsStateWithLifecycle()

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showScheduleDialog = true }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.settings_enable_schedule_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isScheduleEnabled) MaterialTheme.colorScheme.onSurface 
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                )
                                if (isScheduleEnabled) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    val (badgeText, containerColor, contentColor) = when (activeScheduleTarget) {
                                        ScheduleTypeTarget.BUSINESS -> Triple(
                                            stringResource(R.string.trip_type_business),
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        ScheduleTypeTarget.PERSONAL -> Triple(
                                            stringResource(R.string.trip_type_personal),
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        ScheduleTypeTarget.NONE -> Triple(
                                            stringResource(R.string.schedule_status_inactive),
                                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                            MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = containerColor
                                    ) {
                                        Text(
                                            text = badgeText,
                                            modifier = Modifier.padding(
                                                horizontal = 6.dp,
                                                vertical = 2.dp
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = contentColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Text(
                                text = if (isScheduleEnabled) scheduleSummary + stringResource(R.string.settings_tap_to_edit) 
                                       else stringResource(R.string.settings_tap_to_configure),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isScheduleEnabled) MaterialTheme.colorScheme.onSurfaceVariant 
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                        Switch(
                            checked = isScheduleEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setScheduleEnabled(enabled)
                            }
                        )
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_schedule))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    var localStillnessTimer by remember(stillnessTimer) { mutableStateOf(stillnessTimer.toString()) }
                    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
                    val speedUnitLabel = DistanceFormatter.getSpeedUnitSuffix(distanceUnit)
                    val displayMinSpeed = DistanceFormatter.convertSpeed(minSpeed.toDouble(), distanceUnit).roundToInt()
                    var localMinSpeed by remember(minSpeed, distanceUnit) { mutableStateOf(displayMinSpeed.toString()) }

                    ClearableTextField(
                        value = localStillnessTimer,
                        onValueChange = { newValue ->
                            localStillnessTimer = newValue
                        },
                        label = { Text(stringResource(R.string.settings_stillness_timer_label)) },
                        placeholder = { Text("60") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused) {
                                    val seconds = localStillnessTimer.toIntOrNull() ?: 60
                                    viewModel.setStillnessTimer(seconds)
                                    localStillnessTimer = seconds.toString()
                                }
                            },
                        isFilled = true
                    )
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_stillness_timer))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    ClearableTextField(
                        value = localMinSpeed,
                        onValueChange = { newValue ->
                            localMinSpeed = newValue
                        },
                        label = { Text(stringResource(R.string.settings_min_speed_label, speedUnitLabel)) },
                        placeholder = { Text(displayMinSpeed.toString()) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused) {
                                    val inputVal = localMinSpeed.toIntOrNull() ?: displayMinSpeed
                                    val speedKmh = DistanceFormatter.speedToKmh(inputVal.toDouble(), distanceUnit).roundToInt()
                                    viewModel.setMinSpeed(speedKmh)
                                    localMinSpeed = inputVal.toString()
                                }
                            },
                        isFilled = true
                    )
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_min_speed))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    val shortDistUnitLabel = if (distanceUnit == DistanceUnit.KM) stringResource(R.string.unit_meters) else stringResource(R.string.unit_feet)
                    val displayMinTripDistance = DistanceFormatter.convertMetersToDisplayRadius(minTripDistance, distanceUnit)
                    var localMinTripDistance by remember(minTripDistance, distanceUnit) { mutableStateOf(displayMinTripDistance.toString()) }

                    ClearableTextField(
                        value = localMinTripDistance,
                        onValueChange = { newValue ->
                            localMinTripDistance = newValue
                        },
                        label = { Text(stringResource(R.string.settings_min_trip_distance_label, shortDistUnitLabel)) },
                        placeholder = { Text(displayMinTripDistance.toString()) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused) {
                                    val inputVal = localMinTripDistance.toIntOrNull() ?: displayMinTripDistance
                                    val meters = DistanceFormatter.convertDisplayRadiusToMeters(inputVal, distanceUnit)
                                    viewModel.setMinTripDistance(meters)
                                    localMinTripDistance = inputVal.toString()
                                }
                            },
                        isFilled = true
                    )
                    Text(
                        text = stringResource(R.string.settings_min_trip_distance_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp)
                    )
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_min_trip_distance))
                    }
                }
            }
        }

        ExpandableSettingsGroup(
            title = stringResource(R.string.settings_tracking_defaults_title),
            description = stringResource(R.string.settings_tracking_defaults_description),
            icon = Icons.Default.Tune,
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            // Trip Defaults
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val isOdometerModeEnabled by viewModel.isOdometerModeEnabled.collectAsStateWithLifecycle()
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_odometer_mode_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isOdometerModeEnabled) MaterialTheme.colorScheme.onSurface 
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            )
                            Text(
                                text = stringResource(R.string.settings_odometer_mode_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isOdometerModeEnabled) MaterialTheme.colorScheme.onSurfaceVariant 
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                        Switch(
                            checked = isOdometerModeEnabled,
                            onCheckedChange = { viewModel.setOdometerModeEnabled(it) }
                        )
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_odometer_mode))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_default_type_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isScheduleEnabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f) else MaterialTheme.colorScheme.onSurface
                        )
                        if (isScheduleEnabled) {
                            Text(
                                text = stringResource(R.string.settings_default_type_overridden_by_schedule),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val tripTypes = listOf(stringResource(R.string.trip_type_business), stringResource(R.string.trip_type_personal))
                    val icons = listOf(Icons.Default.Work, Icons.Default.Person)

                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        tripTypes.forEachIndexed { index, label ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = tripTypes.size
                                ),
                                onClick = { if (!isScheduleEnabled) viewModel.setDefaultTripType(index == 0) },
                                selected = (index == 0) == defaultIsBusiness,
                                enabled = !isScheduleEnabled,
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
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_default_type))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Text(
                        text = stringResource(R.string.settings_distance_unit_title),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
                    val unitOptions = listOf(
                        DistanceUnit.KM to stringResource(R.string.settings_unit_km),
                        DistanceUnit.MILES to stringResource(R.string.settings_unit_miles),
                        DistanceUnit.NAUTICAL_MILES to stringResource(R.string.settings_unit_nautical)
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        unitOptions.forEachIndexed { index, (unit, _) ->
                            SegmentedButton(
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = unitOptions.size
                                ),
                                onClick = { viewModel.setDistanceUnit(unit) },
                                selected = distanceUnit == unit,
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
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = when(unit) {
                                        DistanceUnit.KM -> "km"
                                        DistanceUnit.MILES -> "mi"
                                        DistanceUnit.NAUTICAL_MILES -> "NM"
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_distance_unit))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_smart_location_snapping_title),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isSmartLocationEnabled) MaterialTheme.colorScheme.onSurface 
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            )
                            Text(
                                text = stringResource(R.string.settings_smart_location_snapping_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSmartLocationEnabled) MaterialTheme.colorScheme.onSurfaceVariant 
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            )
                        }
                        Switch(
                            checked = isSmartLocationEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setSmartLocationEnabled(enabled)
                            }
                        )
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_smart_location))
                    }
                    if (isSmartLocationEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
                        val displayRadius = DistanceFormatter.convertMetersToDisplayRadius(smartLocationRadius, distanceUnit)
                        val shortUnitLabel = if (distanceUnit == DistanceUnit.KM) stringResource(R.string.unit_meters) else stringResource(R.string.unit_feet)
                        var localRadius by remember(smartLocationRadius, distanceUnit) { mutableStateOf(displayRadius.toString()) }

                        ClearableTextField(
                            value = localRadius,
                            onValueChange = { newValue ->
                                localRadius = newValue
                            },
                            label = { Text(stringResource(R.string.settings_smart_location_radius_label, shortUnitLabel)) },
                            placeholder = { Text(displayRadius.toString()) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focusState ->
                                    if (!focusState.isFocused) {
                                        val inputVal = localRadius.toIntOrNull() ?: displayRadius
                                        val meters = DistanceFormatter.convertDisplayRadiusToMeters(inputVal, distanceUnit)
                                        viewModel.setSmartLocationRadius(meters)
                                        localRadius = inputVal.toString()
                                    }
                                },
                            isFilled = true
                        )
                        if (showSettingsHelp) {
                            SettingHelpBox(helpText = stringResource(R.string.settings_help_smart_location_radius))
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.settings_calculate_expenses_title), 
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (expenseTrackingEnabled) MaterialTheme.colorScheme.onSurface 
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        )
                        Switch(
                            checked = expenseTrackingEnabled,
                            onCheckedChange = { viewModel.setExpenseTracking(it) }
                        )
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_calculate_expenses))
                    }

                    if (expenseTrackingEnabled) {
                        var localRate by remember { mutableStateOf(String.format(Locale.getDefault(), "%.2f", expenseRatePerKm)) }
                        var localCurrency by remember(expenseCurrency) { mutableStateOf(expenseCurrency) }
                        val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
                        val rateUnitLabel = DistanceFormatter.getUnitSuffix(distanceUnit)

                        LaunchedEffect(expenseRatePerKm) {
                            localRate = String.format(Locale.getDefault(), "%.2f", expenseRatePerKm)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ClearableTextField(
                                value = localRate,
                                onValueChange = { localRate = it },
                                label = { Text(stringResource(R.string.settings_expense_rate_label, rateUnitLabel), maxLines = 1, modifier = Modifier.basicMarquee()) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(0.62f)
                                    .onFocusChanged { focusState ->
                                        if (!focusState.isFocused) {
                                            val rate = localRate.toFloatOrNull() ?: 0f
                                            localRate = String.format(Locale.getDefault(), "%.2f", rate)
                                            viewModel.setExpenseRate(rate)
                                        }
                                    },
                                isFilled = true
                            )
                            ClearableTextField(
                                value = localCurrency,
                                onValueChange = { localCurrency = it },
                                label = { Text(stringResource(R.string.settings_expense_currency_label), maxLines = 1, modifier = Modifier.basicMarquee()) },
                                modifier = Modifier
                                    .weight(0.38f)
                                    .onFocusChanged {
                                        if (!it.isFocused) {
                                            viewModel.setExpenseCurrency(localCurrency)
                                        }
                                    },
                                isFilled = true
                            )
                        }
                        if (showSettingsHelp) {
                            SettingHelpBox(helpText = stringResource(R.string.settings_help_expense_rate_currency))
                        }
                    }
                }
            }
        }

        ExpandableSettingsGroup(
            title = stringResource(R.string.settings_backup_restore_title),
            description = stringResource(R.string.settings_backup_restore_description),
            icon = Icons.Default.Backup,
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            ) {
                Column(Modifier.padding(16.dp)) {
                    val exportLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.CreateDocument("application/json"),
                        onResult = { uri ->
                        uri?.let {
                            backupViewModel.createBackup(it) // Changed from exportBackup to createBackup
                        }
                    }
                    )

                    val importLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocument(),
                        onResult = { uri ->
                            if (uri != null) {
                                backupViewModel.restoreBackup(uri) // Changed from importBackup to restoreBackup
                            }
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val timeStamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault()).format(Date())
                                exportLauncher.launch("tricktrack-backup_$timeStamp.json")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    Icons.Default.Upload,
                                    contentDescription = stringResource(R.string.settings_backup_button),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.settings_backup_button),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            }
                        }

                        Button(
                            onClick = {
                                importLauncher.launch(arrayOf("application/json"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    Icons.Default.Download,
                                    contentDescription = stringResource(R.string.settings_restore_button),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.settings_restore_button),
                                    maxLines = 1,
                                    modifier = Modifier.basicMarquee()
                                )
                            }
                        }
                    }
                    if (showSettingsHelp) {
                        SettingHelpBox(helpText = stringResource(R.string.settings_help_manual_backup_restore))
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    BackupSettingsSection(viewModel = backupViewModel, showSettingsHelp = showSettingsHelp)
                }
            }
        }

        ExpandableSettingsGroup(
            title = stringResource(R.string.settings_advanced_settings_title),
            description = stringResource(R.string.settings_advanced_settings_description),
            icon = Icons.Default.Build,
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            // New Card for Server Settings
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showServerSettingsDialog = true },
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.api_settings_title))
                        Text(
                            stringResource(R.string.api_settings_description), // Assuming you'll add this string resource
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = stringResource(R.string.api_settings_title),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        ExpandableSettingsGroup(
            title = stringResource(R.string.settings_diagnostics_title),
            description = stringResource(R.string.settings_diagnostics_description),
            icon = Icons.Default.HealthAndSafety,
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showPermissionSheet = true },
                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.settings_permissions_check_title), modifier = Modifier.weight(1f))
                    if (isAllPermissionsGranted) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = stringResource(R.string.settings_permissions_all_granted_cd),
                            tint = LocalSuccessColors.current.success
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Cancel,
                                contentDescription = stringResource(R.string.settings_permissions_action_needed_cd),
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.settings_permissions_action_needed_text), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            HorizontalDivider()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showLastMovementSheet = true },
                shape = RoundedCornerShape(0.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_last_movement_title))
                        Text(
                            stringResource(R.string.settings_last_movement_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = stringResource(R.string.settings_last_movement_title),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            HorizontalDivider()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onShowLogsDialog() },
                shape = RoundedCornerShape(0.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.settings_logs_title), modifier = Modifier.weight(1f))
                    Icon(
                        Icons.Default.BugReport,
                        contentDescription = stringResource(R.string.settings_logs_title),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            HorizontalDivider()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        scope.launch {
                            DebugExporter.createAndShareDebugPackage(context)
                        }
                    },
                shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_export_debug),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.settings_export_debug_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        Icons.Default.Share,
                        contentDescription = stringResource(R.string.settings_export_debug),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LastMovementBottomSheet(
    viewModel: SettingsViewModel,
    onDismiss: () -> Unit
) {
    val motionSensorInfo by viewModel.motionSensorInfo.collectAsStateWithLifecycle()
    val lastMovementInfo by viewModel.lastMovementInfo.collectAsStateWithLifecycle()
    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = stringResource(R.string.settings_last_movement_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val sensor = motionSensorInfo
                    if (sensor != null) {
                        val sensorTimeStr = SimpleDateFormat("HH:mm:ss", LocalLocale.current.platformLocale).format(Date(sensor.timestamp))

                        Text(
                            text = stringResource(R.string.settings_motion_sensor_type, sensor.sensorName),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_motion_sensor_state, sensor.statusText),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sensor.isMotionDetected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.settings_motion_sensor_last_event, sensorTimeStr),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }

                    val info = lastMovementInfo
                    if (info != null) {
                        if (sensor != null) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        }
                        val timeStr = SimpleDateFormat("HH:mm:ss", LocalLocale.current.platformLocale).format(Date(info.timestamp))
                        val formattedDistance = DistanceFormatter.formatShort(info.distanceMeters / 1000.0, distanceUnit)
                        val speedUnit = DistanceFormatter.getSpeedUnitSuffix(distanceUnit)
                        val displaySpeed = DistanceFormatter.convertSpeed(info.speedKmh, distanceUnit)
                        val displayThreshold = DistanceFormatter.convertSpeed(info.speedThresholdKmh.toDouble(), distanceUnit)

                        Text(
                            text = stringResource(R.string.settings_last_movement_time, timeStr),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.settings_last_movement_details, formattedDistance, "%.1f".format(displaySpeed), speedUnit),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (info.speedKmh >= info.speedThresholdKmh) {
                                stringResource(R.string.settings_last_movement_above_threshold, info.counter)
                            } else {
                                stringResource(R.string.settings_last_movement_below_threshold, displayThreshold, speedUnit)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (info.speedKmh >= info.speedThresholdKmh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
else if (motionSensorInfo == null) {
                        Text(
                            text = stringResource(R.string.settings_last_movement_none),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                DialogDeclineButton(onClick = onDismiss)
            }
        }
    }
}

@Composable
fun BatteryWarningCard(onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        shape = MaterialTheme.shapes.extraSmall
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = stringResource(R.string.warning),
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.battery_optimization_warning),
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleBottomSheet(
    viewModel: SettingsViewModel,
    onDismiss: () -> Unit
) {
    val scheduleSettings by viewModel.scheduleSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Temporary state for the schedule
    val tempSchedule = remember { mutableStateMapOf<DayOfWeek, DaySchedule>() }
    var globalStartTime by remember { mutableStateOf(8 to 0) }
    var globalEndTime by remember { mutableStateOf(17 to 0) }
    var customizeIndividualDays by rememberSaveable { mutableStateOf(false) }
    var insideTarget by remember { mutableStateOf(scheduleSettings.insideTarget) }
    var outsideTarget by remember { mutableStateOf(scheduleSettings.outsideTarget) }

    LaunchedEffect(scheduleSettings) {
        insideTarget = scheduleSettings.insideTarget
        outsideTarget = scheduleSettings.outsideTarget
        if (scheduleSettings.dailySchedules.isNotEmpty()) {
            tempSchedule.clear()
            tempSchedule.putAll(scheduleSettings.dailySchedules)
            
            globalStartTime = scheduleSettings.globalStartHour to scheduleSettings.globalStartMinute
            globalEndTime = scheduleSettings.globalEndHour to scheduleSettings.globalEndMinute
            customizeIndividualDays = scheduleSettings.isCustomizeIndividualDays
        }
    }

    var showStartTimePicker by rememberSaveable { mutableStateOf(false) }
    var showEndTimePicker by rememberSaveable { mutableStateOf(false) }
    var dayForTimePicker by remember { mutableStateOf<DayOfWeek?>(null) }

    if (showStartTimePicker || showEndTimePicker) {
        val daySched = dayForTimePicker?.let { tempSchedule[it] }
        val initialTime = if (daySched == null) {
            if (showStartTimePicker) globalStartTime else globalEndTime
        } else {
            if (showStartTimePicker) daySched.startHour to daySched.startMinute else daySched.endHour to daySched.endMinute
        }
        
        val timePickerState = rememberTimePickerState(
            initialHour = initialTime.first,
            initialMinute = initialTime.second
        )

        TimePickerDialog(
            onDismissRequest = { 
                showStartTimePicker = false
                showEndTimePicker = false
                dayForTimePicker = null
            },
            title = stringResource(if (showStartTimePicker) R.string.start_time_label else R.string.end_time_label),
            confirmButton = {
                Button(onClick = {
                    val day = dayForTimePicker
                    val current = day?.let { tempSchedule[it] }
                    if (day == null) {
                        if (showStartTimePicker) globalStartTime = timePickerState.hour to timePickerState.minute
                        else globalEndTime = timePickerState.hour to timePickerState.minute
                    } else if (current != null) {
                        tempSchedule[day] = if (showStartTimePicker) {
                            current.copy(startHour = timePickerState.hour, startMinute = timePickerState.minute)
                        } else {
                            current.copy(endHour = timePickerState.hour, endMinute = timePickerState.minute)
                        }
                    }
                    showStartTimePicker = false
                    showEndTimePicker = false
                    dayForTimePicker = null
                }) {
                    Text(stringResource(R.string.button_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { 
                    showStartTimePicker = false
                    showEndTimePicker = false
                    dayForTimePicker = null
                }) {
                    Text(stringResource(R.string.button_cancel))
                }
            }
        ) {
            TimePicker(state = timePickerState)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.settings_schedule_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Start)
            )

            Spacer(modifier = Modifier.height(20.dp))

            // During Scheduled Hours Target
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = stringResource(R.string.schedule_during_hours_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))

                val targets = listOf(
                    Triple(ScheduleTypeTarget.NONE, stringResource(R.string.schedule_target_none), Icons.Default.Block),
                    Triple(ScheduleTypeTarget.BUSINESS, stringResource(R.string.trip_type_business), Icons.Default.Work),
                    Triple(ScheduleTypeTarget.PERSONAL, stringResource(R.string.trip_type_personal), Icons.Default.Person)
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    targets.forEachIndexed { index, (target, label, icon) ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = targets.size),
                            onClick = { insideTarget = target },
                            selected = insideTarget == target,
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
                                    imageVector = icon,
                                    contentDescription = label,
                                    modifier = Modifier
                                        .padding(start = 4.dp)
                                        .size(ButtonDefaults.IconSize)
                                )
                            }
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Outside Scheduled Hours Target
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = stringResource(R.string.schedule_outside_hours_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))

                val targets = listOf(
                    Triple(ScheduleTypeTarget.NONE, stringResource(R.string.schedule_target_none), Icons.Default.Block),
                    Triple(ScheduleTypeTarget.BUSINESS, stringResource(R.string.trip_type_business), Icons.Default.Work),
                    Triple(ScheduleTypeTarget.PERSONAL, stringResource(R.string.trip_type_personal), Icons.Default.Person)
                )

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    targets.forEachIndexed { index, (target, label, icon) ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = targets.size),
                            onClick = { outsideTarget = target },
                            selected = outsideTarget == target,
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
                                    imageVector = icon,
                                    contentDescription = label,
                                    modifier = Modifier
                                        .padding(start = 4.dp)
                                        .size(ButtonDefaults.IconSize)
                                )
                            }
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(16.dp))

            Spacer(modifier = Modifier.height(24.dp))

            if (!customizeIndividualDays) {
                // Side-by-side Time Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TimeSelectionCard(
                        label = stringResource(R.string.schedule_from),
                        hour = globalStartTime.first,
                        minute = globalStartTime.second,
                        onClick = { showStartTimePicker = true },
                        modifier = Modifier.weight(1f)
                    )
                    TimeSelectionCard(
                        label = stringResource(R.string.schedule_to),
                        hour = globalEndTime.first,
                        minute = globalEndTime.second,
                        onClick = { showEndTimePicker = true },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            val weekdays = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
                            tempSchedule.keys.forEach { day ->
                                tempSchedule[day]?.let { tempSchedule[day] = it.copy(isEnabled = weekdays.contains(day)) }
                            }
                        },
                        label = { Text(stringResource(R.string.schedule_weekdays)) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            val weekend = listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
                            tempSchedule.keys.forEach { day ->
                                tempSchedule[day]?.let { tempSchedule[day] = it.copy(isEnabled = weekend.contains(day)) }
                            }
                        },
                        label = { Text(stringResource(R.string.schedule_weekend)) }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            tempSchedule.keys.forEach { day ->
                                tempSchedule[day]?.let { tempSchedule[day] = it.copy(isEnabled = true) }
                            }
                        },
                        label = { Text(stringResource(R.string.schedule_all_days)) }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Day Selector Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DayOfWeek.entries.forEach { day ->
                        val isEnabled = tempSchedule[day]?.isEnabled == true
                        val dayLabel = day.getDisplayName(TextStyle.SHORT, LocalLocale.current.platformLocale)
                        Surface(
                            modifier = Modifier
                                .widthIn(min = 42.dp)
                                .height(40.dp)
                                .clickable {
                                    tempSchedule[day]?.let { tempSchedule[day] = it.copy(isEnabled = !isEnabled) }
                                },
                            shape = MaterialTheme.shapes.extraSmall,
                            color = if (isEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            border = if (isEnabled) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }

            // Advanced Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.schedule_customize_individual_days),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = customizeIndividualDays,
                    onCheckedChange = { customizeIndividualDays = it }
                )
            }

            if (customizeIndividualDays) {
                Spacer(modifier = Modifier.height(16.dp))
                tempSchedule.toSortedMap().forEach { (day, schedule) ->
                    if (schedule.isEnabled) {
                        IndividualDayRow(
                            day = day,
                            schedule = schedule,
                            onStartTimeClick = { 
                                dayForTimePicker = day
                                showStartTimePicker = true 
                            },
                            onEndTimeClick = { 
                                dayForTimePicker = day
                                showEndTimePicker = true 
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DialogResetButton(
                    onClick = {
                        if (!customizeIndividualDays) {
                            globalStartTime = 8 to 0
                            globalEndTime = 17 to 0
                            DayOfWeek.entries.forEach { day ->
                                tempSchedule[day] = (tempSchedule[day] ?: DaySchedule(true, 8, 0, 17, 0)).copy(isEnabled = true)
                            }
                        } else {
                            DayOfWeek.entries.forEach { day ->
                                tempSchedule[day] = DaySchedule(true, 8, 0, 17, 0)
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.weight(1f))
                DialogDeclineButton(onClick = onDismiss)
                DialogAcceptButton(
                    onClick = {
                        viewModel.updateScheduleSettings(
                            ScheduleSettings(
                                target = scheduleSettings.target,
                                isCustomizeIndividualDays = customizeIndividualDays,
                                globalStartHour = globalStartTime.first,
                                globalStartMinute = globalStartTime.second,
                                globalEndHour = globalEndTime.first,
                                globalEndMinute = globalEndTime.second,
                                dailySchedules = tempSchedule.toMap(),
                                insideTarget = insideTarget,
                                outsideTarget = outsideTarget
                            )
                        )
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            if (!sheetState.isVisible) onDismiss()
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun TimeSelectionCard(
    label: String,
    hour: Int,
    minute: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.small
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, style = MaterialTheme.typography.labelMedium)
            Text(
                text = String.format(LocalLocale.current.platformLocale, "%02d:%02d", hour, minute),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun IndividualDayRow(
    day: DayOfWeek,
    schedule: DaySchedule,
    onStartTimeClick: () -> Unit,
    onEndTimeClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(dayToResId(day)),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier
                .widthIn(min = 90.dp, max = 115.dp)
                .basicMarquee()
        )
        IndividualTimeButton(
            timeText = String.format(LocalLocale.current.platformLocale, "%02d:%02d", schedule.startHour, schedule.startMinute),
            onClick = onStartTimeClick,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "–",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        IndividualTimeButton(
            timeText = String.format(LocalLocale.current.platformLocale, "%02d:%02d", schedule.endHour, schedule.endMinute),
            onClick = onEndTimeClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun IndividualTimeButton(
    timeText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun dayToResId(day: DayOfWeek): Int {
    return when (day) {
        DayOfWeek.MONDAY -> R.string.day_monday
        DayOfWeek.TUESDAY -> R.string.day_tuesday
        DayOfWeek.WEDNESDAY -> R.string.day_wednesday
        DayOfWeek.THURSDAY -> R.string.day_thursday
        DayOfWeek.FRIDAY -> R.string.day_friday
        DayOfWeek.SATURDAY -> R.string.day_saturday
        DayOfWeek.SUNDAY -> R.string.day_sunday
    }
}

@Composable
fun PermissionWarningBanner(onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.permission_banner_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.permission_banner_desc),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(stringResource(R.string.permission_banner_action))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionBottomSheet(
    onDismiss: () -> Unit,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    val permissionStatus by viewModel.permissionsStatus.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.checkPermissions(context)
    }

    // Re-check permissions when coming back to foreground
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = stringResource(R.string.permission_status_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))

            permissionStatus.forEach { status ->
                PermissionRow(
                    status = status,
                    onEnable = {
                        when (val req = status.requirement) {
                            PermissionRequirement.BatteryOptimization -> {
                                try {
                                    @SuppressLint("BatteryLife")
                                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    context.startActivity(intent)
                                }
                            }
                            else -> {
                                if (req.permission != null) {
                                    permissionLauncher.launch(req.permission)
                                }
                            }
                        }
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            }

            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                        if (!sheetState.isVisible) onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.button_done))
            }
        }
    }
}

@Composable
fun PermissionRow(
    status: PermissionStatus,
    onEnable: () -> Unit
) {
    val requirement = status.requirement
    ListItem(
        headlineContent = {
            Text(
                text = stringResource(requirement.titleRes),
                fontWeight = FontWeight.SemiBold,
                color = if (status.isGranted) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f) 
                        else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = {
            Text(
                text = stringResource(requirement.descriptionRes),
                style = MaterialTheme.typography.bodySmall,
                color = if (status.isGranted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = requirement.icon,
                contentDescription = null,
                tint = if (status.isGranted) LocalSuccessColors.current.success else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            if (status.isGranted) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.permission_granted_cd),
                    tint = LocalSuccessColors.current.success.copy(alpha = 0.6f)
                )
            } else {
                TextButton(onClick = onEnable) {
                    Text(stringResource(R.string.permission_enable), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}
