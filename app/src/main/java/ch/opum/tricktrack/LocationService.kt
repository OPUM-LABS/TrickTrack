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
import ch.opum.tricktrack.domain.DistanceMeter
import ch.opum.tricktrack.domain.GpsFix
import ch.opum.tricktrack.domain.MonitoringSettings
import ch.opum.tricktrack.domain.MonitoringStep
import ch.opum.tricktrack.domain.MovementDetector
import ch.opum.tricktrack.domain.SpeedOutcome
import ch.opum.tricktrack.domain.StillnessDetector
import ch.opum.tricktrack.domain.StillnessTimeout
import ch.opum.tricktrack.domain.TrackingDecision
import ch.opum.tricktrack.domain.TripDetection
import ch.opum.tricktrack.domain.TripDistanceTracker
import ch.opum.tricktrack.domain.TripRules
import ch.opum.tricktrack.domain.TripStep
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
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import org.osmdroid.util.GeoPoint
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
    // write of this service's state (isMonitoring, the detectors, timers, ...) happens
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
    private var isStartingTrip = false
    private lateinit var notificationManager: NotificationManager
    private var lastLocationTime: Long = 0
    private var currentDistanceUnit: DistanceUnit = DistanceUnit.KM
    private var currentMinSpeed: Int = 10
    private var currentIsDistanceMonitoringEnabled: Boolean = true
    private var currentDistanceMonitoringRadius: Int = 50

    // The decisions (when a trip starts, how far it went, when it ends) live in these plain classes,
    // which are unit-tested; this service only feeds them fixes and acts on their answers.
    private val distanceMeter = DistanceMeter { a, b ->
        val result = FloatArray(1)
        Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, result)
        result[0]
    }
    private val movementDetector = MovementDetector(distanceMeter)
    private val tripTracker = TripDistanceTracker(distanceMeter)
    private val stillnessDetector = StillnessDetector(distanceMeter)

    private lateinit var sensorManager: SensorManager
    private var significantMotionSensor: Sensor? = null
    private var accelerometerSensor: Sensor? = null
    private var triggerEventListener: TriggerEventListener? = null
    private var accelerometerListener: SensorEventListener? = null
    private var gpsElevationTimeoutJob: Job? = null
    private var isCarModeConnected: Boolean? = null
    private var isForeground: Boolean = false

    // Quiet-fix summary: while stationary, monitoring fixes are counted and summarised every
    // QUIET_LOG_INTERVAL_MS instead of logging two lines per fix (which filled the 2 MB log in a day or two).
    private var quietFixCount = 0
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
                // No address lookup now (the network may be gone and the phone won't wait): the trip is written to
                // the checkpoint, on disk before returning, and saved with its addresses on the next start
                // (ActiveTripRecoveryHelper, stopReason SHUTDOWN).
                try {
                    val build = checkpointBuilder(System.currentTimeMillis())
                    runBlocking(Dispatchers.IO) {
                        ActiveTripCheckpointManager.saveCheckpoint(applicationContext, build(), commit = true)
                    }
                } catch (e: Exception) {
                    AppLogger.log("LocationService", "Could not write the checkpoint at shutdown: ${e.message}")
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
            null -> { // Restarted by Android after it stopped the service (START_STICKY): carry on as before.
                AppLogger.log("LocationService", "Service restarted by the system. Checking tracking state.")
                applicationScope.launch {
                    try {
                        evaluateTrackingState()
                    } catch (e: Exception) {
                        AppLogger.log("LocationService", "Could not resume tracking after restart: ${e.message}")
                        stopSelf()
                    }
                }
            }
        }
        return START_STICKY
    }

    private suspend fun evaluateTrackingState() {
        // Whatever happens below, the schedule's next start or end wakes the app again.
        ScheduleAlarm.update(applicationContext, userPreferencesRepository)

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

        AppLogger.log("LocationService", "Evaluating tracking state:")
        AppLogger.log("LocationService", "  bluetoothTrigger: $isBtTriggerEnabled, autoTracking: $isAutoTrackingEnabled, scheduleAllows: $isTrackingAllowed")
        if (isScheduleEnabled) AppLogger.log("LocationService", "  activeScheduleTarget: $activeScheduleTarget")
        AppLogger.log("LocationService", "  isAnySelectedDeviceConnected: $isAnySelectedDeviceConnected")
        AppLogger.log("LocationService", "  _isTracking.value (trip active): ${_isTracking.value}")
        AppLogger.log("LocationService", "  isMonitoring (monitoring active): $isMonitoring")

        val activeTrigger = if (_isTracking.value) _currentTripTrigger.value else null
        val decision = TripDetection.trackingDecision(
            activeTrigger = activeTrigger,
            bluetoothEnabled = isBtTriggerEnabled,
            deviceConnected = isAnySelectedDeviceConnected,
            autoTrackingEnabled = isAutoTrackingEnabled,
            scheduleAllows = isTrackingAllowed,
        )
        when (decision) {
            TrackingDecision.KEEP_TRIP ->
                AppLogger.log("LocationService", "Trip active ($activeTrigger) and its conditions still hold. Continuing trip.")
            TrackingDecision.STOP_TRIP -> {
                AppLogger.log("LocationService", "Trip active ($activeTrigger), but its conditions no longer hold. Stopping trip.")
                stopTripAndPrepareForSummary() // This will call evaluateTrackingState again, which will then decide the next state.
            }
            TrackingDecision.START_BLUETOOTH_TRIP -> {
                AppLogger.log("LocationService", "Bluetooth conditions met. Starting trip.")
                stopMonitoringInternal() // Stop monitoring if active
                isBluetoothTriggeredTrip = true
                _currentTripTrigger.value = TripTrigger.BLUETOOTH
                startTrip()
            }
            TrackingDecision.MONITOR -> {
                AppLogger.log("LocationService", "Auto tracking enabled. Starting/Continuing monitoring.")
                if (!isMonitoring) { // Only start monitoring if not already monitoring
                    startMonitoring()
                }
            }
            TrackingDecision.STOP_SERVICE -> {
                AppLogger.log("LocationService", "No tracking conditions met. Stopping all tracking.")
                stopMonitoring() // This stops the service entirely
            }
        }
    }

    private suspend fun getActiveScheduleTarget(at: Calendar = Calendar.getInstance()): ScheduleTypeTarget {
        if (!userPreferencesRepository.isScheduleEnabled.first()) {
            val isBusinessDefault = userPreferencesRepository.defaultIsBusiness.first()
            return if (isBusinessDefault) ScheduleTypeTarget.BUSINESS else ScheduleTypeTarget.PERSONAL
        }
        return TripRules.activeScheduleTarget(true, userPreferencesRepository.scheduleSettings.first(), at)
    }

    /** "Business" or "Personal" for a trip that started at [start], from the schedule or the default type. */
    private suspend fun tripTypeAt(start: Date?): String = when (
        getActiveScheduleTarget(Calendar.getInstance().apply { if (start != null) time = start })
    ) {
        ScheduleTypeTarget.BUSINESS -> "Business"
        ScheduleTypeTarget.PERSONAL -> "Personal"
        ScheduleTypeTarget.NONE -> if (userPreferencesRepository.defaultIsBusiness.first()) "Business" else "Personal"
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
        if (!isMonitoring || _isTracking.value || movementDetector.isElevated) return
        AppLogger.log("LocationService", "Motion detected (${triggerSource ?: "Sensor"})! Elevating to High-Accuracy GPS for speed check.")
        movementDetector.elevate()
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
            if (isMonitoring && !_isTracking.value && movementDetector.isElevated) {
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
        movementDetector.lowerToLowPower()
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
        movementDetector.reset()
        gpsElevationTimeoutJob?.cancel()
        gpsElevationTimeoutJob = null
        AppLogger.log("LocationService", "Starting monitoring and resetting state.")
        val notification = NotificationCompat.Builder(this, "monitoring_channel")
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.waiting_for_movement))
            .setSmallIcon(R.drawable.tricktrack_outline)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent())
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NotificationIds.TRACKING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NotificationIds.TRACKING, notification)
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
                startForeground(NotificationIds.TRACKING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NotificationIds.TRACKING, notification)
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
        movementDetector.reset()
        disarmMotionSensor()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        isMonitoring = false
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
        isMonitoring = false // Ensure monitoring is off
        stillnessDetector.reset()
        val now = System.currentTimeMillis()
        resetTripLogSummary(now, 0.0)
        _isTracking.value = true
        tripTracker.begin(now)
        _distance.value = 0.0
        tripStartDate = Date(now)
        // The previous trip's checkpoint stays until that trip is saved (saveTrip clears it); this trip's first
        // checkpoint replaces it.
        AppLogger.log("LocationService", "Starting location service for trip tracking.")

        val notification = buildNotification(0.0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NotificationIds.TRACKING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NotificationIds.TRACKING, notification)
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

    private fun Location.toFix() = GpsFix(
        lat = latitude,
        lon = longitude,
        timeMs = time,
        accuracyM = if (hasAccuracy()) accuracy else null,
    )

    private fun reportMovement(distanceM: Float, speedKmh: Double, counter: Int) {
        _lastMovementInfo.value = MovementInfo(
            timestamp = System.currentTimeMillis(),
            distanceMeters = distanceM,
            speedKmh = speedKmh,
            speedThresholdKmh = currentMinSpeed,
            counter = counter
        )
    }

    private fun handleMonitoringLocation(location: Location) {
        if (isStartingTrip) {
            AppLogger.log("LocationService", "Already starting a trip, ignoring new location update for monitoring.")
            return
        }

        val settings = MonitoringSettings(
            lowPowerMode = currentIsDistanceMonitoringEnabled,
            wakeUpRadiusM = currentDistanceMonitoringRadius,
            minSpeedKmh = currentMinSpeed,
        )
        val minSpeed = settings.minSpeedKmh
        when (val step = movementDetector.onFix(location.toFix(), settings)) {
            MonitoringStep.Baseline -> reportMovement(0f, 0.0, 0)
            MonitoringStep.TooSoon -> Unit
            is MonitoringStep.StillNearby -> noteQuietFix(speedKmh = null, distanceM = step.distanceM)
            is MonitoringStep.WakeUp -> {
                AppLogger.log("LocationService", "Low-power displacement detected: ${step.distanceM}m >= Wake-Up Radius (${step.radiusM}m). Elevating GPS.")
                onMotionDetected(triggerSource = "Wake-Up Radius (${step.radiusM}m)")
            }
            is MonitoringStep.Inaccurate -> {
                if (step.countsTowardsDowngrade) {
                    AppLogger.log(
                        "LocationService",
                        "Ignoring inaccurate GPS fix during speed check. Accuracy: ${step.accuracyM}m (Count: ${step.count}/${TripDetection.MAX_INACCURATE_ELEVATED_FIXES})"
                    )
                    if (step.downgrade) {
                        AppLogger.log("LocationService", "Received ${step.count} consecutive inaccurate fixes (>${TripDetection.MAX_ACCURACY_M.toInt()}m) while elevated. Returning to Low-Power Motion Detection.")
                        downgradeToLowPowerMonitoring()
                    }
                } else {
                    AppLogger.log("LocationService", "Ignoring inaccurate GPS fix during speed check. Accuracy: ${step.accuracyM}m")
                }
            }
            is MonitoringStep.StaleBaseline ->
                AppLogger.log("LocationService", "Previous monitoring location is stale (${step.seconds}s old). Refreshing baseline for speed check.")
            is MonitoringStep.Implausible ->
                AppLogger.log("LocationService", "Ignoring impossible teleportation speed: ${step.speedKmh} km/h")
            is MonitoringStep.Measured -> {
                // Log every fix while above the threshold or during the short elevated-GPS speed check;
                // routine stationary fixes are only summarised (see noteQuietFix).
                val isElevatedCheck = settings.lowPowerMode && movementDetector.isElevated
                if (step.speedKmh >= minSpeed || isElevatedCheck) {
                    AppLogger.log("LocationService", "Monitoring: TimeDiff: ${step.seconds}s, Distance: ${step.distanceM}m, Speed: ${step.speedKmh} km/h (Threshold: $minSpeed km/h)")
                }
                when (step.outcome) {
                    SpeedOutcome.FAST, SpeedOutcome.START_TRIP -> {
                        if (step.fastFixes == 1) AppLogger.log("LocationService", "Potential trip start detected and cached.")
                        AppLogger.log("LocationService", "High speed detected. Counter: ${step.fastFixes}")
                        if (step.outcome == SpeedOutcome.START_TRIP) {
                            isStartingTrip = true
                            gpsElevationTimeoutJob?.cancel()
                            gpsElevationTimeoutJob = null
                            disarmMotionSensor()
                            startAutoTrip()
                        } else if (isElevatedCheck) {
                            startGpsElevationTimeout()
                        }
                    }
                    SpeedOutcome.SLOW_RESET ->
                        AppLogger.log("LocationService", "Speed below threshold ($minSpeed km/h). Resetting counter.")
                    SpeedOutcome.SLOW -> noteQuietFix(speedKmh = step.speedKmh, distanceM = step.distanceM)
                    SpeedOutcome.SLOW_ELEVATED, SpeedOutcome.DOWNGRADE -> {
                        AppLogger.log("LocationService", "Speed below threshold ($minSpeed km/h). Low-speed count: ${step.slowFixes}/${TripDetection.MAX_LOW_SPEED_ELEVATED_FIXES}")
                        if (step.outcome == SpeedOutcome.DOWNGRADE) {
                            reportMovement(step.distanceM, step.speedKmh, 0)
                            downgradeToLowPowerMonitoring()
                            return
                        }
                    }
                }
                reportMovement(step.distanceM, step.speedKmh, step.fastFixes)
            }
        }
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
    private fun noteTripFix(accuracyM: Float?, skipped: Boolean, now: Long) {
        tripLogFixes++
        if (skipped) tripLogSkipped++
        if (accuracyM != null && accuracyM > tripLogWorstAccuracy) tripLogWorstAccuracy = accuracyM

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
        val fix = location.toFix()
        val previous = tripTracker.last
        val now = System.currentTimeMillis()
        val prevLocationTime = lastLocationTime
        lastLocationTime = now

        when (val step = tripTracker.onFix(fix)) {
            is TripStep.WaitingForStart -> {
                AppLogger.log("LocationService", "Waiting for better accuracy for start location. Current: ${step.accuracyM}m (Threshold: ${TripDetection.MAX_START_ACCURACY_M.toInt()}m)")
                return
            }
            is TripStep.StartLocked ->
                AppLogger.log("LocationService", "Initial trip start location locked with accuracy: ${step.accuracyM ?: 0f}m")
            is TripStep.Accepted -> noteTripFix(fix.accuracyM, skipped = false, now = now)
            is TripStep.Skipped -> noteTripFix(fix.accuracyM, skipped = true, now = now)
        }
        _distance.value = tripTracker.distanceM
        updateNotification(_distance.value)

        if (tripTracker.checkpointDue(now)) {
            saveCheckpoint(now)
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
                // A fix that arrives after the trip ended must not start a countdown for it.
                if (!_isTracking.value || _currentTripTrigger.value != TripTrigger.AUTOMATIC) return@withContext

                val reference = previous ?: tripTracker.start
                if (reference == null) {
                    if (stillnessTimer == null) startStillnessTimer(stillnessTimerValue)
                    return@withContext
                }
                val wasAskingDriver = stillnessDetector.askedDriver
                val check = stillnessDetector.check(reference, fix, prevLocationTime, now, minSpeedValue)
                if (wasAskingDriver) {
                    AppLogger.log("LocationService", "GPS signal back. Withdrawing the 'Still driving?' question.")
                    notificationManager.cancel(NotificationIds.STILL_DRIVING)
                }

                // Logging only: while driving the timer is restarted on every fix, so log the
                // transitions and the slow fixes (which decide when the trip ends), not every fix.
                if (check.justSlowed) {
                    AppLogger.log(
                        "LocationService",
                        "Slowed below $minSpeedValue km/h. Stillness countdown running (${stillnessTimerValue / 1000}s)."
                    )
                }
                if (!check.isMoving) {
                    AppLogger.log(
                        "LocationService",
                        "Stillness check. Calculated Speed: %.2f km/h. TimeDelta: %.2fs. DistDelta: %.2fm.".format(
                            Locale.US, check.speedKmh, check.seconds, check.distanceM
                        )
                    )
                } else if (check.movingAgain) {
                    AppLogger.log(
                        "LocationService",
                        "Moving again (%.1f km/h > $minSpeedValue km/h). Stillness timer reset.".format(Locale.US, check.speedKmh)
                    )
                }

                // The countdown starts again on every fix that shows the car moving, so it runs out
                // after standing still for the whole time, or when the fixes stop (signal lost).
                // Slow fixes leave a running countdown alone.
                if (check.isMoving || stillnessTimer == null || wasAskingDriver) {
                    startStillnessTimer(stillnessTimerValue)
                }
            }
        }
    }

    /** Writes the running trip to the checkpoint file, so it can be recovered after a crash. */
    private fun saveCheckpoint(now: Long) {
        val build = checkpointBuilder(now)
        applicationScope.launch(Dispatchers.IO) {
            try {
                ActiveTripCheckpointManager.saveCheckpoint(applicationContext, build())
            } catch (e: Exception) {
                AppLogger.log("LocationService", "Failed to save active trip checkpoint: ${e.message}")
            }
        }
    }

    /** Takes the trip's state now; the returned function reads the settings and builds the checkpoint. */
    private fun checkpointBuilder(now: Long): suspend () -> ActiveTripCheckpointData {
        val snapshot = tripTracker.snapshot()
        val polyline = encodeRoute(snapshot.route)
        val startTime = tripStartDate?.time ?: now
        val triggerName = _currentTripTrigger.value.name
        return {
                val defaultVehicleId = userPreferencesRepository.defaultVehicleId.first().takeIf { it != -1 }
                ActiveTripCheckpointData(
                    startTime = startTime,
                    startLat = snapshot.start?.lat,
                    startLon = snapshot.start?.lon,
                    startLoc = "",
                    lastLat = snapshot.last?.lat,
                    lastLon = snapshot.last?.lon,
                    lastLoc = "",
                    distanceMeters = snapshot.distanceM.toFloat(),
                    routePolyline = polyline,
                    trigger = triggerName,
                    vehicleId = defaultVehicleId,
                    type = tripTypeAt(Date(startTime)),
                    lastUpdated = now
                )
        }
    }

    private fun encodeRoute(route: List<GpsFix>): String? =
        if (route.size >= 2) PolylineUtils.encode(route.map { GeoPoint(it.lat, it.lon) }) else null

    /** Starts the stillness countdown; when it runs out, the trip ends (or the driver is asked). */
    private fun startStillnessTimer(stillnessMs: Long) {
        stillnessTimer?.cancel()
        stillnessTimer = object : CountDownTimer(stillnessMs, 1000) {
            override fun onTick(millisUntilFinished: Long) {}
            override fun onFinish() {
                applicationScope.launch {
                    val minSpeed = userPreferencesRepository.minSpeed.first()
                    val msSinceLastFix = System.currentTimeMillis() - lastLocationTime
                    when (stillnessDetector.onTimeout(msSinceLastFix, stillnessMs, minSpeed)) {
                        StillnessTimeout.ASK_DRIVER -> {
                            AppLogger.log("LocationService", "Stillness timer finished but signal might be lost. Asking user.")
                            showStillDrivingNotification()
                            // Without an answer or a new fix, the trip ends when this runs out too.
                            withContext(Dispatchers.Main) {
                                startStillnessTimer(maxOf(stillnessMs, SIGNAL_LOST_GRACE_MS))
                            }
                        }
                        StillnessTimeout.END_TRIP -> {
                            AppLogger.log("LocationService", "Stillness timer finished, stopping auto trip.")
                            stopAutoTripAndSaveForReview()
                        }
                        StillnessTimeout.END_TRIP_SIGNAL_LOST -> {
                            AppLogger.log("LocationService", "No GPS signal and no answer. Ending auto trip at the last fix.")
                            notificationManager.cancel(NotificationIds.STILL_DRIVING)
                            stopAutoTripAndSaveForReview(endAtLastFix = true)
                        }
                    }
                }
            }
        }.start()
    }

    private fun buildNotification(distance: Double): android.app.Notification {
        // Stop ends the trip here in the service, without opening the app; tapping the notification opens it.
        val stopPendingIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, LocationService::class.java).setAction(ACTION_STOP),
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
            .setContentIntent(openAppIntent())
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
        notificationManager.notify(NotificationIds.TRACKING, notification)
    }

    private fun startAutoTrip() {
        applicationScope.launch {
            try {
                // The check for Bluetooth priority is now handled in evaluateTrackingState()
                // This function just starts the auto trip if called.
                AppLogger.log("LocationService", "Starting automatic trip")
                isManualTrip = false // Auto trips are not manual
                isBluetoothTriggeredTrip = false
                _currentTripTrigger.value = TripTrigger.AUTOMATIC
                withContext(Dispatchers.Main) {
                    val cachedStart = movementDetector.takeTripStart()
                    startTrip()
                    // Begin again at the fix where the car started moving, so the first metres count.
                    if (cachedStart != null) tripTracker.begin(System.currentTimeMillis(), cachedStart)
                    AppLogger.log(
                        "LocationService",
                        "Setting trip start location from cached value: ${
                            cachedStart?.let { AppLogger.sanitizeLocation(it.lat, it.lon) }
                        }"
                    )
                }
            } catch (e: Exception) {
                AppLogger.log("LocationService", "Error starting automatic trip: ${e.message}")
            } finally {
                isStartingTrip = false
            }
        }
    }

    private fun stopAutoTripAndSaveForReview(endAtLastFix: Boolean = false) {
        AppLogger.log("LocationService", "Stopping automatic trip and saving for review.")
        _isTracking.value = false
        stillnessTimer?.cancel()
        stillnessTimer = null
        applicationScope.launch {
            saveTrip(endAtLastFix = endAtLastFix)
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

    /** [endAtLastFix]: the trip ends at its last GPS fix (signal lost), not now. */
    private suspend fun saveTrip(stopReason: String? = null, endAtLastFix: Boolean = false) {
        // Taken first: a new trip may start while this one is geocoded.
        val recorded = tripTracker.snapshot()
        val recordedStartDate = tripStartDate ?: Date()
        val recordedTrigger = _currentTripTrigger.value
        val finalDistance = recorded.distanceM
        val minTripDistance = userPreferencesRepository.minTripDistance.first()
        // Only save if long enough (or an interrupted trip with some movement).
        if (TripDetection.shouldSaveTrip(finalDistance, minTripDistance, interrupted = stopReason != null)) {
            val startLocation = recorded.start
            val endLocation = recorded.last
            val repository = (application as TripApplication).repository

            val isSmartLocationEnabled = userPreferencesRepository.isSmartLocationEnabled.first()
            val smartLocationRadius = userPreferencesRepository.smartLocationRadius.first()
            val savedPlaces = repository.getAllSavedPlaces().first()

            val offlinePendingAddress = applicationContext.getString(R.string.address_pending_offline)

            val rawStartAddress = startLocation?.let {
                geocoderHelper.getAddressFromLocation(it.lat, it.lon)
            } ?: offlinePendingAddress

            val rawEndAddress = endLocation?.let {
                geocoderHelper.getAddressFromLocation(it.lat, it.lon)
            } ?: offlinePendingAddress

            val geocodedStartAddress = if (rawStartAddress == "Unknown Start") offlinePendingAddress else rawStartAddress
            val geocodedEndAddress = if (rawEndAddress == "Unknown End") offlinePendingAddress else rawEndAddress

            val startAddress = geocoderHelper.getSmartAddress(
                originalAddress = geocodedStartAddress,
                lat = startLocation?.lat,
                lng = startLocation?.lon,
                favorites = savedPlaces,
                isEnabled = isSmartLocationEnabled,
                radius = smartLocationRadius
            )

            val endAddress = geocoderHelper.getSmartAddress(
                originalAddress = geocodedEndAddress,
                lat = endLocation?.lat,
                lng = endLocation?.lon,
                favorites = savedPlaces,
                isEnabled = isSmartLocationEnabled,
                radius = smartLocationRadius
            )

            val defaultVehicleId = userPreferencesRepository.defaultVehicleId.first().takeIf { it != -1 }
            // A favourite with a type at either end decides first, then the schedule or the default type.
            val tripType = TripRules.placeTripType(
                startLocation?.lat, startLocation?.lon, endLocation?.lat, endLocation?.lon, savedPlaces, smartLocationRadius
            ) ?: tripTypeAt(recordedStartDate)

            val isConfirmed = false // All live-tracked trips require review before confirmation
            val encodedPolyline = encodeRoute(recorded.route)

            val distKm = finalDistance / 1000.0
            val trip = Trip(
                startLoc = startAddress,
                endLoc = endAddress,
                distance = distKm,
                gpsDistance = distKm,
                type = tripType,
                description = "",
                date = recordedStartDate,
                endDate = recorded.last?.timeMs?.takeIf { endAtLastFix && it > recordedStartDate.time }
                    ?: System.currentTimeMillis(),
                isConfirmed = isConfirmed,
                startLat = startLocation?.lat,
                startLon = startLocation?.lon,
                endLat = endLocation?.lat,
                endLon = endLocation?.lon,
                isAutomatic = recordedTrigger != TripTrigger.MANUAL,
                vehicleId = defaultVehicleId,
                trigger = recordedTrigger.name,
                routePolyline = encodedPolyline,
                stopReason = stopReason
            )
            val newId = repository.insert(trip)
            AppLogger.log("LocationService", "Trip saved with ID: $newId. Trigger: ${recordedTrigger}, Confirmed: $isConfirmed, stopReason: $stopReason")

            if (!isConfirmed) {
                val tripWithId = trip.copy(id = newId)
                TripNotificationManager.sendTripReviewNotification(applicationContext, tripWithId, currentDistanceUnit)
            }
        } else {
            AppLogger.log(
                "LocationService",
                "Trip too short, not saving. Distance: $finalDistance meters (Threshold: $minTripDistance meters)"
            )
        }
        ActiveTripCheckpointManager.clearCheckpointOf(applicationContext, recordedStartDate.time)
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
        movementDetector.reset()
        disarmMotionSensor()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        _isTracking.value = false
        isMonitoring = false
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
        }
        // Without a running trip, a checkpoint belongs to a trip still being saved (saveTrip clears it) or to the
        // shutdown (saved on the next start): it stays.
        AppLogger.log("LocationService", "Service destroyed.")
    }

    private fun showStillDrivingNotification() {
        val yesIntent = Intent(this, LocationService::class.java).apply { action = ACTION_STILL_DRIVING_YES }
        val noIntent = Intent(this, LocationService::class.java).apply { action = ACTION_STILL_DRIVING_NO }
        
        val yesPendingIntent = PendingIntent.getService(this, 10, yesIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val noPendingIntent = PendingIntent.getService(this, 11, noIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        // Its own channel with high importance: on the low-importance tracking channel it made no sound and did not
        // pop up, so the trip ended without the driver noticing.
        val notification = NotificationCompat.Builder(this, STILL_DRIVING_CHANNEL)
            .setContentTitle(getString(R.string.notification_still_driving_title))
            .setContentText(getString(R.string.notification_still_driving_text))
            .setSmallIcon(R.drawable.tricktrack_logo)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openAppIntent())
            .addAction(0, getString(R.string.yes), yesPendingIntent)
            .addAction(0, getString(R.string.no), noPendingIntent)
            .setAutoCancel(true)
            .build()
        
        notificationManager.notify(NotificationIds.STILL_DRIVING, notification)
    }

    private suspend fun restartStillnessTimer() {
        notificationManager.cancel(NotificationIds.STILL_DRIVING)
        stillnessDetector.driverAnswered()
        val stillnessTimerValue = userPreferencesRepository.stillnessTimer.first() * 1000L
        withContext(Dispatchers.Main) {
            startStillnessTimer(stillnessTimerValue)
        }
    }

    /** Opens the app as it is (no restart). */
    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Names and descriptions in the app's language; creating a channel again only updates them. */
    private fun createNotificationChannels() {
        val trackingChannel = NotificationChannel(
            "tracking_channel", getString(R.string.channel_tracking_name), NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_tracking_description)
        }
        val monitoringChannel = NotificationChannel(
            "monitoring_channel", getString(R.string.channel_monitoring_name), NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_monitoring_description)
            setShowBadge(false)
        }
        val stillDrivingChannel = NotificationChannel(
            STILL_DRIVING_CHANNEL, getString(R.string.channel_still_driving_name), NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_still_driving_description)
        }

        val notificationManager: NotificationManager =
            getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(trackingChannel)
        notificationManager.createNotificationChannel(monitoringChannel)
        notificationManager.createNotificationChannel(stillDrivingChannel)
    }

    companion object {
        // Read from BluetoothReceiver's background thread.
        @Volatile
        var isServiceRunning: Boolean = false
            private set

        const val STOP_REASON_SHUTDOWN = "SHUTDOWN"
        private const val STILL_DRIVING_CHANNEL = "still_driving_channel"
        const val STOP_REASON_SERVICE_STOPPED = "SERVICE_STOPPED"

        private const val GPS_ELEVATION_TIMEOUT_MS = 60_000L
        /** After "Still driving?" goes unanswered with no GPS fix, the trip ends after this long. */
        private const val SIGNAL_LOST_GRACE_MS = 10 * 60_000L
        private const val QUIET_LOG_INTERVAL_MS = 10 * 60_000L
        private const val TRIP_LOG_DISTANCE_M = 1_000.0
        private const val TRIP_LOG_INTERVAL_MS = 2 * 60_000L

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

