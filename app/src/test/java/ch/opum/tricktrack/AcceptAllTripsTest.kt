package ch.opum.tricktrack

import ch.opum.tricktrack.data.Trip
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.domain.TripRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/** "Accept all" in Review, through the same rules [ch.opum.tricktrack.domain.TripActions.approveAll] uses. */
class AcceptAllTripsTest {

    private fun reviewTrip(id: Long, time: Long, distance: Double, type: String, vehicleId: Int? = null) = Trip(
        id = id,
        startLoc = "Start $id",
        endLoc = "End $id",
        distance = distance,
        type = type,
        description = null,
        date = Date(time),
        isConfirmed = false,
        vehicleId = vehicleId
    )

    /** Approves like approveAll: oldest first, each trip starting at the vehicle reading the previous one left. */
    private fun approveAll(trips: List<Trip>, skipIds: Set<Long>, startOdometer: Double?, defaultIsBusiness: Boolean): List<Trip> {
        var vehicleOdometer = startOdometer
        return TripRules.tripsToApprove(trips.map { TripWithVehicle(it, null) }, skipIds).map { trip ->
            TripRules.approveWithDefaults(trip, defaultIsBusiness, isOdometerMode = startOdometer != null, vehicleOdometer = vehicleOdometer)
                .also { vehicleOdometer = it.endOdometer ?: vehicleOdometer }
        }
    }

    @Test
    fun testBatchApproval_confirmsAllTripsAndAppliesDefaultType() {
        val approved = approveAll(
            listOf(reviewTrip(1, 1_000, 15.0, ""), reviewTrip(2, 2_000, 25.0, "Personal")),
            skipIds = emptySet(), startOdometer = null, defaultIsBusiness = true
        )
        assertTrue("All trips should now be confirmed", approved.all { it.isConfirmed })
        assertEquals("Business", approved[0].type)
        assertEquals("Personal", approved[1].type)
    }

    @Test
    fun testBatchApproval_chainsOdometerChronologically() {
        val approved = approveAll(
            listOf(reviewTrip(2, 2_000, 55.0, "Business", 1), reviewTrip(1, 1_000, 25.0, "Business", 1)),
            skipIds = emptySet(), startOdometer = 50_000.0, defaultIsBusiness = true
        )
        assertEquals(listOf(1L, 2L), approved.map { it.id })
        assertEquals(50_000.0, approved[0].startOdometer ?: -1.0, 0.001)
        assertEquals(50_025.0, approved[0].endOdometer ?: -1.0, 0.001)
        assertEquals(50_025.0, approved[1].startOdometer ?: -1.0, 0.001)
        assertEquals(50_080.0, approved[1].endOdometer ?: -1.0, 0.001)
    }

    @Test
    fun testBatchApproval_excludesPendingDiscards() {
        val approved = approveAll(
            listOf(reviewTrip(1, 1_000, 10.0, "Business"), reviewTrip(2, 2_000, 20.0, "Business"), reviewTrip(3, 3_000, 30.0, "Business")),
            skipIds = setOf(2L), startOdometer = null, defaultIsBusiness = true
        )
        assertEquals(listOf(1L, 3L), approved.map { it.id })
    }
}
