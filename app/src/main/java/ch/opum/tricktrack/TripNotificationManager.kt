package ch.opum.tricktrack

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.Keep
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.logging.AppLogger
import ch.opum.tricktrack.util.DistanceFormatter
import com.google.gson.Gson

/** All notification IDs of the app in one place, so they can't collide. */
object NotificationIds {
    const val TRACKING = 1
    const val STILL_DRIVING = 2
    const val BACKUP = 1001

    /** Trip review notifications get their own range: the trip's id alone would hit the ones above. */
    private const val TRIP_REVIEW_BASE = 1_000_000_000L

    fun tripReview(tripId: Long): Int = (TRIP_REVIEW_BASE + tripId % TRIP_REVIEW_BASE).toInt()
}

object TripNotificationManager {

    private const val CHANNEL_ID = "trip_review_channel"
    private const val UNDO_TIMEOUT_MS = 30_000L

    /** Creates the channel for trip review notifications. Called whenever the service starts (names follow the language). */
    fun createNotificationChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_description)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Opens the app on the Review tab, in the running app if there is one (not a restart). */
    private fun openReviewIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("NAVIGATE_TO_REVIEW", true)
        }
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun receiverIntent(context: Context, action: String, tripId: Long): PendingIntent {
        val intent = Intent(context, NotificationReceiver::class.java).apply {
            this.action = action
            putExtra("trip_id", tripId)
        }
        return PendingIntent.getBroadcast(
            context, NotificationIds.tripReview(tripId), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Tells the user that [trip] is ready for review, with Accept and Decline. [silent]: no sound, e.g. when a
     * declined trip comes back by Undo.
     */
    fun sendTripReviewNotification(context: Context, trip: Trip, distanceUnit: DistanceUnit, silent: Boolean = false) {
        if (!canNotify(context)) return

        val formattedDistance = DistanceFormatter.formatShort(trip.distance, distanceUnit)
        val contentText = context.getString(R.string.notification_content_text, trip.startLoc, trip.endLoc, formattedDistance)

        // The emoji give the two buttons a visual cue: action buttons show no icons since Android 7.
        val acceptTitle = "✅  ${context.getString(R.string.button_accept)}"
        val declineTitle = "❌  ${context.getString(R.string.button_decline)}"
        val acceptAction = NotificationCompat.Action.Builder(
            0, acceptTitle, receiverIntent(context, NotificationReceiver.ACTION_ACCEPT_TRIP, trip.id)
        ).build()
        val declineAction = NotificationCompat.Action.Builder(
            0, declineTitle, receiverIntent(context, NotificationReceiver.ACTION_DECLINE_TRIP, trip.id)
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_DELETE).build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.tricktrack_outline)
            .setContentTitle(context.getString(R.string.notification_title))
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openReviewIntent(context))
            .setAutoCancel(true)
            .setSilent(silent)
            // Same order as the Review page: Decline left, Accept right.
            .addAction(declineAction)
            .addAction(acceptAction)

        val notificationId = NotificationIds.tripReview(trip.id)
        AppLogger.log("TripNotificationManager", "Showing review notification for trip ID: ${trip.id}")
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // The permission was revoked between the check and the call.
        }
    }

    /** After Decline: the trip is deleted; this replaces its notification with "Trip deleted" and Undo for a while. */
    fun sendTripDeclinedNotification(context: Context, trip: Trip) {
        if (!canNotify(context)) return
        val text = context.getString(R.string.notification_content_route, trip.startLoc, trip.endLoc)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.tricktrack_outline)
            .setContentTitle(context.getString(R.string.notification_trip_declined_title))
            .setContentText(text)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(UNDO_TIMEOUT_MS)
            .addAction(
                0, context.getString(R.string.notification_action_undo),
                receiverIntent(context, NotificationReceiver.ACTION_UNDO_DECLINE, trip.id)
            )
        try {
            NotificationManagerCompat.from(context).notify(NotificationIds.tripReview(trip.id), builder.build())
        } catch (_: SecurityException) {
            // The permission was revoked between the check and the call.
        }
    }

    /** Removes the review notification of trip [tripId]. */
    fun cancelTripNotification(context: Context, tripId: Long) {
        AppLogger.log("TripNotificationManager", "Cancelling review notification for trip ID: $tripId")
        NotificationManagerCompat.from(context).cancel(NotificationIds.tripReview(tripId))
    }
}

/**
 * Trips deleted by Decline in a notification, kept for a while so Undo can bring them back. Stored in a private
 * preferences file, not in the notification itself: a trip with a long route would be too large for it.
 */
object DeclinedTrips {
    private const val PREFS = "declined_trips"
    private const val KEEP_MS = 60 * 60 * 1000L
    private val gson = Gson()

    @Keep
    private class Entry(val savedAt: Long, val trip: Trip)

    fun save(context: Context, trip: Trip) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        prefs.edit {
            // Forget the ones whose Undo is long gone.
            prefs.all.forEach { (key, value) ->
                val savedAt = runCatching { gson.fromJson(value as String, Entry::class.java).savedAt }.getOrDefault(0L)
                if (now - savedAt > KEEP_MS) remove(key)
            }
            putString(trip.id.toString(), gson.toJson(Entry(now, trip)))
        }
    }

    /** The declined trip [tripId], removed from the store; null if it is no longer there. */
    fun take(context: Context, tripId: Long): Trip? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = prefs.getString(tripId.toString(), null) ?: return null
        prefs.edit { remove(tripId.toString()) }
        return runCatching { gson.fromJson(json, Entry::class.java).trip }.getOrNull()
    }
}
