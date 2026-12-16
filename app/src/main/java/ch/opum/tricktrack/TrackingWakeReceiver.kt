package ch.opum.tricktrack

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.domain.TripRules
import ch.opum.tricktrack.logging.AppLogger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Starts tracking again without the app being opened: after the phone restarts, after an app update, and when the
 * tracking schedule starts or ends (an alarm set by [ScheduleAlarm]).
 */
class TrackingWakeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED && action != ACTION_SCHEDULE_ALARM) return
        val app = context.applicationContext as TripApplication
        val pendingResult = goAsync()
        app.applicationScope.launch {
            try {
                val prefs = app.userPreferencesRepository
                AppLogger.log("TrackingWakeReceiver", "Received $action.")
                if (wantsService(prefs) && hasLocationPermission(context)) {
                    startService(context)
                }
                // The service sets the next alarm too; this covers a start that failed or wasn't needed.
                ScheduleAlarm.update(context, prefs)
            } catch (e: Exception) {
                AppLogger.log("TrackingWakeReceiver", "Could not restart tracking: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun wantsService(prefs: UserPreferencesRepository): Boolean =
        prefs.isAutoTrackingEnabled.first() || prefs.bluetoothTriggerEnabled.first()

    private fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val background = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine && background
    }

    private fun startService(context: Context) {
        val serviceIntent = Intent(context, LocationService::class.java).setAction(LocationService.ACTION_START_MONITORING)
        try {
            if (LocationService.isServiceRunning) {
                context.startService(serviceIntent)
            } else {
                // Allowed after boot; from the schedule alarm only while the app is exempt from battery optimisation.
                ContextCompat.startForegroundService(context, serviceIntent)
            }
        } catch (e: Exception) {
            AppLogger.log("TrackingWakeReceiver", "Could not start LocationService: ${e.message}")
        }
    }

    companion object {
        const val ACTION_SCHEDULE_ALARM = "ch.opum.tricktrack.ACTION_SCHEDULE_ALARM"
    }
}

/** The alarm that wakes [TrackingWakeReceiver] when the tracking schedule starts or ends. */
object ScheduleAlarm {

    /** Sets the alarm for the schedule's next start or end, or cancels it when no trigger depends on the schedule. */
    suspend fun update(context: Context, prefs: UserPreferencesRepository) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, TrackingWakeReceiver::class.java).setAction(TrackingWakeReceiver.ACTION_SCHEDULE_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerOn = prefs.isAutoTrackingEnabled.first() || prefs.bluetoothTriggerEnabled.first()
        val next = if (triggerOn && prefs.isScheduleEnabled.first()) {
            TripRules.nextTrackingWindowChange(prefs.scheduleSettings.first(), Calendar.getInstance())
        } else {
            null
        }
        if (next == null) {
            alarmManager.cancel(pendingIntent)
            return
        }
        // Inexact (no exact-alarm permission needed); Android may deliver it a few minutes late.
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pendingIntent)
        AppLogger.log("ScheduleAlarm", "Next schedule check at %02d:%02d.".format(next[Calendar.HOUR_OF_DAY], next[Calendar.MINUTE]))
    }
}
