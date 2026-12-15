package ch.opum.tricktrack

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import ch.opum.tricktrack.ui.theme.Grey10
import ch.opum.tricktrack.ui.theme.accentColor
import ch.opum.tricktrack.ui.theme.SpecialThemeHelper
import ch.opum.tricktrack.ui.theme.rememberCurrentHour
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.place.SavedPlace
import ch.opum.tricktrack.ui.ConfirmationBottomSheet
import ch.opum.tricktrack.ui.ExportFormatDialog
import ch.opum.tricktrack.ui.FilterDialog
import ch.opum.tricktrack.ui.TripTrigger
import ch.opum.tricktrack.ui.MergeValidationResult
import ch.opum.tricktrack.ui.AppViewModel
import ch.opum.tricktrack.ui.ExportViewModel
import ch.opum.tricktrack.ui.TripEditViewModel
import ch.opum.tricktrack.ui.TripListViewModel
import ch.opum.tricktrack.ui.ViewModelFactory
import ch.opum.tricktrack.ui.review.ReviewViewModel
import ch.opum.tricktrack.ui.settings.SettingsViewModel
import ch.opum.tricktrack.ui.clearFocusOnTap
import ch.opum.tricktrack.ui.components.BulkEditTripsDialog
import ch.opum.tricktrack.ui.components.MergeTripsDialog
import ch.opum.tricktrack.ui.components.LocalMapTheme
import ch.opum.tricktrack.ui.components.PencilHelpHint
import ch.opum.tricktrack.ui.components.LocalSnowObstacleRegistry
import ch.opum.tricktrack.ui.components.SnowObstacleRegistry
import ch.opum.tricktrack.ui.components.SnowOverlay
import ch.opum.tricktrack.ui.navigation.Route
import ch.opum.tricktrack.ui.trips.EditTripDialog
import ch.opum.tricktrack.ui.trips.TripScreen
import ch.opum.tricktrack.ui.navigation.Screen
import ch.opum.tricktrack.ui.onboarding.OnboardingScreen
import ch.opum.tricktrack.ui.place.AddEditPlaceDialog
import ch.opum.tricktrack.ui.place.FavouritesViewModel
import ch.opum.tricktrack.ui.place.PlacesListScreen
import ch.opum.tricktrack.ui.review.ReviewScreen
import ch.opum.tricktrack.ui.settings.SettingsScreen
import ch.opum.tricktrack.ui.theme.TrickTrackTheme
import ch.opum.tricktrack.ui.troubleshooting.TroubleshootingViewModel
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val _currentIntent = MutableStateFlow<Intent?>(null)
    val currentIntent: StateFlow<Intent?> = _currentIntent

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }

        _currentIntent.value = intent // Set initial intent

        setContent {
            val viewModelFactory = remember { ViewModelFactory(application) }
            val appViewModel: AppViewModel = viewModel(factory = viewModelFactory)
            val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
            val mapTheme by appViewModel.mapTheme.collectAsStateWithLifecycle()
            val accentColorHex by appViewModel.accentColorHex.collectAsStateWithLifecycle()
            val isDynamicColorEnabled by appViewModel.isDynamicColorEnabled.collectAsStateWithLifecycle()
            val specialTheme by appViewModel.specialTheme.collectAsStateWithLifecycle()

            TrickTrackTheme(
                themeMode = themeMode,
                accentColorHex = accentColorHex,
                dynamicColor = isDynamicColorEnabled,
                specialTheme = specialTheme
            ) {
                CompositionLocalProvider(LocalMapTheme provides mapTheme) {
                    MainScreen(
                        currentIntent = currentIntent,
                        viewModelFactory = viewModelFactory
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        _currentIntent.value = intent // Update the StateFlow with new intent
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    currentIntent: StateFlow<Intent?>,
    viewModelFactory: ViewModelFactory
) {
    val navController = rememberNavController()
    val appViewModel: AppViewModel = viewModel(factory = viewModelFactory)
    val reviewViewModel: ReviewViewModel = viewModel(factory = viewModelFactory)
    val listViewModel: TripListViewModel = viewModel(factory = viewModelFactory)
    val editViewModel: TripEditViewModel = viewModel(factory = viewModelFactory)
    val exportViewModel: ExportViewModel = viewModel(factory = viewModelFactory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = viewModelFactory)
    val favouritesViewModel: FavouritesViewModel = viewModel(factory = viewModelFactory)
    val troubleshootingViewModel: TroubleshootingViewModel = viewModel(factory = viewModelFactory)
    val reviewCount by appViewModel.reviewCount.collectAsStateWithLifecycle()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentScreen = Screen.of(currentDestination)
    val hasCompletedOnboarding by appViewModel.hasCompletedOnboarding.collectAsStateWithLifecycle()
    val isDynamicColorEnabled by appViewModel.isDynamicColorEnabled.collectAsStateWithLifecycle()
    val specialTheme by appViewModel.specialTheme.collectAsStateWithLifecycle()
    val accentColorHex by appViewModel.accentColorHex.collectAsStateWithLifecycle()
    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
    val isSystemDark = isSystemInDarkTheme()
    val isDarkTheme = when (themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> isSystemDark
    }
    val isWinterModeEnabled by appViewModel.isWinterModeEnabled.collectAsStateWithLifecycle()
    val snowObstacleRegistry = remember { SnowObstacleRegistry() }
    val selectedTripIds by listViewModel.selectedTripIds.collectAsStateWithLifecycle()

    BackHandler(enabled = currentScreen == Screen.TripList && selectedTripIds.isNotEmpty()) {
        listViewModel.clearTripSelection()
    }

    LaunchedEffect(currentScreen) {
        if (currentScreen != Screen.TripList && selectedTripIds.isNotEmpty()) {
            listViewModel.clearTripSelection()
        }
    }

    val startDestination = remember(hasCompletedOnboarding) {
        if (hasCompletedOnboarding) Route.TripList else Route.Onboarding
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val latestIntent by currentIntent.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        exportViewModel.pdfFileCreated.collect { uri ->
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(
                    shareIntent,
                    "Share trips PDF"
                ),
            )
        }
    }

    LaunchedEffect(latestIntent) {
        latestIntent?.let { intent ->
            if (intent.action == LocationService.ACTION_STOP) {
                appViewModel.stopTrip()
                navController.navigate(Route.Review) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
                // Consume the action so it doesn't trigger again
                intent.action = null
            } else if (intent.getBooleanExtra("NAVIGATE_TO_REVIEW", false)) {
                navController.navigate(Route.Review) {
                    // Clear back stack to prevent navigating back to the previous screen
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
                // Consume the extra so it doesn't trigger again on recomposition
                intent.removeExtra("NAVIGATE_TO_REVIEW")
            }
        }
    }

    // States and Launchers for TripScreen's FAB and related dialogs, moved to MainScreen
    var selectedTripToEdit by remember { mutableStateOf<Trip?>(null) }
    var triggerAddInFavourites by rememberSaveable { mutableIntStateOf(0) }

    // State for PlacesListScreen dialog
    var showAddEditPlaceDialog by rememberSaveable { mutableStateOf(value = false) }
    var selectedPlaceToEdit by remember { mutableStateOf<SavedPlace?>(null) }

    // State for Settings dialogs
    var showLogsDialog by rememberSaveable { mutableStateOf(value = false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(value = false) }


    val foregroundLocationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        if ((permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) || (permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true)) {
            appViewModel.startTrip(TripTrigger.MANUAL)
        } else {
            Toast.makeText(
                context,
                "Foreground location permission denied. Cannot start manual trip.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    selectedTripToEdit?.let { trip ->
        EditTripDialog(
            trip = trip,
            onDismiss = { selectedTripToEdit = null },
            onSave = { updatedTrip ->
                editViewModel.updateTrip(updatedTrip)
                selectedTripToEdit = null
            },
            onDelete = {
                listViewModel.deleteTrip(trip)
                selectedTripToEdit = null
            },
            favouritesViewModel = favouritesViewModel,
            editViewModel = editViewModel
        )
    }

    if (showAddEditPlaceDialog) {
        AddEditPlaceDialog(
            place = selectedPlaceToEdit,
            onDismiss = { showAddEditPlaceDialog = false },
            onSave = { name, address, latitude, longitude ->
                val placeToUpdate = selectedPlaceToEdit
                if (placeToUpdate == null) {
                    favouritesViewModel.addPlace(name, latitude, longitude)
                } else {
                    favouritesViewModel.updatePlace(
                        placeToUpdate,
                        name,
                        address,
                        latitude,
                        longitude
                    )
                }
                showAddEditPlaceDialog = false
            },
            onDelete = {
                selectedPlaceToEdit?.let { favouritesViewModel.deletePlace(it) }
                showAddEditPlaceDialog = false
            },
            favouritesViewModel = favouritesViewModel
        )
    }

    CompositionLocalProvider(LocalSnowObstacleRegistry provides snowObstacleRegistry) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
            if (currentScreen != Screen.Onboarding) {
                val currentHour = rememberCurrentHour()
                val headerGradient = SpecialThemeHelper.getHeaderGradient(specialTheme, currentHour)
                val rawAccentColor = accentColor(accentColorHex)
                val isHeaderDark = if (headerGradient != null) {
                    SpecialThemeHelper.isGradientDark(headerGradient)
                } else if (isDynamicColorEnabled) {
                    isDarkTheme
                } else {
                    (0.299f * rawAccentColor.red + 0.587f * rawAccentColor.green + 0.114f * rawAccentColor.blue) < 0.6f
                }

                val topAppBarColors = if (headerGradient != null) {
                    val contentColor = if (isHeaderDark) Color.White else Grey10
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                        titleContentColor = contentColor,
                        actionIconContentColor = contentColor,
                        navigationIconContentColor = contentColor
                    )
                } else {
                    val contentColor = if (isHeaderDark) Color.White else Grey10
                    val containerColor = if (isDynamicColorEnabled) MaterialTheme.colorScheme.surface else rawAccentColor
                    val titleActionColor = if (isDynamicColorEnabled) MaterialTheme.colorScheme.onSurface else contentColor

                    TopAppBarDefaults.topAppBarColors(
                        containerColor = containerColor,
                        scrolledContainerColor = containerColor,
                        titleContentColor = titleActionColor,
                        actionIconContentColor = titleActionColor,
                        navigationIconContentColor = titleActionColor
                    )
                }

                val isSelectionMode = currentScreen == Screen.TripList && selectedTripIds.isNotEmpty()

                TopAppBar(
                    modifier = if (headerGradient != null) {
                        Modifier.background(Brush.horizontalGradient(headerGradient))
                    } else {
                        Modifier
                    },
                    navigationIcon = {
                        if (isSelectionMode) {
                            IconButton(onClick = { listViewModel.clearTripSelection() }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.action_cancel_selection)
                                )
                            }
                        }
                    },
                    title = {
                        val title = if (isSelectionMode) {
                            stringResource(R.string.selected_trips_count, selectedTripIds.size)
                        } else {
                            when (currentScreen) {
                                Screen.TripList -> stringResource(R.string.screen_title_trips)
                                Screen.Review -> stringResource(R.string.screen_title_review)
                                Screen.PlacesList -> stringResource(R.string.screen_title_favourites)
                                Screen.Settings -> stringResource(R.string.screen_title_settings)
                                else -> ""
                            }
                        }
                        if (title.isNotEmpty()) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    },
                    colors = topAppBarColors,
                    actions = {
                        when (currentScreen) {
                            Screen.TripList -> {
                                if (isSelectionMode) {
                                    var showBulkEditDialog by rememberSaveable { mutableStateOf(false) }
                                    var showMergeDialog by rememberSaveable { mutableStateOf(false) }
                                    var showDeleteConfirmationDialog by rememberSaveable { mutableStateOf(false) }
                                    val confirmedTrips by listViewModel.confirmedTrips.collectAsStateWithLifecycle()
                                    val distanceUnit by listViewModel.distanceUnit.collectAsStateWithLifecycle()
                                    val isOdometerModeEnabled by listViewModel.isOdometerModeEnabled.collectAsStateWithLifecycle()
                                    val allVehicles by listViewModel.allVehicles.collectAsStateWithLifecycle()

                                    IconButton(onClick = { showBulkEditDialog = true }) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = stringResource(R.string.action_bulk_edit_trips)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val selectedTripsList = confirmedTrips
                                                .map { it.trip }
                                                .filter { it.id in selectedTripIds }
                                            val validation = listViewModel.validateMerge(selectedTripsList)
                                            when (validation) {
                                                is MergeValidationResult.Valid -> {
                                                    showMergeDialog = true
                                                }
                                                is MergeValidationResult.TooFewTrips -> {
                                                    Toast.makeText(context, R.string.merge_trips_consecutive_warning, Toast.LENGTH_SHORT).show()
                                                }
                                                is MergeValidationResult.DifferentVehicles -> {
                                                    Toast.makeText(context, R.string.merge_trips_same_vehicle_warning, Toast.LENGTH_SHORT).show()
                                                }
                                                is MergeValidationResult.NotConsecutive -> {
                                                    Toast.makeText(context, R.string.merge_trips_consecutive_warning, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.MergeType,
                                            contentDescription = stringResource(R.string.action_merge_trips)
                                        )
                                    }

                                    IconButton(onClick = { showDeleteConfirmationDialog = true }) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.action_delete)
                                        )
                                    }

                                    if (showDeleteConfirmationDialog) {
                                        ConfirmationBottomSheet(
                                            title = stringResource(R.string.delete_selected_trips_title),
                                            message = pluralStringResource(R.plurals.delete_selected_trips_confirmation, selectedTripIds.size, selectedTripIds.size),
                                            icon = Icons.Default.Delete,
                                            onConfirm = {
                                                listViewModel.deleteSelectedTrips()
                                                showDeleteConfirmationDialog = false
                                            },
                                            onDismiss = { showDeleteConfirmationDialog = false }
                                        )
                                    }

                                    if (showBulkEditDialog) {
                                        val selectedTripsList = remember(selectedTripIds, confirmedTrips) {
                                            confirmedTrips
                                                .map { it.trip }
                                                .filter { it.id in selectedTripIds }
                                        }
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
                                        val selectedTripsList = remember(selectedTripIds, confirmedTrips) {
                                            confirmedTrips
                                                .map { it.trip }
                                                .filter { it.id in selectedTripIds }
                                                .sortedBy { it.date.time }
                                        }
                                        val vehicle = remember(selectedTripsList, allVehicles) {
                                            val vId = selectedTripsList.firstOrNull()?.vehicleId
                                            allVehicles.find { it.id == vId }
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
                                } else {
                                var showFilterDialog by rememberSaveable { mutableStateOf(value = false) }
                                var showExportDialog by rememberSaveable { mutableStateOf(value = false) }
                                val isFilterActive by listViewModel.isFilterActive.collectAsStateWithLifecycle()
                                var showAddManualTripDialog by rememberSaveable { mutableStateOf(false) }
                                var showDeleteConfirmationDialog by rememberSaveable { mutableStateOf(false) }

                                IconButton(onClick = { showAddManualTripDialog = true }) {
                                    Icon(Icons.Default.Add, stringResource(R.string.action_add_manual_trip))
                                }
                                IconButton(onClick = { showDeleteConfirmationDialog = true }) {
                                    Icon(Icons.Default.Delete, stringResource(R.string.action_delete))
                                }
                                IconButton(
                                    onClick = { showFilterDialog = true },
                                    modifier = if (isFilterActive) {
                                        Modifier.background(
                                            color = LocalContentColor.current.copy(alpha = 0.20f),
                                            shape = CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                ) {
                                    if (isFilterActive) {
                                        BadgedBox(
                                            badge = {
                                                Badge(
                                                    containerColor = if (isHeaderDark) Color.White else Grey10
                                                )
                                            }
                                        ) {
                                            Icon(
                                                Icons.Default.FilterList,
                                                contentDescription = stringResource(R.string.action_filter),
                                                tint = LocalContentColor.current
                                            )
                                        }
                                    } else {
                                        Icon(
                                            Icons.Default.FilterList,
                                            contentDescription = stringResource(R.string.action_filter),
                                            tint = LocalContentColor.current
                                        )
                                    }
                                }
                                IconButton(onClick = { showExportDialog = true }) {
                                    Icon(Icons.Default.FileDownload, stringResource(R.string.action_export))
                                }

                                if (showExportDialog) {
                                    ExportFormatDialog(
                                        onDismiss = { showExportDialog = false },
                                        onExportCsvClicked = { exportAll ->
                                            scope.launch {
                                                val uri = exportViewModel.exportCsv(
                                                    if (exportAll) listViewModel.allConfirmedTrips.value else listViewModel.confirmedTrips.value
                                                )
                                                uri?.let {
                                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/csv"
                                                        putExtra(Intent.EXTRA_STREAM, it)
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    context.startActivity(
                                                        Intent.createChooser(
                                                            shareIntent,
                                                            "Share trips CSV"
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        onExportPdfClicked = { exportAll ->
                                            exportViewModel.exportPdf(
                                                if (exportAll) listViewModel.allConfirmedTrips.value else listViewModel.confirmedTrips.value,
                                                listViewModel.filterState.value
                                            )
                                            showExportDialog = false
                                        },
                                        viewModel = exportViewModel,
                                        listViewModel = listViewModel,
                                        appViewModel = appViewModel
                                    )
                                }

                                if (showFilterDialog) {
                                    val currentFilterState by listViewModel.filterState.collectAsStateWithLifecycle()
                                    val allVehicles by listViewModel.allVehicles.collectAsStateWithLifecycle()
                                    val showSettingsHelp by appViewModel.showSettingsHelp.collectAsStateWithLifecycle()
                                    val showInlineHelpHint by appViewModel.showInlineHelpHint.collectAsStateWithLifecycle()
                                    FilterDialog(
                                        currentFilterState = currentFilterState,
                                        allVehicles = allVehicles,
                                        showSettingsHelp = showSettingsHelp,
                                        showHelpHint = showInlineHelpHint,
                                        onToggleHelp = { appViewModel.toggleShowSettingsHelp() },
                                        onApplyFilter = { newFilterState ->
                                            listViewModel.updateFilter(newFilterState)
                                            showFilterDialog = false
                                        },
                                        onDismiss = { showFilterDialog = false }
                                    )
                                }

                                if (showDeleteConfirmationDialog) {
                                    val filteredTripsCount by listViewModel.tripCount.collectAsStateWithLifecycle()
                                    ConfirmationBottomSheet(
                                        title = stringResource(R.string.delete_filtered_trips_title),
                                        message = pluralStringResource(R.plurals.delete_filtered_trips_confirmation, filteredTripsCount, filteredTripsCount),
                                        icon = Icons.Default.Delete,
                                        onConfirm = {
                                            listViewModel.deleteFilteredTrips()
                                            showDeleteConfirmationDialog = false
                                        },
                                        onDismiss = { showDeleteConfirmationDialog = false }
                                    )
                                }

                                if (showAddManualTripDialog) {
                                    EditTripDialog(
                                        trip = null,
                                        onDismiss = { showAddManualTripDialog = false },
                                        onSave = { newTrip ->
                                            editViewModel.saveOrUpdateTrip(newTrip)
                                            showAddManualTripDialog = false
                                        },
                                        onDelete = { /* Not used in add mode */ },
                                        favouritesViewModel = favouritesViewModel,
                                        editViewModel = editViewModel
                                    )
                                }
                            }
                        }
                        Screen.Settings -> {
                                val showSettingsHelp by appViewModel.showSettingsHelp.collectAsStateWithLifecycle()
                                val showInlineHelpHint by appViewModel.showInlineHelpHint.collectAsStateWithLifecycle()
                                if (showInlineHelpHint) {
                                    PencilHelpHint(onClick = { appViewModel.toggleShowSettingsHelp() })
                                }
                                IconButton(onClick = { appViewModel.toggleShowSettingsHelp() }) {
                                    Icon(
                                        imageVector = if (showSettingsHelp) Icons.AutoMirrored.Filled.Help else Icons.AutoMirrored.Outlined.HelpOutline,
                                        contentDescription = stringResource(R.string.action_toggle_help),
                                        tint = LocalContentColor.current
                                    )
                                }
                                IconButton(onClick = { showAboutDialog = true }) {
                                    Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.action_about))
                                }
                            }
                            Screen.PlacesList -> {
                                IconButton(onClick = { triggerAddInFavourites++ }) {
                                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.favourites_add_item))
                                }
                            }
                            Screen.Review -> {
                                val reviewTrips by reviewViewModel.groupedReviewTrips.collectAsStateWithLifecycle()
                                val totalReviewTripsCount = remember(reviewTrips) { reviewTrips.sumOf { it.trips.size } }
                                if (totalReviewTripsCount > 0) {
                                    var showAcceptAllConfirmation by rememberSaveable { mutableStateOf(false) }

                                    IconButton(onClick = { showAcceptAllConfirmation = true }) {
                                        Icon(
                                            imageVector = Icons.Default.DoneAll,
                                            contentDescription = stringResource(R.string.action_accept_all_trips),
                                            tint = LocalContentColor.current
                                        )
                                    }

                                    if (showAcceptAllConfirmation) {
                                        ConfirmationBottomSheet(
                                            title = stringResource(R.string.accept_all_trips_title),
                                            message = pluralStringResource(R.plurals.accept_all_trips_confirmation, totalReviewTripsCount, totalReviewTripsCount),
                                            icon = Icons.Default.DoneAll,
                                            onConfirm = {
                                                reviewViewModel.approveAllReviewTrips()
                                                showAcceptAllConfirmation = false
                                            },
                                            onDismiss = { showAcceptAllConfirmation = false }
                                        )
                                    }
                                }
                            }
                            Screen.Onboarding, null -> Unit
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (currentScreen != Screen.Onboarding) {
                NavigationBar {
                    val items =
                        listOf(Screen.Review, Screen.TripList, Screen.PlacesList, Screen.Settings)
                    items.forEach { screen ->
                        NavigationBarItem(
                            icon = {
                                if ((screen is Screen.Review) && reviewCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError
                                            ) {
                                                Text(reviewCount.toString())
                                            }
                                        }
                                    ) {
                                        Icon(screen.icon, contentDescription = stringResource(screen.title))
                                    }
                                } else {
                                    Icon(screen.icon, contentDescription = stringResource(screen.title))
                                }
                            },
                            label = { Text(stringResource(screen.title)) },
                            selected = screen.isShownIn(currentDestination),
                            onClick = {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .padding(innerPadding)
                .clearFocusOnTap()
        ) {
            composable<Route.Onboarding> {
                OnboardingScreen(
                    onFinish = {
                        appViewModel.setHasCompletedOnboarding(true)
                        navController.navigate(Route.TripList) {
                            popUpTo(Route.Onboarding) { inclusive = true }
                        }
                    },
                    settingsViewModel = settingsViewModel,
                    favouritesViewModel = favouritesViewModel
                )
            }
            composable<Route.Review> {
                ReviewScreen(
                    viewModel = reviewViewModel,
                    onEditTrip = { trip -> selectedTripToEdit = trip }
                )
            }
            composable<Route.TripList> {
                TripScreen(
                    listViewModel = listViewModel,
                    appViewModel = appViewModel,
                    onTripClick = { trip -> selectedTripToEdit = trip },
                    onStartTrip = {
                        foregroundLocationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    navController = navController
                )
            }
            composable<Route.PlacesList> {
                PlacesListScreen(
                    onAddPlace = {
                        selectedPlaceToEdit = null
                        showAddEditPlaceDialog = true
                    },
                    addTrigger = triggerAddInFavourites,
                    onAddTriggerConsumed = { triggerAddInFavourites = 0 }
                )
            }
            composable<Route.Settings> {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    troubleshootingViewModel = troubleshootingViewModel,
                    showAboutDialog = showAboutDialog,
                    onDismissAboutDialog = { showAboutDialog = false },
                    showLogsDialog = showLogsDialog,
                    onShowLogsDialog = { showLogsDialog = true },
                    onDismissLogsDialog = { showLogsDialog = false }
                )
            }
        }
    }

            if (isWinterModeEnabled) {
                SnowOverlay(
                    isDarkTheme = isDarkTheme
                )
            }
        }
    }
}
