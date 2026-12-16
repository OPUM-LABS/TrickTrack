@file:Suppress("unused", "RedundantSuppression")

package ch.opum.tricktrack.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.preferencesDataStore
import ch.opum.tricktrack.domain.SettingLimits
import ch.opum.tricktrack.util.DecimalInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.util.Calendar
import java.util.Currency
import java.util.Locale

enum class DistanceUnit {
    KM, MILES, NAUTICAL_MILES
}

// At the top level of your file, declare the DataStore
val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_preferences",
    // Moves the server URLs out of the old SharedPreferences file once; the old file is deleted when empty.
    produceMigrations = { context ->
        listOf(
            SharedPreferencesMigration(context, AppPreferences.LEGACY_FILE, AppPreferences.LEGACY_KEYS),
            ExpenseRateUnitMigration,
        )
    }
)

/**
 * Up to 2.7.2 the settings showed the expense rate as "per mi" in miles but stored and used it per km. Since then it
 * is shown per mile and converted. Runs once: a rate typed in miles mode was meant per mile, so it is converted to
 * per km, which keeps what the user typed on screen and corrects the costs.
 */
private object ExpenseRateUnitMigration : DataMigration<Preferences> {
    private val RATE = floatPreferencesKey("expense_rate_per_km")
    private val UNIT = stringPreferencesKey("distance_unit")
    private val DONE = booleanPreferencesKey("expense_rate_unit_migrated")

    override suspend fun shouldMigrate(currentData: Preferences): Boolean = currentData[DONE] != true

    override suspend fun migrate(currentData: Preferences): Preferences {
        val prefs = currentData.toMutablePreferences()
        val unit = prefs[UNIT]?.let { name -> DistanceUnit.entries.firstOrNull { it.name == name } } ?: DistanceUnit.KM
        val rate = prefs[RATE]
        if (rate != null && unit != DistanceUnit.KM) {
            prefs[RATE] = DecimalInput.ratePerKm(rate.toDouble(), unit).toFloat()
        }
        prefs[DONE] = true
        return prefs.toPreferences()
    }

    override suspend fun cleanUp() = Unit
}

class UserPreferencesRepository(private val context: Context) {

    private object PreferencesKeys {
        val IS_AUTO_TRACKING_ENABLED = booleanPreferencesKey("is_auto_tracking_enabled")
        val KEY_BLUETOOTH_TRIGGER_ENABLED = booleanPreferencesKey("bluetooth_trigger_enabled")
        val KEY_SELECTED_BLUETOOTH_DEVICES = stringSetPreferencesKey("selected_bluetooth_devices")
        val DEFAULT_IS_BUSINESS = booleanPreferencesKey("default_is_business")
        val EXPENSE_TRACKING_ENABLED = booleanPreferencesKey("expense_tracking_enabled")
        val EXPENSE_RATE_PER_KM = floatPreferencesKey("expense_rate_per_km")
        val EXPENSE_CURRENCY = stringPreferencesKey("expense_currency")
        val EXPORT_COLUMNS = stringSetPreferencesKey("export_columns")
        val KEY_SMART_LOCATION_ENABLED = booleanPreferencesKey("smart_location_enabled")
        val KEY_SMART_LOCATION_RADIUS = intPreferencesKey("smart_location_radius")
        val KEY_SCHEDULE_TARGET = stringPreferencesKey("schedule_target")
        val IS_SCHEDULE_ENABLED = booleanPreferencesKey("is_schedule_enabled")
        val KEY_SNAPSHOT_AUTO_TRACKING = booleanPreferencesKey("snapshot_auto_tracking")
        val KEY_SNAPSHOT_BLUETOOTH = booleanPreferencesKey("snapshot_bluetooth")
        val STILLNESS_TIMER_S = intPreferencesKey("stillness_timer_s")
        val MIN_SPEED_KMH = intPreferencesKey("min_speed_kmh")
        val MIN_TRIP_DISTANCE_M = intPreferencesKey("min_trip_distance_m")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val BACKUP_FREQUENCY = stringPreferencesKey("backup_frequency")
        val BACKUP_DAY_OF_WEEK = intPreferencesKey("backup_day_of_week")
        val BACKUP_DAY_OF_MONTH = intPreferencesKey("backup_day_of_month")
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val BACKUP_TIME_HOUR = intPreferencesKey("backup_time_hour")
        val BACKUP_TIME_MINUTE = intPreferencesKey("backup_time_minute")
        val LAST_AUTO_BACKUP_TIMESTAMP = longPreferencesKey("last_auto_backup_timestamp")
        val EXPORT_INCLUDE_DRIVER = booleanPreferencesKey("export_include_driver")
        val EXPORT_INCLUDE_COMPANY = booleanPreferencesKey("export_include_company")
        val EXPORT_INCLUDE_VEHICLE = booleanPreferencesKey("export_include_vehicle")
        val DEFAULT_DRIVER_ID = intPreferencesKey("default_driver_id")
        val DEFAULT_COMPANY_ID = intPreferencesKey("default_company_id")
        val DEFAULT_VEHICLE_ID = intPreferencesKey("default_vehicle_id")
        val IS_ODOMETER_MODE_ENABLED = booleanPreferencesKey("is_odometer_mode_enabled")
        val IS_DISTANCE_MONITORING_ENABLED = booleanPreferencesKey("is_distance_monitoring_enabled")
        val DISTANCE_MONITORING_RADIUS = intPreferencesKey("distance_monitoring_radius")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val MAP_THEME = stringPreferencesKey("map_theme")
        val ACCENT_COLOR_HEX = longPreferencesKey("accent_color_hex")
        val IS_DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("is_dynamic_color_enabled")
        val SPECIAL_THEME = stringPreferencesKey("special_theme")
        val IS_WINTER_MODE_ENABLED = booleanPreferencesKey("is_winter_mode_enabled")
        val DISTANCE_UNIT = stringPreferencesKey("distance_unit")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val SHOW_SETTINGS_HELP = booleanPreferencesKey("show_settings_help")
        val HAS_INTERACTED_WITH_HELP = booleanPreferencesKey("has_interacted_with_help")
        val IS_CUSTOMIZE_INDIVIDUAL_DAYS = booleanPreferencesKey("is_customize_individual_days")
        val GLOBAL_START_HOUR = intPreferencesKey("global_start_hour")
        val GLOBAL_START_MINUTE = intPreferencesKey("global_start_minute")
        val GLOBAL_END_HOUR = intPreferencesKey("global_end_hour")
        val GLOBAL_END_MINUTE = intPreferencesKey("global_end_minute")
        val SCHEDULE_INSIDE_TARGET = stringPreferencesKey("schedule_inside_target")
        val SCHEDULE_OUTSIDE_TARGET = stringPreferencesKey("schedule_outside_target")


        fun trackingDayEnabled(day: DayOfWeek) = booleanPreferencesKey("tracking_day_enabled_${day.name}")
        fun trackingStartHour(day: DayOfWeek) = intPreferencesKey("tracking_start_hour_${day.name}")
        fun trackingStartMinute(day: DayOfWeek) = intPreferencesKey("tracking_start_minute_${day.name}")
        fun trackingEndHour(day: DayOfWeek) = intPreferencesKey("tracking_end_hour_${day.name}")
        fun trackingEndMinute(day: DayOfWeek) = intPreferencesKey("tracking_end_minute_${day.name}")
    }

    val isAutoTrackingEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.IS_AUTO_TRACKING_ENABLED] ?: false
        }

    suspend fun setAutoTrackingEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_AUTO_TRACKING_ENABLED] = enabled
        }
    }

    val bluetoothTriggerEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.KEY_BLUETOOTH_TRIGGER_ENABLED] ?: false
        }

    suspend fun setBluetoothTriggerEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_BLUETOOTH_TRIGGER_ENABLED] = enabled
        }
    }

    val selectedBluetoothDevices: Flow<Set<String>> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.KEY_SELECTED_BLUETOOTH_DEVICES] ?: emptySet()
        }

    suspend fun toggleBluetoothDevice(address: String) {
        context.dataStore.edit { preferences ->
            val currentDevices =
                preferences[PreferencesKeys.KEY_SELECTED_BLUETOOTH_DEVICES] ?: emptySet()
            val newDevices = if (currentDevices.contains(address)) {
                currentDevices - address
            } else {
                currentDevices + address
            }
            preferences[PreferencesKeys.KEY_SELECTED_BLUETOOTH_DEVICES] = newDevices
        }
    }

    val defaultIsBusiness: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.DEFAULT_IS_BUSINESS] ?: true
        }

    suspend fun updateDefaultTripType(isBusiness: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_IS_BUSINESS] = isBusiness
        }
    }

    val expenseTrackingEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPENSE_TRACKING_ENABLED] ?: false
        }

    suspend fun setExpenseTrackingEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPENSE_TRACKING_ENABLED] = enabled
        }
    }

    val expenseRatePerKm: Flow<Float> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPENSE_RATE_PER_KM] ?: 0.0f
        }

    suspend fun setExpenseRatePerKm(rate: Float) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPENSE_RATE_PER_KM] = rate
        }
    }

    val expenseCurrency: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPENSE_CURRENCY]
                ?: Currency.getInstance(Locale.getDefault()).symbol
        }

    suspend fun setExpenseCurrency(currency: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPENSE_CURRENCY] = currency
        }
    }

    val exportColumns: Flow<Set<String>> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPORT_COLUMNS] ?: setOf("DATE", "TIME", "START_LOCATION", "END_LOCATION", "DISTANCE", "TYPE", "EXPENSES")
        }

    suspend fun setExportColumns(columns: Set<String>) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPORT_COLUMNS] = columns
        }
    }

    val exportSettings: Flow<Set<String>> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPORT_COLUMNS] ?: setOf("DATE", "TIME", "START_LOCATION", "END_LOCATION", "DISTANCE", "TYPE", "EXPENSES")
        }

    val isSmartLocationEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.KEY_SMART_LOCATION_ENABLED] ?: true
        }

    suspend fun setSmartLocationEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SMART_LOCATION_ENABLED] = enabled
        }
    }

    val smartLocationRadius: Flow<Int> = context.dataStore.data
        .map { preferences ->
            (preferences[PreferencesKeys.KEY_SMART_LOCATION_RADIUS] ?: 150).coerceIn(SettingLimits.SMART_LOCATION_RADIUS_M)
        }

    suspend fun setSmartLocationRadius(radius: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SMART_LOCATION_RADIUS] = radius.coerceIn(SettingLimits.SMART_LOCATION_RADIUS_M)
        }
    }

    val isScheduleEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.IS_SCHEDULE_ENABLED] ?: false
        }

    suspend fun setScheduleEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_SCHEDULE_ENABLED] = enabled
        }
    }

    val accentColorHex: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.ACCENT_COLOR_HEX] ?: 0xFF6750A4L
        }

    suspend fun setAccentColorHex(colorLong: Long) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.ACCENT_COLOR_HEX] = colorLong
        }
    }

    val isDynamicColorEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.IS_DYNAMIC_COLOR_ENABLED] ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        }

    suspend fun setIsDynamicColorEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_DYNAMIC_COLOR_ENABLED] = enabled
        }
    }

    val specialTheme: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.SPECIAL_THEME] ?: "NONE"
        }

    suspend fun setSpecialTheme(theme: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SPECIAL_THEME] = theme
        }
    }

    val isWinterModeEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.IS_WINTER_MODE_ENABLED] ?: false
        }

    suspend fun setWinterModeEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_WINTER_MODE_ENABLED] = enabled
        }
    }

    val scheduleSettings: Flow<ScheduleSettings> = context.dataStore.data.map { preferences ->
        val targetString = preferences[PreferencesKeys.KEY_SCHEDULE_TARGET]
        val target = targetString?.let { ScheduleTarget.valueOf(it) } ?: ScheduleTarget.AUTOMATIC
        val isCustomize = preferences[PreferencesKeys.IS_CUSTOMIZE_INDIVIDUAL_DAYS] ?: false
        val globalStartH = preferences[PreferencesKeys.GLOBAL_START_HOUR] ?: 8
        val globalStartM = preferences[PreferencesKeys.GLOBAL_START_MINUTE] ?: 0
        val globalEndH = preferences[PreferencesKeys.GLOBAL_END_HOUR] ?: 17
        val globalEndM = preferences[PreferencesKeys.GLOBAL_END_MINUTE] ?: 0

        val dailySchedules = DayOfWeek.entries.associateWith { day ->
            DaySchedule(
                isEnabled = preferences[PreferencesKeys.trackingDayEnabled(day)] ?: true,
                startHour = preferences[PreferencesKeys.trackingStartHour(day)] ?: 8,
                startMinute = preferences[PreferencesKeys.trackingStartMinute(day)] ?: 0,
                endHour = preferences[PreferencesKeys.trackingEndHour(day)] ?: 17,
                endMinute = preferences[PreferencesKeys.trackingEndMinute(day)] ?: 0
            )
        }
        val insideTargetStr = preferences[PreferencesKeys.SCHEDULE_INSIDE_TARGET]
        val insideTarget = insideTargetStr?.let { try { ScheduleTypeTarget.valueOf(it) } catch (_: Exception) { null } } ?: ScheduleTypeTarget.BUSINESS
        val outsideTargetStr = preferences[PreferencesKeys.SCHEDULE_OUTSIDE_TARGET]
        val outsideTarget = outsideTargetStr?.let { try { ScheduleTypeTarget.valueOf(it) } catch (_: Exception) { null } } ?: ScheduleTypeTarget.NONE

        ScheduleSettings(
            target = target,
            isCustomizeIndividualDays = isCustomize,
            globalStartHour = globalStartH,
            globalStartMinute = globalStartM,
            globalEndHour = globalEndH,
            globalEndMinute = globalEndM,
            dailySchedules = dailySchedules,
            insideTarget = insideTarget,
            outsideTarget = outsideTarget
        )
    }

    suspend fun updateScheduleSettings(settings: ScheduleSettings) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SCHEDULE_TARGET] = settings.target.name
            preferences[PreferencesKeys.IS_CUSTOMIZE_INDIVIDUAL_DAYS] = settings.isCustomizeIndividualDays
            preferences[PreferencesKeys.GLOBAL_START_HOUR] = settings.globalStartHour
            preferences[PreferencesKeys.GLOBAL_START_MINUTE] = settings.globalStartMinute
            preferences[PreferencesKeys.GLOBAL_END_HOUR] = settings.globalEndHour
            preferences[PreferencesKeys.GLOBAL_END_MINUTE] = settings.globalEndMinute
            preferences[PreferencesKeys.SCHEDULE_INSIDE_TARGET] = settings.insideTarget.name
            preferences[PreferencesKeys.SCHEDULE_OUTSIDE_TARGET] = settings.outsideTarget.name

            settings.dailySchedules.forEach { (day, schedule) ->
                preferences[PreferencesKeys.trackingDayEnabled(day)] = schedule.isEnabled
                preferences[PreferencesKeys.trackingStartHour(day)] = schedule.startHour
                preferences[PreferencesKeys.trackingStartMinute(day)] = schedule.startMinute
                preferences[PreferencesKeys.trackingEndHour(day)] = schedule.endHour
                preferences[PreferencesKeys.trackingEndMinute(day)] = schedule.endMinute
            }
        }
    }

    val stillnessTimer: Flow<Int> = context.dataStore.data
        .map { preferences ->
            (preferences[PreferencesKeys.STILLNESS_TIMER_S] ?: 60).coerceIn(SettingLimits.STILLNESS_S)
        }

    suspend fun setStillnessTimer(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.STILLNESS_TIMER_S] = seconds.coerceIn(SettingLimits.STILLNESS_S)
        }
    }

    val minSpeed: Flow<Int> = context.dataStore.data
        .map { preferences ->
            (preferences[PreferencesKeys.MIN_SPEED_KMH] ?: 10).coerceIn(SettingLimits.MIN_SPEED_KMH)
        }

    suspend fun setMinSpeed(speed: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.MIN_SPEED_KMH] = speed.coerceIn(SettingLimits.MIN_SPEED_KMH)
        }
    }

    val minTripDistance: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.MIN_TRIP_DISTANCE_M] ?: 100
        }

    suspend fun setMinTripDistance(distanceMeters: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.MIN_TRIP_DISTANCE_M] = distanceMeters.coerceIn(SettingLimits.MIN_TRIP_DISTANCE_M)
        }
    }

    val isDistanceMonitoringEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.IS_DISTANCE_MONITORING_ENABLED] ?: true
        }

    suspend fun setDistanceMonitoringEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_DISTANCE_MONITORING_ENABLED] = enabled
        }
    }

    val distanceMonitoringRadius: Flow<Int> = context.dataStore.data
        .map { preferences ->
            (preferences[PreferencesKeys.DISTANCE_MONITORING_RADIUS] ?: 50).coerceIn(SettingLimits.WAKE_UP_RADIUS_M)
        }

    suspend fun setDistanceMonitoringRadius(radius: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DISTANCE_MONITORING_RADIUS] = radius.coerceIn(SettingLimits.WAKE_UP_RADIUS_M)
        }
    }

    val themeMode: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.THEME_MODE] ?: "SYSTEM"
        }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME_MODE] = mode
        }
    }

    val mapTheme: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.MAP_THEME] ?: "AUTO"
        }

    suspend fun setMapTheme(theme: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.MAP_THEME] = theme
        }
    }

    val distanceUnit: Flow<DistanceUnit> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.DISTANCE_UNIT]?.let { DistanceUnit.valueOf(it) } ?: DistanceUnit.KM
        }

    suspend fun setDistanceUnit(unit: DistanceUnit) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DISTANCE_UNIT] = unit.name
        }
    }

    val hasCompletedOnboarding: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.HAS_COMPLETED_ONBOARDING] ?: false
        }

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.HAS_COMPLETED_ONBOARDING] = completed
        }
    }

    val autoBackupEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.AUTO_BACKUP_ENABLED] ?: false
        }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_BACKUP_ENABLED] = enabled
        }
    }

    val backupFrequency: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.BACKUP_FREQUENCY] ?: "DAILY"
        }

    suspend fun setBackupFrequency(frequency: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.BACKUP_FREQUENCY] = frequency
        }
    }

    val backupDayOfWeek: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.BACKUP_DAY_OF_WEEK] ?: Calendar.MONDAY
        }

    suspend fun setBackupDayOfWeek(day: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.BACKUP_DAY_OF_WEEK] = day
        }
    }

    val backupDayOfMonth: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.BACKUP_DAY_OF_MONTH] ?: 1
        }

    suspend fun setBackupDayOfMonth(day: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.BACKUP_DAY_OF_MONTH] = day
        }
    }

    val backupFolderUri: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.BACKUP_FOLDER_URI]
        }

    suspend fun setBackupFolderUri(uri: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.BACKUP_FOLDER_URI] = uri
        }
    }

    val backupTimeHour: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.BACKUP_TIME_HOUR] ?: 2
        }

    val backupTimeMinute: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.BACKUP_TIME_MINUTE] ?: 0
        }

    suspend fun setBackupTime(hour: Int, minute: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.BACKUP_TIME_HOUR] = hour
            preferences[PreferencesKeys.BACKUP_TIME_MINUTE] = minute
        }
    }

    val lastAutoBackupTimestamp: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.LAST_AUTO_BACKUP_TIMESTAMP] ?: 0L
        }

    suspend fun setLastAutoBackupTimestamp(timestamp: Long) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.LAST_AUTO_BACKUP_TIMESTAMP] = timestamp
        }
    }

    val exportIncludeDriver: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPORT_INCLUDE_DRIVER] ?: true
        }

    val showSettingsHelp: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.SHOW_SETTINGS_HELP] ?: true
        }

    suspend fun setShowSettingsHelp(show: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_SETTINGS_HELP] = show
        }
    }

    val hasInteractedWithHelp: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.HAS_INTERACTED_WITH_HELP] ?: false
        }

    suspend fun setHasInteractedWithHelp(interacted: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.HAS_INTERACTED_WITH_HELP] = interacted
        }
    }

    suspend fun setExportIncludeDriver(include: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPORT_INCLUDE_DRIVER] = include
        }
    }

    val exportIncludeCompany: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPORT_INCLUDE_COMPANY] ?: true
        }

    suspend fun setExportIncludeCompany(include: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPORT_INCLUDE_COMPANY] = include
        }
    }

    val exportIncludeVehicle: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXPORT_INCLUDE_VEHICLE] ?: true
        }

    suspend fun setExportIncludeVehicle(include: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPORT_INCLUDE_VEHICLE] = include
        }
    }

    val defaultDriverId: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.DEFAULT_DRIVER_ID] ?: -1
        }

    suspend fun setDefaultDriverId(id: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_DRIVER_ID] = id
        }
    }

    val defaultCompanyId: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.DEFAULT_COMPANY_ID] ?: -1
        }

    suspend fun setDefaultCompanyId(id: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_COMPANY_ID] = id
        }
    }

    val defaultVehicleId: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.DEFAULT_VEHICLE_ID] ?: -1
        }

    suspend fun setDefaultVehicleId(id: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.DEFAULT_VEHICLE_ID] = id
        }
    }

    val isOdometerModeEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.IS_ODOMETER_MODE_ENABLED] ?: false
        }

    suspend fun setOdometerModeEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_ODOMETER_MODE_ENABLED] = enabled
        }
    }

    /** The settings for a backup ([BackupSetting]), without those tied to this phone ([SettingsBackup.KEPT_ON_DEVICE]). */
    suspend fun settingsForBackup(): List<BackupSetting> =
        SettingsBackup.toBackup(context.dataStore.data.first().asMap().mapKeys { it.key.name })

    /** Restores settings from a backup. Settings tied to this phone, and unknown types, are left as they are. */
    suspend fun restoreSettings(settings: List<BackupSetting>) {
        context.dataStore.edit { preferences ->
            val current = preferences.asMap().mapKeys { it.key.name }
            for (setting in SettingsBackup.restorable(settings, current)) {
                when (setting.type) {
                    SettingsBackup.BOOLEAN -> setting.value?.toBooleanStrictOrNull()?.let { preferences[booleanPreferencesKey(setting.key)] = it }
                    SettingsBackup.INT -> setting.value?.toIntOrNull()?.let { preferences[intPreferencesKey(setting.key)] = it }
                    SettingsBackup.LONG -> setting.value?.toLongOrNull()?.let { preferences[longPreferencesKey(setting.key)] = it }
                    SettingsBackup.FLOAT -> setting.value?.toFloatOrNull()?.let { preferences[floatPreferencesKey(setting.key)] = it }
                    SettingsBackup.STRING -> setting.value?.let { preferences[stringPreferencesKey(setting.key)] = it }
                    SettingsBackup.STRING_SET -> setting.values?.let { preferences[stringSetPreferencesKey(setting.key)] = it.toSet() }
                }
            }
        }
    }
}

/** Which settings go into a backup and come back from it. No Android classes, so unit tests can check it. */
object SettingsBackup {
    const val BOOLEAN = "boolean"
    const val INT = "int"
    const val LONG = "long"
    const val FLOAT = "float"
    const val STRING = "string"
    const val STRING_SET = "stringSet"

    /**
     * Kept as they are on this phone: the backup folder (its access belongs to this phone) and the automatic backup
     * itself, onboarding and internal markers. The expense rate marker stays: backed-up rates are already per km.
     */
    val KEPT_ON_DEVICE = setOf(
        "auto_backup_enabled", "backup_folder_uri", "last_auto_backup_timestamp", "backup_frequency",
        "backup_day_of_week", "backup_day_of_month", "backup_time_hour", "backup_time_minute",
        "has_completed_onboarding", "snapshot_auto_tracking", "snapshot_bluetooth", "expense_rate_unit_migrated",
    )

    fun typeOf(value: Any?): String? = when (value) {
        is Boolean -> BOOLEAN
        is Int -> INT
        is Long -> LONG
        is Float -> FLOAT
        is String -> STRING
        is Set<*> -> STRING_SET
        else -> null
    }

    fun toBackup(values: Map<String, Any?>): List<BackupSetting> = values
        .filterKeys { it !in KEPT_ON_DEVICE }
        .mapNotNull { (key, value) ->
            val type = typeOf(value) ?: return@mapNotNull null
            if (value is Set<*>) BackupSetting(key, type, values = value.map { it.toString() }.sorted())
            else BackupSetting(key, type, value = value.toString())
        }
        .sortedBy { it.key }

    /** The settings to write back: not tied to this phone, and of the same type as this phone's value, if any. */
    fun restorable(settings: List<BackupSetting>, current: Map<String, Any?>): List<BackupSetting> = settings.filter {
        it.key !in KEPT_ON_DEVICE && (it.key !in current || typeOf(current[it.key]) == it.type)
    }
}
