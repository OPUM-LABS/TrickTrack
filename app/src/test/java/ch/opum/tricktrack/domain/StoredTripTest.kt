package ch.opum.tricktrack.domain

import ch.opum.tricktrack.ui.MergeValidationResult
import org.junit.Assert.assertEquals
import org.junit.Test

/** Editing a trip that the list shows with favourite names must not store those names as its addresses. */
class StoredTripTest {

    private val stored = testTrip(1, startLoc = "Bahnhofstrasse 1, Zürich", endLoc = "Seestrasse 5, Thalwil")
    private val shown = stored.copy(startLoc = "Office", endLoc = "Home")

    @Test
    fun unchangedAddressesKeepTheStoredOnes() {
        val edited = shown.copy(description = "Client visit")
        val result = TripRules.keepStoredAddresses(edited, shown, stored)
        assertEquals("Bahnhofstrasse 1, Zürich", result.startLoc)
        assertEquals("Seestrasse 5, Thalwil", result.endLoc)
        assertEquals("Client visit", result.description)
    }

    @Test
    fun aTypedAddressIsTakenAsTyped() {
        val edited = shown.copy(endLoc = "Hauptstrasse 9, Horgen")
        val result = TripRules.keepStoredAddresses(edited, shown, stored)
        assertEquals("Bahnhofstrasse 1, Zürich", result.startLoc)
        assertEquals("Hauptstrasse 9, Horgen", result.endLoc)
    }

    @Test
    fun aTripPendingDeletionNoLongerBlocksAMerge() {
        val trips = listOf(testTrip(1), testTrip(2), testTrip(3))
        val selected = listOf(trips[0], trips[2])
        assertEquals(MergeValidationResult.NotConsecutive, TripRules.validateMerge(selected, trips))
        assertEquals(MergeValidationResult.Valid, TripRules.validateMerge(selected, trips.filter { it.id != 2L }))
    }
}
