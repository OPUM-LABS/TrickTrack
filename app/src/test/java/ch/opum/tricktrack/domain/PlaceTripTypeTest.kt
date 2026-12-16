package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.place.SavedPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceTripTypeTest {

    // Zürich HB and Winterthur, about 20 km apart; a second place 60 m from the office.
    private val home = SavedPlace(1, "Home", "", 47.3779, 8.5403, TripRules.TYPE_PERSONAL)
    private val office = SavedPlace(2, "Office", "", 47.5000, 8.7240, TripRules.TYPE_BUSINESS)
    private val cafe = SavedPlace(3, "Café", "", 47.5005, 8.7243, null)
    private val customer = SavedPlace(4, "Customer", "", 47.0502, 8.3093, TripRules.TYPE_BUSINESS)
    private val radius = 100

    private fun type(start: SavedPlace?, end: SavedPlace?, places: List<SavedPlace>) = TripRules.placeTripType(
        start?.latitude, start?.longitude, end?.latitude, end?.longitude, places, radius
    )

    @Test
    fun oneTypedEnd_decides() {
        assertEquals(TripRules.TYPE_BUSINESS, type(null, office, listOf(office)))
        assertEquals(TripRules.TYPE_PERSONAL, type(home, null, listOf(home)))
    }

    @Test
    fun bothEndsSameType_decide() {
        assertEquals(TripRules.TYPE_BUSINESS, type(office, customer, listOf(office, customer)))
    }

    @Test
    fun endsWithDifferentTypes_leaveItToTheSchedule() {
        assertNull(type(home, office, listOf(home, office)))
    }

    @Test
    fun placesWithoutType_andFarPlaces_dontDecide() {
        assertNull(type(null, null, listOf(home, office)))
        val farAway = SavedPlace(5, "Far", "", 46.0, 7.0, TripRules.TYPE_BUSINESS)
        assertNull(type(home.copy(tripType = null), null, listOf(farAway, home.copy(tripType = null))))
    }

    @Test
    fun nearestPlaceWins() {
        // The trip ends at the café (no type); the office 60 m away is not the nearest, so it doesn't decide.
        assertNull(type(null, cafe, listOf(office, cafe)))
        assertEquals(TripRules.TYPE_BUSINESS, type(null, office, listOf(office, cafe)))
    }

    @Test
    fun unknownTypeText_isIgnored() {
        assertNull(type(null, office.copy(tripType = "Other"), listOf(office.copy(tripType = "Other"))))
    }
}
