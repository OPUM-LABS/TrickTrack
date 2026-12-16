package ch.opum.tricktrack

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import ch.opum.tricktrack.domain.TripRules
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
            // ACTION_ACCEPT_TRIP: the old Accept button, still on notifications shown before an update.
            ACTION_ACCEPT_TRIP, ACTION_ACCEPT_BUSINESS, ACTION_ACCEPT_PERSONAL -> {
                val chosenType = when (intent.action) {
                    ACTION_ACCEPT_BUSINESS -> TripRules.TYPE_BUSINESS
                    ACTION_ACCEPT_PERSONAL -> TripRules.TYPE_PERSONAL
                    else -> null
                }
                AppLogger.log("NotificationReceiver", "Accepting trip: $tripId as ${chosenType ?: "its own type"}")
                val pendingResult = goAsync()
                application.applicationScope.launch(Dispatchers.IO) {
                    try {
                        // Same rules as approving in Review: odometer chain, older trips of the vehicle first.
                        val prefs = application.userPreferencesRepository
                        val done = application.tripActions.approveFromNotification(
                            tripId, chosenType, prefs.defaultIsBusiness.first(), prefs.isOdometerModeEnabled.first()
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
                val pendingResult = goAsync()
                application.applicationScope.launch(Dispatchers.IO) {
                    try {
                        val trip = repository.getTripById(tripId)
                        if (trip == null || trip.isConfirmed) {
                            // Already handled in the app: only the notification is left.
                            TripNotificationManager.cancelTripNotification(context, tripId)
                        } else {
                            DeclinedTrips.save(context, trip)
                            application.tripActions.delete(trip)
                            TripNotificationManager.sendTripDeclinedNotification(context, trip)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_UNDO_DECLINE -> {
                AppLogger.log("NotificationReceiver", "Undoing decline of trip: $tripId")
                val pendingResult = goAsync()
                application.applicationScope.launch(Dispatchers.IO) {
                    try {
                        val trip = DeclinedTrips.take(context, tripId)
                        if (trip != null && repository.getTripById(tripId) == null) {
                            repository.insert(trip)
                            val unit = application.userPreferencesRepository.distanceUnit.first()
                            TripNotificationManager.sendTripReviewNotification(context, trip, unit, silent = true)
                        } else {
                            TripNotificationManager.cancelTripNotification(context, tripId)
                        }
                    } catch (e: Exception) {
                        AppLogger.log("NotificationReceiver", "Undo failed: ${e.javaClass.simpleName}")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_ACCEPT_TRIP = "ch.opum.tricktrack.ACTION_ACCEPT_TRIP"
        const val ACTION_ACCEPT_BUSINESS = "ch.opum.tricktrack.ACTION_ACCEPT_BUSINESS"
        const val ACTION_ACCEPT_PERSONAL = "ch.opum.tricktrack.ACTION_ACCEPT_PERSONAL"
        const val ACTION_DECLINE_TRIP = "ch.opum.tricktrack.ACTION_DECLINE_TRIP"
        const val ACTION_UNDO_DECLINE = "ch.opum.tricktrack.ACTION_UNDO_DECLINE"
    }
}
