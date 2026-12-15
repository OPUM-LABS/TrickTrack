package ch.opum.tricktrack.domain

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import ch.opum.tricktrack.LocationService
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.logging.AppLogger
import ch.opum.tricktrack.ui.TripTrigger
import kotlinx.coroutines.flow.first

/** Starts and stops the tracking service. */
class TrackingController(private val context: Context) {

    fun startTrip(trigger: TripTrigger) {
        val intent = Intent(context, LocationService::class.java).apply {
            action = when (trigger) {
                TripTrigger.MANUAL, TripTrigger.BLUETOOTH -> LocationService.ACTION_START_MANUAL
                TripTrigger.AUTOMATIC -> LocationService.ACTION_START_AUTOMATIC
            }
            putExtra("trigger", trigger)
        }
        context.startService(intent)
    }

    fun stopTrip() {
        context.startService(Intent(context, LocationService::class.java).setAction(LocationService.ACTION_STOP))
    }

    /** Asks the service to re-read its settings (auto tracking, Bluetooth, schedule, wake-up radius). */
    fun refreshMonitoring() {
        context.startService(Intent(context, LocationService::class.java).setAction(LocationService.ACTION_START_MONITORING))
    }

    /** At app start: starts monitoring when automatic tracking is on and background location is allowed. */
    suspend fun startMonitoringIfEnabled(userPreferencesRepository: UserPreferencesRepository) {
        val hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, "android.permission.ACCESS_BACKGROUND_LOCATION") == PackageManager.PERMISSION_GRANTED
        if (hasPermission && userPreferencesRepository.isAutoTrackingEnabled.first()) {
            AppLogger.log("TrackingController", "Initial check: Auto-tracking is enabled, starting monitoring.")
            refreshMonitoring()
        }
    }
}
