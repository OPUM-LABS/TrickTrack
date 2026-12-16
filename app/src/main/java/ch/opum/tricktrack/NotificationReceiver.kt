package ch.opum.tricktrack

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import ch.opum.tricktrack.logging.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tripId = intent.getLongExtra("trip_id", -1L)
        if (tripId == -1L) return

        val application = context.applicationContext as TripApplication
        val repository = application.repository

        when (intent.action) {
            ACTION_ACCEPT_TRIP -> {
                AppLogger.log("NotificationReceiver", "Accepting trip: $tripId")
                val pendingResult = goAsync()
                application.applicationScope.launch(Dispatchers.IO) {
                    try {
                        // Same rules as approving in Review: odometer chain, older trips of the vehicle first.
                        val prefs = application.userPreferencesRepository
                        val done = application.tripActions.approveFromNotification(
                            tripId, prefs.defaultIsBusiness.first(), prefs.isOdometerModeEnabled.first()
                        )
                        if (!done) {
                            AppLogger.log("NotificationReceiver", "Trip $tripId waits for an older trip of its vehicle.")
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, R.string.review_approve_older_trip_first, Toast.LENGTH_LONG).show()
                            }
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_DECLINE_TRIP -> {
                AppLogger.log("NotificationReceiver", "Declining trip: $tripId")
                application.applicationScope.launch(Dispatchers.IO) {
                    val trip = repository.getTripById(tripId)
                    trip?.let {
                        repository.deleteTrip(it)
                        TripNotificationManager.cancelTripNotification(context, tripId)
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_ACCEPT_TRIP = "ch.opum.tricktrack.ACTION_ACCEPT_TRIP"
        const val ACTION_DECLINE_TRIP = "ch.opum.tricktrack.ACTION_DECLINE_TRIP"
    }
}
