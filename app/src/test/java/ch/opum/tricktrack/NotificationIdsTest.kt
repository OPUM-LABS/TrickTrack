package ch.opum.tricktrack

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIdsTest {

    private val fixed = listOf(
        NotificationIds.TRACKING, NotificationIds.STILL_DRIVING, NotificationIds.TRIP_REVIEW_SUMMARY, NotificationIds.BACKUP
    )

    @Test
    fun tripReviewIdsNeverHitTheFixedOnes() {
        // Trips 1, 2 and 1001 used to replace the tracking, "Still driving?" and backup notifications.
        for (tripId in listOf(1L, 2L, 1001L, 123_456L, Int.MAX_VALUE.toLong(), Long.MAX_VALUE)) {
            val id = NotificationIds.tripReview(tripId)
            assertTrue("trip $tripId", id !in fixed)
            assertTrue("trip $tripId", id > 0)
        }
    }

    @Test
    fun tripsGetTheirOwnId() {
        assertNotEquals(NotificationIds.tripReview(1), NotificationIds.tripReview(2))
    }
}
