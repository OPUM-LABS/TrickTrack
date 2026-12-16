package ch.opum.tricktrack.ui.settings

import kotlinx.coroutines.flow.first
import ch.opum.tricktrack.data.repository.FavouritesRepository
import ch.opum.tricktrack.data.VehicleEntity
import android.app.Application
import android.content.Context
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ch.opum.tricktrack.LocationService
import ch.opum.tricktrack.MotionSensorInfo
import ch.opum.tricktrack.MovementInfo
import ch.opum.tricktrack.R
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.ScheduleSettings
import ch.opum.tricktrack.data.ScheduleTarget
import ch.opum.tricktrack.data.ScheduleTypeTarget
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.domain.PermissionChecker
import ch.opum.tricktrack.domain.TrackingController
import ch.opum.tricktrack.domain.TripRules
import ch.opum.tricktrack.ui.whileShown
import ch.opum.tricktrack.util.DistanceFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.util.Calendar
import java.util.Currency
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

/** The settings (also used by onboarding): tracking, appearance, units, expenses and the permission check. */
class SettingsViewModel(
    application: Application,
    private val prefs: UserPreferencesRepository,
    private val tracking: TrackingController,
    private val favouritesRepository: FavouritesRepository,
) : AndroidViewModel(application) {

    private val app get() = getApplication<Application>()

    // Recording & triggers
    val isAutoTrackingEnabled: StateFlow<Boolean> = prefs.isAutoTrackingEnabled.whileShown(viewModelScope, false)
    val isBluetoothTriggerEnabled: StateFlow<Boolean> = prefs.bluetoothTriggerEnabled.whileShown(viewModelScope, false)
    val selectedBluetoothDevices: StateFlow<Set<String>> = prefs.selectedBluetoothDevices.whileShown(viewModelScope, emptySet())
    val bluetoothSummary: StateFlow<String> = prefs.selectedBluetoothDevices.map { devices ->
        when (devices.size) {
            0 -> app.getString(R.string.settings_bluetooth_summary_aa_only)
            1 -> app.getString(R.string.settings_bluetooth_summary_one_plus_aa)
            else -> app.getString(R.string.settings_bluetooth_summary_many_plus_aa, devices.size)
        }
    }.whileShown(viewModelScope, "")
    val isSmartLocationEnabled: StateFlow<Boolean> = prefs.isSmartLocationEnabled.whileShown(viewModelScope, true)
    val smartLocationRadius: StateFlow<Int> = prefs.smartLocationRadius.whileShown(viewModelScope, 150)
    val stillnessTimer: StateFlow<Int> = prefs.stillnessTimer.whileShown(viewModelScope, 60)
    val minSpeed: StateFlow<Int> = prefs.minSpeed.whileShown(viewModelScope, 15)
    val minTripDistance: StateFlow<Int> = prefs.minTripDistance.whileShown(viewModelScope, 100)
    val isDistanceMonitoringEnabled: StateFlow<Boolean> = prefs.isDistanceMonitoringEnabled.whileShown(viewModelScope, false)
    val distanceMonitoringRadius: StateFlow<Int> = prefs.distanceMonitoringRadius.whileShown(viewModelScope, 50)
    val distanceMonitoringSummary: StateFlow<String> = combine(prefs.distanceMonitoringRadius, prefs.distanceUnit) { radius, unit ->
        val unitLabel = app.getString(if (unit == DistanceUnit.KM) R.string.unit_meters else R.string.unit_feet)
        app.getString(R.string.settings_wakes_up_every_meters, DistanceFormatter.convertMetersToDisplayRadius(radius, unit), unitLabel)
    }.whileShown(viewModelScope, "")
    val lastMovementInfo: StateFlow<MovementInfo?> = LocationService.lastMovementInfo
    val motionSensorInfo: StateFlow<MotionSensorInfo?> = LocationService.motionSensorInfo

    // Schedule
    val isScheduleEnabled: StateFlow<Boolean> = prefs.isScheduleEnabled.whileShown(viewModelScope, false)
    val scheduleSettings: StateFlow<ScheduleSettings> = prefs.scheduleSettings.whileShown(
        viewModelScope, ScheduleSettings(target = ScheduleTarget.AUTOMATIC, dailySchedules = emptyMap())
    )
    val scheduleSummary: StateFlow<String> = prefs.scheduleSettings.map { scheduleSummary(it) }.whileShown(viewModelScope, "")

    /** Re-evaluated every 30 seconds, so the shown target changes when a schedule window starts or ends. */
    private val scheduleTicker = flow {
        while (true) {
            emit(Unit)
            delay(30.seconds)
        }
    }
    val activeScheduleTypeTarget: StateFlow<ScheduleTypeTarget> =
        combine(prefs.isScheduleEnabled, prefs.scheduleSettings, scheduleTicker) { enabled, settings, _ ->
            TripRules.activeScheduleTarget(enabled, settings, Calendar.getInstance())
        }.whileShown(viewModelScope, ScheduleTypeTarget.NONE)

    // Units, expenses & defaults
    val defaultIsBusiness: StateFlow<Boolean> = prefs.defaultIsBusiness.whileShown(viewModelScope, true)
    val distanceUnit: StateFlow<DistanceUnit> = prefs.distanceUnit.whileShown(viewModelScope, DistanceUnit.KM)
    val isOdometerModeEnabled: StateFlow<Boolean> = prefs.isOdometerModeEnabled.whileShown(viewModelScope, false)
    val expenseTrackingEnabled: StateFlow<Boolean> = prefs.expenseTrackingEnabled.whileShown(viewModelScope, false)
    val expenseRatePerKm: StateFlow<Float> = prefs.expenseRatePerKm.whileShown(viewModelScope, 0.0f)
    val expenseCurrency: StateFlow<String> =
        prefs.expenseCurrency.whileShown(viewModelScope, Currency.getInstance(Locale.getDefault()).symbol)

    // Appearance
    val themeMode: StateFlow<String> = prefs.themeMode.whileShown(viewModelScope, "SYSTEM")
    val mapTheme: StateFlow<String> = prefs.mapTheme.whileShown(viewModelScope, "AUTO")
    val accentColorHex: StateFlow<Long> = prefs.accentColorHex.whileShown(viewModelScope, 0xFF6750A4L)
    val isDynamicColorEnabled: StateFlow<Boolean> =
        prefs.isDynamicColorEnabled.whileShown(viewModelScope, Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    val specialTheme: StateFlow<String> = prefs.specialTheme.whileShown(viewModelScope, "NONE")
    val isWinterModeEnabled: StateFlow<Boolean> = prefs.isWinterModeEnabled.whileShown(viewModelScope, false)

    val showSettingsHelp: StateFlow<Boolean> = prefs.showSettingsHelp.whileShown(viewModelScope, true)

    // Permissions
    private val _permissionsStatus = MutableStateFlow<List<PermissionStatus>>(emptyList())
    val permissionsStatus: StateFlow<List<PermissionStatus>> = _permissionsStatus.asStateFlow()
    val permissionHealth: StateFlow<PermissionHealthState> = _permissionsStatus.map { statuses ->
        if (statuses.any { !it.isGranted }) PermissionHealthState.Missing else PermissionHealthState.AllGranted
    }.whileShown(viewModelScope, PermissionHealthState.AllGranted)
    val isAllPermissionsGranted: StateFlow<Boolean> =
        permissionHealth.map { it is PermissionHealthState.AllGranted }.whileShown(viewModelScope, false)

    fun checkPermissions(context: Context) {
        _permissionsStatus.value = PermissionChecker.check(context)
    }

    /** Saves a setting the tracking service reads, then tells the service to read its settings again. */
    private fun saveTrackingSetting(save: suspend () -> Unit) {
        viewModelScope.launch {
            save()
            tracking.refreshMonitoring()
        }
    }

    private fun save(save: suspend () -> Unit) {
        viewModelScope.launch { save() }
    }

    fun onToggleAutoTracking(checked: Boolean) = saveTrackingSetting { prefs.setAutoTrackingEnabled(checked) }
    fun setBluetoothTriggerEnabled(enabled: Boolean) = saveTrackingSetting { prefs.setBluetoothTriggerEnabled(enabled) }
    fun toggleBluetoothDevice(address: String) = save { prefs.toggleBluetoothDevice(address) }
    fun setScheduleEnabled(enabled: Boolean) = saveTrackingSetting { prefs.setScheduleEnabled(enabled) }
    fun updateScheduleSettings(settings: ScheduleSettings) = saveTrackingSetting {
        prefs.updateScheduleSettings(settings)
        prefs.setScheduleEnabled(true)
    }
    fun setDistanceMonitoringEnabled(enabled: Boolean) = saveTrackingSetting { prefs.setDistanceMonitoringEnabled(enabled) }
    fun setDistanceMonitoringRadius(radius: Int) = saveTrackingSetting { prefs.setDistanceMonitoringRadius(radius) }
    fun setSmartLocationEnabled(enabled: Boolean) = save { prefs.setSmartLocationEnabled(enabled) }
    fun setSmartLocationRadius(radius: Int) = save { prefs.setSmartLocationRadius(radius) }
    fun setStillnessTimer(seconds: Int) = save { prefs.setStillnessTimer(seconds) }
    fun setMinSpeed(speed: Int) = save { prefs.setMinSpeed(speed) }
    fun setMinTripDistance(distanceMeters: Int) = save { prefs.setMinTripDistance(distanceMeters) }

    fun setDefaultTripType(isBusiness: Boolean) = save { prefs.updateDefaultTripType(isBusiness) }
    fun setDistanceUnit(unit: DistanceUnit) = save { prefs.setDistanceUnit(unit) }
    fun setOdometerModeEnabled(enabled: Boolean) = save { prefs.setOdometerModeEnabled(enabled) }

    /** The vehicles, read once, for the readings asked when odometer mode is turned on. */
    suspend fun loadVehicles(): List<VehicleEntity> = favouritesRepository.getAllVehicles().first()

    /** Turns odometer mode on after storing the vehicles' current readings ([readingsKm] by vehicle id, in km). */
    fun enableOdometerMode(readingsKm: Map<Int, Double>) = save {
        val vehicles = favouritesRepository.getAllVehicles().first()
        for (vehicle in vehicles) {
            val reading = readingsKm[vehicle.id] ?: continue
            if (reading > vehicle.currentOdometer) favouritesRepository.updateVehicle(vehicle.copy(currentOdometer = reading))
        }
        prefs.setOdometerModeEnabled(true)
    }
    fun setExpenseTracking(enabled: Boolean) = save { prefs.setExpenseTrackingEnabled(enabled) }
    fun setExpenseRate(rate: Float) = save { prefs.setExpenseRatePerKm(rate) }
    fun setExpenseCurrency(currency: String) = save { prefs.setExpenseCurrency(currency) }

    fun setThemeMode(mode: String) = save { prefs.setThemeMode(mode) }
    fun setMapTheme(theme: String) = save { prefs.setMapTheme(theme) }
    fun setAccentColorHex(colorLong: Long) = save { prefs.setAccentColorHex(colorLong) }
    fun setIsDynamicColorEnabled(enabled: Boolean) = save { prefs.setIsDynamicColorEnabled(enabled) }
    fun setSpecialTheme(theme: String) = save { prefs.setSpecialTheme(theme) }
    fun setWinterModeEnabled(enabled: Boolean) = save { prefs.setWinterModeEnabled(enabled) }

    private fun scheduleSummary(settings: ScheduleSettings): String {
        val enabledDays = settings.dailySchedules.filter { it.value.isEnabled }
        if (enabledDays.isEmpty()) return app.getString(R.string.settings_schedule_no_active_days)
        if (settings.isCustomizeIndividualDays) return app.resources.getQuantityString(R.plurals.settings_schedule_days_active, enabledDays.size, enabledDays.size)

        fun time(hour: Int, minute: Int) = "%02d:%02d".format(Locale.ROOT, hour, minute)
        val timeRange = "${time(settings.globalStartHour, settings.globalStartMinute)}–${time(settings.globalEndHour, settings.globalEndMinute)}"
        return when {
            enabledDays.size == 7 -> app.getString(R.string.settings_schedule_daily, timeRange)
            enabledDays.size == 5 && DayOfWeek.MONDAY in enabledDays && DayOfWeek.FRIDAY in enabledDays ->
                app.getString(R.string.settings_schedule_mon_fri, timeRange)
            else -> app.resources.getQuantityString(R.plurals.settings_schedule_days_count, enabledDays.size, enabledDays.size, timeRange)
        }
    }
}
