package ch.opum.tricktrack

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.location.Location
import android.os.Build
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.os.CountDownTimer
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import ch.opum.tricktrack.data.ActiveTripCheckpointData
import ch.opum.tricktrack.data.ActiveTripCheckpointManager
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.ScheduleTypeTarget
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.logging.AppLogger
import ch.opum.tricktrack.ui.TripTrigger
import ch.opum.tricktrack.util.DistanceFormatter
import ch.opum.tricktrack.util.PolylineUtils
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.plus
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
import java.time.LocalTime
import java.util.Locale
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds

data class MovementInfo(
    val timestamp: Long = System.currentTimeMillis(),
    val distanceMeters: Float,
    val speedKmh: Double,
    val speedThresholdKmh: Int,
    val counter: Int
)

data class MotionSensorInfo(
    val timestamp: Long = System.currentTimeMillis(),
    val sensorName: String,
    val isMotionDetected: Boolean,
    val isGpsActive: Boolean,
    val statusText: String,
)

class LocationService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    // App-lifetime scope (work such as saving a trip must finish even if the service is destroyed),
    // but dispatched on the main thread: GPS and sensor callbacks also run there, so every read and
    // write of this service's state (isMonitoring, counters, recordedWaypoints, timers, ...) happens
    // on one thread. Blocking I/O must use withContext(Dispatchers.IO) or a suspending API.
    private val applicationScope by lazy { (application as TripApplication).applicationScope + Dispatchers.Main }
    // Tied to this service instance; cancelled in onDestroy so preference collectors don't leak across restarts.
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val userPreferencesRepository by lazy { (application as TripApplication).userPreferencesRepository }
    private val geocoderHelper by lazy { (application as TripApplication).geocoderHelper }
    private val bluetoothRepository by lazy { (application as TripApplication).bluetoothRepository }
    private var tripStartDate: Date? = null
    private var isManualTrip: Boolean = false
    private var isBluetoothTriggeredTrip: Boolean = false
    private var isMonitoring: Boolean = false // Indicates if we are actively monitoring for movement (not tracking a trip)
    private var stillnessTimer: CountDownTimer? = null
    private var previousMonitoringLocation: Location? = null
    private var highSpeedCounter = 0
    private var potentialTripStartLocation: Location? = null
    private var isStartingTrip = false
    private lateinit var notificationManager: NotificationManager
    private var lastLocationTime: Long = 0
    private var lastReportedSpeed: Double = 0.0
    private var currentDistanceUnit: DistanceUnit = DistanceUnit.KM
    private var currentMinSpeed: Int = 10
    private var currentIsDistanceMonitoringEnabled: Boolean = true
    private var currentDistanceMonitoringRadius: Int = 50
    private val recordedWaypoints = mutableListOf<GeoPoint>()

    private lateinit var sensorManager: SensorManager
    private var significantMotionSensor: Sensor? = null
    private var accelerometerSensor: Sensor? = null
    private var triggerEventListener: TriggerEventListener? = null
    private var accelerometerListener: SensorEventListener? = null
    private var isGpsElevated: Boolean = false
    private var gpsElevationTimeoutJob: Job? = null
    private var inaccurateElevatedFixCount: Int = 0
    private var lowSpeedElevatedFixCount: Int = 0
    private var isCarModeConnected: Boolean? = null
    private var isForeground: Boolean = false
    private var lastCheckpointTime: Long = 0L
    private var lastCheckpointDistance: Float = 0f

    // Quiet-fix summary: while stationary, monitoring fixes are counted and summarised every
    // QUIET_LOG_INTERVAL_MS instead of logging two lines per fix (which filled the 2 MB log in a day or two).
    private var quietFixCount = 0
    // Stillness logging: only changes between moving and slow are logged, not every fix while driving.
    private var wasMovingAtLastStillnessCheck = true
    private var quietMaxSpeedKmh = 0.0
    private var quietMaxDistanceM = 0f
    private var quietSinceTime = 0L

    // Trip progress summary: instead of two lines per GPS fix while driving, one line is written
    // every TRIP_LOG_DISTANCE_M or TRIP_LOG_INTERVAL_MS, whichever comes first.
    private var tripLogFixes = 0
    private var tripLogSkipped = 0
    private var tripLogWorstAccuracy = 0f
    private var tripLogSinceTime = 0L
    private var tripLogSinceDistance = 0.0

    private val shutdownReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            AppLogger.log("LocationService", "Shutdown broadcast received: ${intent?.action}")
            if (_isTracking.value) {
                // Mark the trip as ended first so onDestroy doesn't save it a second time.
                _isTracking.value = false
                runBlocking {
                    saveTrip(stopReason = STOP_REASON_SHUTDOWN)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        // Only the system's ACTION_SHUTDOWN: it is a protected broadcast that other apps can't send.
        // The vendor QUICKBOOT_POWEROFF actions are not protected, so any app could end the trip early.
        val shutdownFilter = IntentFilter(Intent.ACTION_SHUTDOWN)
        ContextCompat.registerReceiver(
            this,
            shutdownReceiver,
            shutdownFilter,
            ContextCompat.RECEIVER_EXPORTED
        )
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        significantMotionSensor = sensorManager.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
        if (significantMotionSensor == null) {
            accelerometerSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannels()
        TripNotificationManager.createNotificationChannel(this)
        
        serviceScope.launch {
            userPreferencesRepository.distanceUnit.collect { unit ->
                currentDistanceUnit = unit
                if (_isTracking.value) {
                    updateNotification(_distance.value)
                }
            }
        }

        serviceScope.launch {
            userPreferencesRepository.minSpeed.collect { speed ->
                currentMinSpeed = speed
            }
        }

        serviceScope.launch {
            userPreferencesRepository.isDistanceMonitoringEnabled.collect { enabled ->
                currentIsDistanceMonitoringEnabled = enabled
            }
        }

        serviceScope.launch {
            userPreferencesRepository.distanceMonitoringRadius.collect { radius ->
                currentDistanceMonitoringRadius = radius
            }
        }

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let { location ->
                    if (isMonitoring) {
                        handleMonitoringLocation(location)
                    } else if (_isTracking.value) { // Only handle trip location if a trip is active
                        handleTripLocation(location)
                    }
                }
            }
        }
        AppLogger.log("LocationService", "onCreate")
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.hasExtra(EXTRA_CAR_MODE_EVENT) == true) {
            isCarModeConnected = intent.getBooleanExtra(EXTRA_CAR_MODE_EVENT, false)
            AppLogger.log("LocationService", "Updated car mode state from intent extra: $isCarModeConnected")
        }

        if (_isTracking.value && (_currentTripTrigger.value == TripTrigger.MANUAL) && (intent?.action == ACTION_BLUETOOTH_CONNECTED)) {
            AppLogger.log("LocationService", "Ignoring Bluetooth connection because a manual trip is in progress.")
            return START_STICKY
        }

        val trigger = intent?.let { IntentCompat.getSerializableExtra(it, "trigger", TripTrigger::class.java) }

        trigger?.let {
            _currentTripTrigger.value = it
        }

        when (intent?.action) {
            ACTION_START_MONITORING, // Initial start or schedule change
            ACTION_BLUETOOTH_CONNECTED,
            ACTION_BLUETOOTH_DISCONNECTED,
            -> {
                applicationScope.launch {
                    if (isMonitoring) {
                        stopMonitoringInternal()
                    }
                    evaluateTrackingState()
                }
            }
            ACTION_START_MANUAL, ACTION_START_AUTOMATIC -> { // Manual start from UI
                isManualTrip = intent.action == ACTION_START_MANUAL
                isBluetoothTriggeredTrip = false
                applicationScope.launch {
                    // Ensure any monitoring is stopped before starting a trip
                    if (isMonitoring) {
                        stopMonitoringInternal()
                    }
                    startTrip()
                }
            }
            ACTION_STOP -> { // Manual stop from UI or stillness timer
                applicationScope.launch {
                    stopTripAndPrepareForSummary()
                }
            }
            ACTION_STOP_MONITORING -> { // Explicit stop monitoring command
                applicationScope.launch {
                    stopMonitoring() // This stops the service entirely
                }
            }
            ACTION_STILL_DRIVING_YES -> {
                applicationScope.launch {
                    restartStillnessTimer()
                }
            }
            ACTION_STILL_DRIVING_NO -> {
                applicationScope.launch {
                    stopAutoTripAndSaveForReview()
                }
            }
        }
        return START_STICKY
    }

    private suspend fun evaluateTrackingState() {
        // If a manual trip is active, we don't interfere with it.
        if (_isTracking.value && (_currentTripTrigger.value == TripTrigger.MANUAL)) {
            AppLogger.log("LocationService", "Manual trip active, not evaluating automatic/bluetooth state.")
            return
        }

        val isBtTriggerEnabled = userPreferencesRepository.bluetoothTriggerEnabled.first()
        val isAutoTrackingEnabled = userPreferencesRepository.isAutoTrackingEnabled.first()
        val isScheduleEnabled = userPreferencesRepository.isScheduleEnabled.first()

        val selectedDevices = userPreferencesRepository.selectedBluetoothDevices.first()
        val uiModeManager = getSystemService(UI_MODE_SERVICE) as UiModeManager
        val isSystemCarMode = uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_CAR
        val isCarMode = isCarModeConnected ?: isSystemCarMode
        val isAnySelectedDeviceConnected = selectedDevices.any { bluetoothRepository.isDeviceConnected(it) } || isCarMode
        AppLogger.log("LocationService", "Car mode check: isCarModeConnected=$isCarModeConnected, isSystemCarMode=$isSystemCarMode -> isCarMode=$isCarMode")
        
        val activeScheduleTarget = getActiveScheduleTarget()
        val isTrackingAllowed = !isScheduleEnabled || activeScheduleTarget != ScheduleTypeTarget.NONE

        val shouldBluetoothBeActive = isBtTriggerEnabled && isTrackingAllowed
        val shouldAutoTrackBeActive = isAutoTrackingEnabled && isTrackingAllowed

        AppLogger.log("LocationService", "Evaluating tracking state:")
        AppLogger.log("LocationService", "  shouldBluetoothBeActive: $shouldBluetoothBeActive")
        AppLogger.log("LocationService", "  shouldAutoTrackBeActive: $shouldAutoTrackBeActive")
        AppLogger.log("LocationService", "  isAnySelectedDeviceConnected: $isAnySelectedDeviceConnected")
        AppLogger.log("LocationService", "  _isTracking.value (trip active): ${_isTracking.value}")
        AppLogger.log("LocationService", "  isMonitoring (monitoring active): $isMonitoring")

        if (shouldBluetoothBeActive && isAnySelectedDeviceConnected) {
            // Bluetooth conditions met, start a trip
            AppLogger.log("LocationService", "Bluetooth conditions met. Starting/Continuing trip.")
            if (!_isTracking.value) {
                stopMonitoringInternal() // Stop monitoring if active
                isBluetoothTriggeredTrip = true
                _currentTripTrigger.value = TripTrigger.BLUETOOTH
                startTrip()
            }
        } else if (_isTracking.value) {
            // A trip is active (and not manual), but Bluetooth conditions are no longer met.
            // Or, if it was an auto trip and auto tracking is now disabled.
            AppLogger.log("LocationService", "Trip active, but conditions no longer met. Stopping trip.")
            stopTripAndPrepareForSummary() // This will call evaluateTrackingState again, which will then decide the next state.
        } else if (shouldAutoTrackBeActive) {
            // Auto tracking conditions met, start monitoring
            AppLogger.log("LocationService", "Auto tracking enabled. Starting/Continuing monitoring.")
            if (!isMonitoring) { // Only start monitoring if not already monitoring
                startMonitoring()
            }
        } else {
            // No conditions met for either Bluetooth or Auto tracking. Stop everything.
            AppLogger.log("LocationService", "No tracking conditions met. Stopping all tracking.")
            stopMonitoring() // This stops the service entirely
        }
    }

    private suspend fun getActiveScheduleTarget(): ScheduleTypeTarget {
        val isScheduleEnabled = userPreferencesRepository.isScheduleEnabled.first()
        if (!isScheduleEnabled) {
            val isBusinessDefault = userPreferencesRepository.defaultIsBusiness.first()
            return if (isBusinessDefault) ScheduleTypeTarget.BUSINESS else ScheduleTypeTarget.PERSONAL
        }

        val scheduleSettings = userPreferencesRepository.scheduleSettings.first()
        val isWithinTime = isWithinSchedule()
        return if (isWithinTime) scheduleSettings.insideTarget else scheduleSettings.outsideTarget
    }

    private suspend fun isWithinSchedule(): Boolean {
        val now = Calendar.getInstance()
        val currentDayOfWeek = when (now[Calendar.DAY_OF_WEEK]) {
            Calendar.MONDAY -> java.time.DayOfWeek.MONDAY
            Calendar.TUESDAY -> java.time.DayOfWeek.TUESDAY
            Calendar.WEDNESDAY -> java.time.DayOfWeek.WEDNESDAY
            Calendar.THURSDAY -> java.time.DayOfWeek.THURSDAY
            Calendar.FRIDAY -> java.time.DayOfWeek.FRIDAY
            Calendar.SATURDAY -> java.time.DayOfWeek.SATURDAY
            Calendar.SUNDAY -> java.time.DayOfWeek.SUNDAY
            else -> return false // Should not happen
        }

        val scheduleSettings = userPreferencesRepository.scheduleSettings.first()
        val daySchedule = scheduleSettings.dailySchedules[currentDayOfWeek] ?: return false

        if (!daySchedule.isEnabled) {
            AppLogger.log("LocationService", "Tracking is disabled for $currentDayOfWeek.")
            return false
        }

        val currentTime = LocalTime.of(now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))
        val (startH, startM) = if (scheduleSettings.isCustomizeIndividualDays) {
            daySchedule.startHour to daySchedule.startMinute
        } else {
            scheduleSettings.globalStartHour to scheduleSettings.globalStartMinute
        }
        val (endH, endM) = if (scheduleSettings.isCustomizeIndividualDays) {
            daySchedule.endHour to daySchedule.endMinute
        } else {
            scheduleSettings.globalEndHour to scheduleSettings.globalEndMinute
        }

        val startTime = LocalTime.of(startH, startM)
        val endTime = LocalTime.of(endH, endM)

        val isWithinTime = if (startTime.isBefore(endTime) || startTime == endTime) {
            !currentTime.isBefore(startTime) && !currentTime.isAfter(endTime)
        } else {
            // Overnight schedule support (e.g. 22:00 to 06:00)
            !currentTime.isBefore(startTime) || !currentTime.isAfter(endTime)
        }
        if (!isWithinTime) {
            AppLogger.log("LocationService", "Current time $currentTime is outside of schedule ($startTime - $endTime).")
        }
        return isWithinTime
    }

    private fun armMotionSensor() {
        disarmMotionSensor()
        val sensorName = if (significantMotionSensor != null) "Hardware Significant Motion" else if (accelerometerSensor != null) "Accelerometer" else "Low-Power Location"
        _motionSensorInfo.value = MotionSensorInfo(
            timestamp = System.currentTimeMillis(),
            sensorName = sensorName,
            isMotionDetected = false,
            isGpsActive = false,
            statusText = "Stationary (GPS Sleeping - Battery Saving Mode)"
        )

        if (significantMotionSensor != null) {
            triggerEventListener = object : TriggerEventListener() {
                override fun onTrigger(event: TriggerEvent?) {
                    AppLogger.log("LocationService", "Significant motion detected by hardware sensor!")
                    applicationScope.launch(Dispatchers.Main) {
                        onMotionDetected()
                    }
                }
            }
            sensorManager.requestTriggerSensor(triggerEventListener, significantMotionSensor)
        } else if (accelerometerSensor != null) {
            accelerometerListener = object : SensorEventListener {
                private var lastAccelTime: Long = 0
                override fun onSensorChanged(event: SensorEvent?) {
                    if (event == null) return
                    val now = System.currentTimeMillis()
                    if (now - lastAccelTime < 1000) return
                    lastAccelTime = now
                    val x = event.values[0]
                    val y = event.values[1]
                    val z = event.values[2]
                    val gVector = sqrt((x * x + y * y + z * z).toDouble()) - SensorManager.GRAVITY_EARTH
                    if (abs(gVector) > 1.8) {
                        AppLogger.log("LocationService", "Motion detected by accelerometer!")
                        disarmMotionSensor()
                        applicationScope.launch(Dispatchers.Main) {
                            onMotionDetected()
                        }
                    }
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            sensorManager.registerListener(accelerometerListener, accelerometerSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    private fun disarmMotionSensor() {
        triggerEventListener?.let {
            if (significantMotionSensor != null) {
                sensorManager.cancelTriggerSensor(it, significantMotionSensor)
            }
        }
        triggerEventListener = null

        accelerometerListener?.let {
            sensorManager.unregisterListener(it)
        }
        accelerometerListener = null
    }

    private fun onMotionDetected(triggerSource: String? = null) {
        if (!isMonitoring || _isTracking.value || isGpsElevated) return
        AppLogger.log("LocationService", "Motion detected (${triggerSource ?: "Sensor"})! Elevating to High-Accuracy GPS for speed check.")
        isGpsElevated = true
        inaccurateElevatedFixCount = 0
        lowSpeedElevatedFixCount = 0
        highSpeedCounter = 0
        previousMonitoringLocation = null
        disarmMotionSensor()
        val sensorName = triggerSource ?: if (significantMotionSensor != null) "Hardware Significant Motion" else "Accelerometer"
        _motionSensorInfo.value = MotionSensorInfo(
            timestamp = System.currentTimeMillis(),
            sensorName = sensorName,
            isMotionDetected = true,
            isGpsActive = true,
            statusText = "Motion Detected! High-Accuracy GPS Active"
        )
        upgradeToHighAccuracyGps()
        startGpsElevationTimeout()
    }

    private fun startGpsElevationTimeout() {
        gpsElevationTimeoutJob?.cancel()
        gpsElevationTimeoutJob = applicationScope.launch(Dispatchers.Main) {
            delay(GPS_ELEVATION_TIMEOUT_MS.milliseconds)
            if (isMonitoring && !_isTracking.value && isGpsElevated) {
                AppLogger.log("LocationService", "High-Accuracy GPS check timed out after ${GPS_ELEVATION_TIMEOUT_MS / 1000}s without starting a trip. Returning to Low-Power Motion Detection.")
                downgradeToLowPowerMonitoring()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun upgradeToHighAccuracyGps() {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
            .setWaitForAccurateLocation(false)
            .setMinUpdateIntervalMillis(3000)
            .build()

        fusedLocationClient.removeLocationUpdates(locationCallback)
        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback,
            Looper.getMainLooper(),
        )
    }

    @SuppressLint("MissingPermission")
    private fun downgradeToLowPowerMonitoring() {
        if (!isMonitoring || _isTracking.value) return
        AppLogger.log("LocationService", "Speed below threshold or timed out. Returning to Low-Power Motion Detection.")
        gpsElevationTimeoutJob?.cancel()
        gpsElevationTimeoutJob = null
        isGpsElevated = false
        inaccurateElevatedFixCount = 0
        lowSpeedElevatedFixCount = 0
        highSpeedCounter = 0
        potentialTripStartLocation = null
        previousMonitoringLocation = null
        armMotionSensor()

        val radius = currentDistanceMonitoringRadius
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 15000)
            .setMinUpdateDistanceMeters(radius.toFloat())
            .build()

        fusedLocationClient.removeLocationUpdates(locationCallback)
        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback,
            Looper.getMainLooper(),
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun startMonitoring() {
        if (isMonitoring) {
            AppLogger.log("LocationService", "Monitoring already active.")
            return
        }
        isMonitoring = true
        _isTracking.value = false // Ensure trip tracking is off
        previousMonitoringLocation = null
        highSpeedCounter = 0
        inaccurateElevatedFixCount = 0
        lowSpeedElevatedFixCount = 0
        isGpsElevated = false
        gpsElevationTimeoutJob?.cancel()
        gpsElevationTimeoutJob = null
        AppLogger.log("LocationService", "Starting monitoring and resetting state.")
        val notification = NotificationCompat.Builder(this, "monitoring_channel")
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.waiting_for_movement))
            .setSmallIcon(R.drawable.tricktrack_outline)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(1, notification)
        }
        isForeground = true

        val isDistanceMonitoringEnabled = userPreferencesRepository.isDistanceMonitoringEnabled.first()
        val radius = userPreferencesRepository.distanceMonitoringRadius.first()
        currentIsDistanceMonitoringEnabled = isDistanceMonitoringEnabled
        currentDistanceMonitoringRadius = radius

        if (isDistanceMonitoringEnabled) {
            armMotionSensor()
            val locationRequest = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 15000)
                .setMinUpdateDistanceMeters(radius.toFloat())
                .build()

            fusedLocationClient.removeLocationUpdates(locationCallback)
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper(),
            )
        } else {
            disarmMotionSensor()
            _motionSensorInfo.value = MotionSensorInfo(
                timestamp = System.currentTimeMillis(),
                sensorName = "Continuous GPS",
                isMotionDetected = true,
                isGpsActive = true,
                statusText = "Continuous High-Accuracy GPS"
            )
            upgradeToHighAccuracyGps()
        }
    }

    private fun stopMonitoring() {
        stopMonitoringInternal() // Stop location updates
        if (!isForeground) {
            val notification = NotificationCompat.Builder(this, "monitoring_channel")
                .setContentTitle(getString(R.string.app_name))
                .setSmallIcon(R.drawable.tricktrack_outline)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setSilent(true)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(1, notification)
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        isForeground = false
        stopSelf() // Stop the service entirely
        AppLogger.log("LocationService", "Stopping monitoring and service.")
    }

    private fun stopMonitoringInternal() {
        if (!isMonitoring) {
            AppLogger.log("LocationService", "Monitoring not active, no need to stop internally.")
            return
        }
        gpsElevationTimeoutJob?.cancel()
        gpsElevationTimeoutJob = null
        inaccurateElevatedFixCount = 0
        lowSpeedElevatedFixCount = 0
        disarmMotionSensor()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        isMonitoring = false
        isGpsElevated = false
        AppLogger.log("LocationService", "Stopped internal monitoring updates.")
    }

    @SuppressLint("MissingPermission")
    private fun startTrip() {
        if (_isTracking.value) {
            AppLogger.log("LocationService", "Trip already active.")
            return
        }
        gpsElevationTimeoutJob?.cancel()
        gpsElevationTimeoutJob = null
        inaccurateElevatedFixCount = 0
        lowSpeedElevatedFixCount = 0
        isMonitoring = false // Ensure monitoring is off
        wasMovingAtLastStillnessCheck = true
        resetTripLogSummary(System.currentTimeMillis(), 0.0)
        _isTracking.value = true
        _startLocation.value = null
        _lastLocation.value = null
        _distance.value = 0.0
        recordedWaypoints.clear()
        tripStartDate = Date()
        lastCheckpointTime = System.currentTimeMillis()
        lastCheckpointDistance = 0f
        ActiveTripCheckpointManager.clearCheckpoint(applicationContext)
        AppLogger.log("LocationService", "Starting location service for trip tracking.")

        val notification = buildNotification(0.0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(1, notification)
        }
        isForeground = true


        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
            .setWaitForAccurateLocation(false)
            .setMinUpdateIntervalMillis(3000)
            .build()

        fusedLocationClient.removeLocationUpdates(locationCallback)
        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            locationCallback,
            Looper.getMainLooper(),
        )
    }

    private fun handleMonitoringLocation(location: Location) {
        if (isStartingTrip) {
            AppLogger.log("LocationService", "Already starting a trip, ignoring new location update for monitoring.")
            return
        }

        val isDistanceMonitoringEnabled = currentIsDistanceMonitoringEnabled
        val radius = currentDistanceMonitoringRadius.coerceAtLeast(10)

        // 1. Low-Power Monitoring Mode: Only elevate to High-Accuracy GPS if displaced beyond user's configured Wake-Up Radius
        if (isDistanceMonitoringEnabled && !isGpsElevated) {
            val prevLoc = previousMonitoringLocation
            if (prevLoc == null) {
                previousMonitoringLocation = location
                _lastMovementInfo.value = MovementInfo(
                    timestamp = System.currentTimeMillis(),
                    distanceMeters = 0f,
                    speedKmh = 0.0,
                    speedThresholdKmh = currentMinSpeed,
                    counter = 0
                )
                return
            }

            val dist = prevLoc.distanceTo(location)
            if (dist >= radius) {
                AppLogger.log("LocationService", "Low-power displacement detected: ${dist}m >= Wake-Up Radius (${radius}m). Elevating GPS.")
                onMotionDetected(triggerSource = "Wake-Up Radius (${radius}m)")
            } else {
                noteQuietFix(speedKmh = null, distanceM = dist)
            }
            return
        }

        // 2. High-Accuracy GPS Mode: Ignore inaccurate fixes (> 35m) and downgrade if stuck indoors
        if (location.hasAccuracy() && location.accuracy > 35f) {
            if (isDistanceMonitoringEnabled && isGpsElevated) {
                inaccurateElevatedFixCount++
                AppLogger.log(
                    "LocationService",
                    "Ignoring inaccurate GPS fix during speed check. Accuracy: ${location.accuracy}m (Count: $inaccurateElevatedFixCount/$MAX_INACCURATE_ELEVATED_FIXES)"
                )
                if (inaccurateElevatedFixCount >= MAX_INACCURATE_ELEVATED_FIXES) {
                    AppLogger.log("LocationService", "Received $inaccurateElevatedFixCount consecutive inaccurate fixes (>35m) while elevated. Returning to Low-Power Motion Detection.")
                    downgradeToLowPowerMonitoring()
                }
            } else {
                AppLogger.log("LocationService", "Ignoring inaccurate GPS fix during speed check. Accuracy: ${location.accuracy}m")
            }
            return
        }

        inaccurateElevatedFixCount = 0

        val prevLocation = previousMonitoringLocation
        if (prevLocation == null || (prevLocation.hasAccuracy() && prevLocation.accuracy > 35f)) {
            previousMonitoringLocation = location
            _lastMovementInfo.value = MovementInfo(
                timestamp = System.currentTimeMillis(),
                distanceMeters = 0f,
                speedKmh = 0.0,
                speedThresholdKmh = currentMinSpeed,
                counter = 0
            )
            return
        }

        val timeDifference = (location.time - prevLocation.time) / 1000.0 // in seconds
        if (timeDifference <= 1.0) {
            return
        }

        // If previousMonitoringLocation is stale (> 30s old from before wakeup), refresh baseline so speed is measured over the next 3-5s fix
        if (timeDifference > 30.0) {
            AppLogger.log("LocationService", "Previous monitoring location is stale (${timeDifference}s old). Refreshing baseline for speed check.")
            previousMonitoringLocation = location
            return
        }

        val distance = prevLocation.distanceTo(location)
        val speed = distance / timeDifference // m/s
        val speedKmh = speed * 3.6

        // Sanity check: Ignore impossible teleportation speeds (> 250 km/h)
        if (speedKmh > 250.0) {
            AppLogger.log("LocationService", "Ignoring impossible teleportation speed: $speedKmh km/h")
            previousMonitoringLocation = location
            return
        }

        val minSpeedValue = currentMinSpeed
        // Log every fix while above the threshold or during the short elevated-GPS speed check;
        // routine stationary fixes are only summarised (see noteQuietFix).
        val isElevatedCheck = isDistanceMonitoringEnabled && isGpsElevated
        if (speedKmh >= minSpeedValue || isElevatedCheck) {
            AppLogger.log("LocationService", "Monitoring: TimeDiff: ${timeDifference}s, Distance: ${distance}m, Speed: $speedKmh km/h (Threshold: $minSpeedValue km/h)")
        }
        val currentCounter: Int
        if (speedKmh >= minSpeedValue) {
            lowSpeedElevatedFixCount = 0
            if (highSpeedCounter == 0) {
                // This is the first detection of high speed. Cache this location.
                potentialTripStartLocation = prevLocation
                AppLogger.log("LocationService", "Potential trip start detected and cached.")
            }
            highSpeedCounter++
            currentCounter = highSpeedCounter
            AppLogger.log("LocationService", "High speed detected. Counter: $highSpeedCounter")
            if (highSpeedCounter >= 2) {
                isStartingTrip = true
                gpsElevationTimeoutJob?.cancel()
                gpsElevationTimeoutJob = null
                disarmMotionSensor()
                startAutoTrip()
            } else if (isDistanceMonitoringEnabled && isGpsElevated) {
                startGpsElevationTimeout()
            }
        } else {
            val wasCounting = highSpeedCounter > 0
            highSpeedCounter = 0
            currentCounter = 0
            potentialTripStartLocation = null // Clear the cache if speed drops
            if (isDistanceMonitoringEnabled && isGpsElevated) {
                lowSpeedElevatedFixCount++
                AppLogger.log("LocationService", "Speed below threshold ($minSpeedValue km/h). Low-speed count: $lowSpeedElevatedFixCount/$MAX_LOW_SPEED_ELEVATED_FIXES")
                if (lowSpeedElevatedFixCount >= MAX_LOW_SPEED_ELEVATED_FIXES) {
                    _lastMovementInfo.value = MovementInfo(
                        timestamp = System.currentTimeMillis(),
                        distanceMeters = distance,
                        speedKmh = speedKmh,
                        speedThresholdKmh = minSpeedValue,
                        counter = 0
                    )
                    downgradeToLowPowerMonitoring()
                    return
                }
            } else if (wasCounting) {
                AppLogger.log("LocationService", "Speed below threshold ($minSpeedValue km/h). Resetting counter.")
            } else {
                noteQuietFix(speedKmh = speedKmh, distanceM = distance)
            }
        }

        _lastMovementInfo.value = MovementInfo(
            timestamp = System.currentTimeMillis(),
            distanceMeters = distance,
            speedKmh = speedKmh,
            speedThresholdKmh = minSpeedValue,
            counter = currentCounter
        )
        previousMonitoringLocation = location
    }

    /** Counts a routine stationary monitoring fix and writes one summary line per interval. */
    private fun noteQuietFix(speedKmh: Double?, distanceM: Float) {
        val now = System.currentTimeMillis()
        if (quietFixCount == 0) quietSinceTime = now
        quietFixCount++
        if (speedKmh != null && speedKmh > quietMaxSpeedKmh) quietMaxSpeedKmh = speedKmh
        if (distanceM > quietMaxDistanceM) quietMaxDistanceM = distanceM

        if (now - quietSinceTime >= QUIET_LOG_INTERVAL_MS) {
            val minutes = (now - quietSinceTime) / 60_000
            val speedPart = if (quietMaxSpeedKmh > 0.0) ", max speed %.1f km/h".format(Locale.US, quietMaxSpeedKmh) else ""
            AppLogger.log(
                "LocationService",
                "Stationary: $quietFixCount monitoring fixes in the last $minutes min, all below threshold" +
                    "$speedPart, max displacement %.0f m".format(Locale.US, quietMaxDistanceM)
            )
            quietFixCount = 0
            quietMaxSpeedKmh = 0.0
            quietMaxDistanceM = 0f
        }
    }

    private fun resetTripLogSummary(now: Long, distance: Double) {
        tripLogFixes = 0
        tripLogSkipped = 0
        tripLogWorstAccuracy = 0f
        tripLogSinceTime = now
        tripLogSinceDistance = distance
    }

    /** Counts a trip fix and writes one progress line per TRIP_LOG_DISTANCE_M or TRIP_LOG_INTERVAL_MS. */
    private fun noteTripFix(location: Location, skipped: Boolean, now: Long) {
        tripLogFixes++
        if (skipped) tripLogSkipped++
        if (location.hasAccuracy() && location.accuracy > tripLogWorstAccuracy) tripLogWorstAccuracy = location.accuracy

        val total = _distance.value
        if (total - tripLogSinceDistance >= TRIP_LOG_DISTANCE_M || now - tripLogSinceTime >= TRIP_LOG_INTERVAL_MS) {
            val seconds = (now - tripLogSinceTime) / 1000
            val skippedPart = if (tripLogSkipped > 0) ", $tripLogSkipped skipped as inaccurate" else ""
            AppLogger.log(
                "LocationService",
                "Trip progress: %.2f km total (+%.0f m in %ds), %d fixes%s, worst accuracy %.0f m".format(
                    Locale.US, total / 1000.0, total - tripLogSinceDistance, seconds,
                    tripLogFixes, skippedPart, tripLogWorstAccuracy
                )
            )
            resetTripLogSummary(now, total)
        }
    }

    private fun handleTripLocation(location: Location) {
        val previousLocation = _lastLocation.value
        val now = System.currentTimeMillis()
        val prevLocationTime = lastLocationTime
        lastLocationTime = now

        val knownStart = _startLocation.value
        if (knownStart == null) {
            // Allow initial cold GPS lock up to 65m to establish start location without dropping cold satellite fixes
            if (!location.hasAccuracy() || location.accuracy <= 65.0f) {
                _startLocation.value = location
                _lastLocation.value = location
                recordedWaypoints.add(GeoPoint(location.latitude, location.longitude))
                AppLogger.log("LocationService", "Initial trip start location locked with accuracy: ${location.accuracy}m")
            } else {
                AppLogger.log("LocationService", "Waiting for better accuracy for start location. Current: ${location.accuracy}m (Threshold: 65m)")
                return
            }
        } else if (previousLocation == null) {
            // Robust fallback if start location was set (e.g. from cached start) but previousLocation wasn't
            val startLoc = knownStart
            if (location.accuracy < 35.0f) {
                val distance = startLoc.distanceTo(location)
                if (distance > 2) {
                    _distance.value += distance
                    recordedWaypoints.add(GeoPoint(location.latitude, location.longitude))
                    AppLogger.log(
                        "LocationService",
                        "Distance from initial start point: ${distance}m. Total distance: ${_distance.value}m."
                    )
                }
                _lastLocation.value = location
            } else {
                _lastLocation.value = startLoc
                AppLogger.log("LocationService", "Skipping distance accumulation for inaccurate fix: ${location.accuracy}m")
            }
        } else {
            if (location.accuracy < 35.0f) {
                val distance = previousLocation.distanceTo(location)
                if (distance > 2) { // Filter out GPS jitter
                    _distance.value += distance
                    recordedWaypoints.add(GeoPoint(location.latitude, location.longitude))
                }
                _lastLocation.value = location
                noteTripFix(location, skipped = false, now = now)
            } else {
                noteTripFix(location, skipped = true, now = now)
            }
        }
        updateNotification(_distance.value)

        val currentDistanceMeters = _distance.value.toFloat()
        if (currentDistanceMeters >= 50f && (now - lastCheckpointTime >= 15_000L || (currentDistanceMeters - lastCheckpointDistance) >= 100f)) {
            lastCheckpointTime = now
            lastCheckpointDistance = currentDistanceMeters
            val startLoc = _startLocation.value
            val lastLoc = _lastLocation.value
            val waypointsSnapshot = synchronized(recordedWaypoints) { recordedWaypoints.toList() }
            val polyline = if (waypointsSnapshot.size >= 2) PolylineUtils.encode(waypointsSnapshot) else null
            val startTime = tripStartDate?.time ?: now
            val triggerName = _currentTripTrigger.value.name

            applicationScope.launch(Dispatchers.IO) {
                try {
                    val defaultVehicleId = userPreferencesRepository.defaultVehicleId.first().takeIf { it != -1 }
                    val activeScheduleTarget = getActiveScheduleTarget()
                    val tripType = when (activeScheduleTarget) {
                        ScheduleTypeTarget.BUSINESS -> "Business"
                        ScheduleTypeTarget.PERSONAL -> "Personal"
                        ScheduleTypeTarget.NONE -> {
                            val isBusinessDefault = userPreferencesRepository.defaultIsBusiness.first()
                            if (isBusinessDefault) "Business" else "Personal"
                        }
                    }
                    val checkpoint = ActiveTripCheckpointData(
                        startTime = startTime,
                        startLat = startLoc?.latitude,
                        startLon = startLoc?.longitude,
                        startLoc = "",
                        lastLat = lastLoc?.latitude,
                        lastLon = lastLoc?.longitude,
                        lastLoc = "",
                        distanceMeters = currentDistanceMeters,
                        routePolyline = polyline,
                        trigger = triggerName,
                        vehicleId = defaultVehicleId,
                        type = tripType,
                        lastUpdated = now
                    )
                    ActiveTripCheckpointManager.saveCheckpoint(applicationContext, checkpoint)
                } catch (e: Exception) {
                    AppLogger.log("LocationService", "Failed to save active trip checkpoint: ${e.message}")
                }
            }
        }

        // Priority: If Bluetooth is tracking, we don't need stillness detection (logic of automatic tracking)
        if (_currentTripTrigger.value == TripTrigger.BLUETOOTH) {
            return
        }

        if (_currentTripTrigger.value != TripTrigger.AUTOMATIC) {
            if (_currentTripTrigger.value == TripTrigger.MANUAL) {
                AppLogger.log("LocationService", "Ignoring stillness because trip is Manual.")
            }
            return
        }

        applicationScope.launch {
            val stillnessTimerValue = userPreferencesRepository.stillnessTimer.first() * 1000L
            val minSpeedValue = userPreferencesRepository.minSpeed.first()

            withContext(Dispatchers.Main) {
                // Stillness detection logic
                if (stillnessTimer == null) {
                    // We are not currently in a stillness countdown. Start one.
                    stillnessTimer = object : CountDownTimer(stillnessTimerValue, 1000) {
                        override fun onTick(millisUntilFinished: Long) {}
                        override fun onFinish() {
                            applicationScope.launch {
                                val minSpeedValueFlow = userPreferencesRepository.minSpeed.first()
                                val timeSinceLastLoc = System.currentTimeMillis() - lastLocationTime
                                
                                if (timeSinceLastLoc >= stillnessTimerValue && lastReportedSpeed > minSpeedValueFlow) {
                                    AppLogger.log("LocationService", "Stillness timer finished but signal might be lost. Asking user.")
                                    showStillDrivingNotification()
                                } else {
                                    AppLogger.log("LocationService", "Stillness timer finished, stopping auto trip.")
                                    stopAutoTripAndSaveForReview()
                                }
                            }
                        }
                    }.start()
                }

                // Now, decide if the new location update should reset the timer.
                // A reset means we are confident the user is still driving.
                val effectivePrevLocation = previousLocation ?: _startLocation.value
                if (effectivePrevLocation != null) {
                    val timeDeltaSeconds = if (location.time > effectivePrevLocation.time) {
                        (location.time - effectivePrevLocation.time) / 1000.0
                    } else if (prevLocationTime in 1..<now) {
                        (now - prevLocationTime) / 1000.0
                    } else {
                        5.0
                    }

                    val distanceMeters = location.distanceTo(effectivePrevLocation)

                    // Velocity is calculated strictly from GPS coordinate displacement over time.
                    // If displacement is within GPS jitter (<= 2m), the vehicle is stationary.
                    val speedKmh = if (distanceMeters > 2.0 && timeDeltaSeconds > 0) {
                        (distanceMeters / timeDeltaSeconds) * 3.6
                    } else {
                        0.0
                    }

                    lastReportedSpeed = speedKmh
                    val isMoving = speedKmh > minSpeedValue

                    // Logging only: while driving the timer is restarted on every fix, so log the
                    // transitions and the slow fixes (which decide when the trip ends), not every fix.
                    if (!isMoving && wasMovingAtLastStillnessCheck) {
                        AppLogger.log(
                            "LocationService",
                            "Slowed below $minSpeedValue km/h. Stillness countdown running (${stillnessTimerValue / 1000}s)."
                        )
                    }
                    if (!isMoving) {
                        AppLogger.log(
                            "LocationService",
                            "Stillness check. Calculated Speed: %.2f km/h. TimeDelta: %.2fs. DistDelta: %.2fm.".format(
                                Locale.US, speedKmh, timeDeltaSeconds, distanceMeters
                            )
                        )
                    } else if (!wasMovingAtLastStillnessCheck) {
                        AppLogger.log(
                            "LocationService",
                            "Moving again (%.1f km/h > $minSpeedValue km/h). Stillness timer reset.".format(Locale.US, speedKmh)
                        )
                    }
                    wasMovingAtLastStillnessCheck = isMoving

                    // If speed is high, we are definitely driving. Reset the timer.
                    if (isMoving) {
                        stillnessTimer?.cancel()
                        stillnessTimer = null // A new timer will start on the next location update.
                    }
                }
            }
        }
    }

    private fun buildNotification(distance: Double): android.app.Notification {
        val stopIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_STOP
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val stopPendingIntent = PendingIntent.getActivity(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formattedDistance = DistanceFormatter.format(distance / 1000.0, currentDistanceUnit)
        val notificationText = getString(R.string.tracking_is_running, formattedDistance)

        return NotificationCompat.Builder(this, "tracking_channel")
            .setContentTitle(getString(R.string.app_name))
            .setContentText(notificationText)
            .setSmallIcon(R.drawable.tricktrack_logo)
            .setOngoing(true)
            .setSilent(true)
            .addAction(R.drawable.ic_stop, getString(R.string.stop), stopPendingIntent)
            .setOnlyAlertOnce(true)
            .setColorized(true)
            .setColor(ContextCompat.getColor(this, R.color.my_error_red))
            .setWhen(tripStartDate?.time ?: System.currentTimeMillis())
            .setUsesChronometer(true)
            .setShowWhen(true)
            .build()
    }

    private fun updateNotification(distance: Double) {
        val notification = buildNotification(distance)
        notificationManager.notify(1, notification)
    }

    private fun startAutoTrip() {
        applicationScope.launch {
            try {
                // The check for Bluetooth priority is now handled in evaluateTrackingState()
                // This function just starts the auto trip if called.
                AppLogger.log("LocationService", "Starting automatic trip")
                highSpeedCounter = 0
                isManualTrip = false // Auto trips are not manual
                isBluetoothTriggeredTrip = false
                _currentTripTrigger.value = TripTrigger.AUTOMATIC
                withContext(Dispatchers.Main) {
                    startTrip() // This will reset _startLocation and _lastLocation to null
                    potentialTripStartLocation?.let { startLoc ->
                        _startLocation.value = startLoc
                        _lastLocation.value = startLoc
                        recordedWaypoints.add(GeoPoint(startLoc.latitude, startLoc.longitude))
                    }
                    AppLogger.log(
                        "LocationService",
                        "Setting trip start location from cached value: ${
                            potentialTripStartLocation?.let {
                                AppLogger.sanitizeLocation(it.latitude, it.longitude)
                            }
                        }"
                    )
                    potentialTripStartLocation = null // Clear the cache
                }
            } catch (e: Exception) {
                AppLogger.log("LocationService", "Error starting automatic trip: ${e.message}")
            } finally {
                isStartingTrip = false
            }
        }
    }

    private fun stopAutoTripAndSaveForReview() {
        AppLogger.log("LocationService", "Stopping automatic trip and saving for review.")
        _isTracking.value = false
        stillnessTimer?.cancel()
        stillnessTimer = null
        applicationScope.launch {
            saveTrip()
            evaluateTrackingState() // Re-evaluate state after trip ends
        }
    }

    private suspend fun stopTripAndPrepareForSummary() {
        AppLogger.log("LocationService", "Stopping trip for summary.")
        val wasTracking = _isTracking.value
        _isTracking.value = false
        stillnessTimer?.cancel()
        stillnessTimer = null
        isManualTrip = false
        isBluetoothTriggeredTrip = false
        if (wasTracking) {
            saveTrip()
        } else {
            ActiveTripCheckpointManager.clearCheckpoint(applicationContext)
        }
        applicationScope.launch {
            evaluateTrackingState() // Re-evaluate state after trip ends
        }
    }

    private suspend fun saveTrip(stopReason: String? = null) {
        val finalDistance = _distance.value
        val minTripDistance = userPreferencesRepository.minTripDistance.first()
        val shouldSave = finalDistance >= minTripDistance || (stopReason != null && finalDistance >= 50)
        if (shouldSave) { // Only save if distance meets or exceeds minimum threshold (or interrupted trip with movement)
            val startLocation = _startLocation.value
            val endLocation = _lastLocation.value
            val repository = (application as TripApplication).repository

            val isSmartLocationEnabled = userPreferencesRepository.isSmartLocationEnabled.first()
            val smartLocationRadius = userPreferencesRepository.smartLocationRadius.first()
            val savedPlaces = repository.getAllSavedPlaces().first()

            val offlinePendingAddress = applicationContext.getString(R.string.address_pending_offline)

            val rawStartAddress = startLocation?.let {
                geocoderHelper.getAddressFromLocation(it.latitude, it.longitude)
            } ?: offlinePendingAddress

            val rawEndAddress = endLocation?.let {
                geocoderHelper.getAddressFromLocation(it.latitude, it.longitude)
            } ?: offlinePendingAddress

            val geocodedStartAddress = if (rawStartAddress == "Unknown Start") offlinePendingAddress else rawStartAddress
            val geocodedEndAddress = if (rawEndAddress == "Unknown End") offlinePendingAddress else rawEndAddress

            val startAddress = geocoderHelper.getSmartAddress(
                originalAddress = geocodedStartAddress,
                lat = startLocation?.latitude,
                lng = startLocation?.longitude,
                favorites = savedPlaces,
                isEnabled = isSmartLocationEnabled,
                radius = smartLocationRadius
            )

            val endAddress = geocoderHelper.getSmartAddress(
                originalAddress = geocodedEndAddress,
                lat = endLocation?.latitude,
                lng = endLocation?.longitude,
                favorites = savedPlaces,
                isEnabled = isSmartLocationEnabled,
                radius = smartLocationRadius
            )

            val activeScheduleTarget = getActiveScheduleTarget()
            val defaultVehicleId = userPreferencesRepository.defaultVehicleId.first().takeIf { it != -1 }
            val tripType = when (activeScheduleTarget) {
                ScheduleTypeTarget.BUSINESS -> "Business"
                ScheduleTypeTarget.PERSONAL -> "Personal"
                ScheduleTypeTarget.NONE -> {
                    val isBusinessDefault = userPreferencesRepository.defaultIsBusiness.first()
                    if (isBusinessDefault) "Business" else "Personal"
                }
            }

            val isConfirmed = false // All live-tracked trips require review before confirmation
            val encodedPolyline = if (recordedWaypoints.size >= 2) PolylineUtils.encode(recordedWaypoints) else null
            recordedWaypoints.clear()

            val distKm = finalDistance / 1000.0
            val trip = Trip(
                startLoc = startAddress,
                endLoc = endAddress,
                distance = distKm,
                gpsDistance = distKm,
                type = tripType,
                description = "",
                date = tripStartDate ?: Date(),
                endDate = System.currentTimeMillis(),
                isConfirmed = isConfirmed,
                startLat = startLocation?.latitude,
                startLon = startLocation?.longitude,
                endLat = endLocation?.latitude,
                endLon = endLocation?.longitude,
                isAutomatic = _currentTripTrigger.value != TripTrigger.MANUAL,
                vehicleId = defaultVehicleId,
                trigger = _currentTripTrigger.value.name,
                routePolyline = encodedPolyline,
                stopReason = stopReason
            )
            val newId = repository.insert(trip)
            AppLogger.log("LocationService", "Trip saved with ID: $newId. Trigger: ${_currentTripTrigger.value}, Confirmed: $isConfirmed, stopReason: $stopReason")

            if (!isConfirmed) {
                val tripWithId = trip.copy(id = newId)
                TripNotificationManager.sendTripReviewNotification(applicationContext, tripWithId, currentDistanceUnit)
            }
        } else {
            recordedWaypoints.clear()
            AppLogger.log(
                "LocationService",
                "Trip too short, not saving. Distance: $finalDistance meters (Threshold: $minTripDistance meters)"
            )
        }
        lastCheckpointDistance = 0f
        lastCheckpointTime = 0L
        ActiveTripCheckpointManager.clearCheckpoint(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        val wasTracking = _isTracking.value
        stillnessTimer?.cancel()
        stillnessTimer = null
        isServiceRunning = false
        isForeground = false
        gpsElevationTimeoutJob?.cancel()
        gpsElevationTimeoutJob = null
        inaccurateElevatedFixCount = 0
        lowSpeedElevatedFixCount = 0
        disarmMotionSensor()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        _isTracking.value = false
        isMonitoring = false
        isGpsElevated = false
        try {
            unregisterReceiver(shutdownReceiver)
        } catch (_: Exception) {}
        if (wasTracking) {
            // The service was stopped while a trip was still running (e.g. by the system).
            // Save it for review instead of discarding it. The checkpoint stays in place until
            // saveTrip finishes, so if the process dies mid-save, the trip is recovered on next start.
            AppLogger.log("LocationService", "Service destroyed during an active trip. Saving it for review.")
            applicationScope.launch {
                try {
                    saveTrip(stopReason = STOP_REASON_SERVICE_STOPPED)
                } catch (e: Exception) {
                    AppLogger.log("LocationService", "Failed to save trip after service stop: ${e.message}")
                }
            }
        } else {
            ActiveTripCheckpointManager.clearCheckpoint(applicationContext)
        }
        AppLogger.log("LocationService", "Service destroyed.")
    }

    private fun showStillDrivingNotification() {
        val yesIntent = Intent(this, LocationService::class.java).apply { action = ACTION_STILL_DRIVING_YES }
        val noIntent = Intent(this, LocationService::class.java).apply { action = ACTION_STILL_DRIVING_NO }
        
        val yesPendingIntent = PendingIntent.getService(this, 10, yesIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val noPendingIntent = PendingIntent.getService(this, 11, noIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(this, "tracking_channel")
            .setContentTitle(getString(R.string.notification_still_driving_title))
            .setContentText(getString(R.string.notification_still_driving_text))
            .setSmallIcon(R.drawable.tricktrack_logo)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .addAction(0, getString(R.string.yes), yesPendingIntent)
            .addAction(0, getString(R.string.no), noPendingIntent)
            .setAutoCancel(true)
            .build()
        
        notificationManager.notify(2, notification)
    }

    private suspend fun restartStillnessTimer() {
        notificationManager.cancel(2)
        val stillnessTimerValue = userPreferencesRepository.stillnessTimer.first() * 1000L
        withContext(Dispatchers.Main) {
            stillnessTimer?.cancel()
            stillnessTimer = object : CountDownTimer(stillnessTimerValue, 1000) {
                override fun onTick(millisUntilFinished: Long) {}
                override fun onFinish() {
                    applicationScope.launch {
                        val minSpeedValueFlow = userPreferencesRepository.minSpeed.first()
                        val timeSinceLastLoc = System.currentTimeMillis() - lastLocationTime
                        
                        if (timeSinceLastLoc >= stillnessTimerValue && lastReportedSpeed > minSpeedValueFlow) {
                            showStillDrivingNotification()
                        } else {
                            stopAutoTripAndSaveForReview()
                        }
                    }
                }
            }.start()
        }
    }

    private fun createNotificationChannels() {
        val trackingName = "Trip Tracking"
        val trackingDesc = "Active trip tracking updates"
        val trackingImportance = NotificationManager.IMPORTANCE_LOW
        val trackingChannel = NotificationChannel("tracking_channel", trackingName, trackingImportance).apply {
            description = trackingDesc
        }

        val monitoringName = "Background Service"
        val monitoringDesc = "Background movement detection"
        val monitoringImportance = NotificationManager.IMPORTANCE_LOW
        val monitoringChannel = NotificationChannel("monitoring_channel", monitoringName, monitoringImportance).apply {
            description = monitoringDesc
            setShowBadge(false)
        }

        val notificationManager: NotificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(trackingChannel)
        notificationManager.createNotificationChannel(monitoringChannel)
    }

    companion object {
        // Read from BluetoothReceiver's background thread.
        @Volatile
        var isServiceRunning: Boolean = false
            private set

        const val STOP_REASON_SHUTDOWN = "SHUTDOWN"
        const val STOP_REASON_SERVICE_STOPPED = "SERVICE_STOPPED"

        private const val GPS_ELEVATION_TIMEOUT_MS = 60_000L
        private const val QUIET_LOG_INTERVAL_MS = 10 * 60_000L
        private const val TRIP_LOG_DISTANCE_M = 1_000.0
        private const val TRIP_LOG_INTERVAL_MS = 2 * 60_000L
        private const val MAX_INACCURATE_ELEVATED_FIXES = 5
        private const val MAX_LOW_SPEED_ELEVATED_FIXES = 6

        const val EXTRA_CAR_MODE_EVENT = "ch.opum.tricktrack.EXTRA_CAR_MODE_EVENT"
        const val EXTRA_CONNECTED_DEVICE_ADDRESS = "ch.opum.tricktrack.EXTRA_CONNECTED_DEVICE_ADDRESS"
        const val EXTRA_DISCONNECTED_DEVICE_ADDRESS = "ch.opum.tricktrack.EXTRA_DISCONNECTED_DEVICE_ADDRESS"

        const val ACTION_START_MANUAL = "ACTION_START_MANUAL"
        const val ACTION_START_AUTOMATIC = "ACTION_START_AUTOMATIC"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_START_MONITORING = "ACTION_START_MONITORING"
        const val ACTION_STOP_MONITORING = "ACTION_STOP_MONITORING"
        const val ACTION_BLUETOOTH_CONNECTED = "ACTION_BLUETOOTH_CONNECTED"
        const val ACTION_BLUETOOTH_DISCONNECTED = "ACTION_BLUETOOTH_DISCONNECTED"
        const val ACTION_STILL_DRIVING_YES = "ACTION_STILL_DRIVING_YES"
        const val ACTION_STILL_DRIVING_NO = "ACTION_STILL_DRIVING_NO"

        private val _distance = MutableStateFlow(0.0)
        val distance = _distance.asStateFlow()

        private val _startLocation = MutableStateFlow<Location?>(null)

        private val _lastLocation = MutableStateFlow<Location?>(null)

        private val _isTracking =
            MutableStateFlow(value = false)
        val isTracking = _isTracking.asStateFlow()

        private val _motionSensorInfo = MutableStateFlow<MotionSensorInfo?>(null)
        val motionSensorInfo = _motionSensorInfo.asStateFlow()

        private val _lastMovementInfo = MutableStateFlow<MovementInfo?>(null)
        val lastMovementInfo = _lastMovementInfo.asStateFlow()

        private val _currentTripTrigger = MutableStateFlow(TripTrigger.MANUAL)
    }
}

