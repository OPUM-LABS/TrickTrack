package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.ui.TripType
import ch.opum.tricktrack.util.OdometerInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Odometer mode: readings in the input fields, where a trip starts in the chain, and moving trips between vehicles. */
class OdometerChainTest {

    private fun vehicle(id: Int, reading: Double) = VehicleEntity(id = id, licensePlate = "ZH $id", carModel = null, currentOdometer = reading)

    private fun confirmed(id: Long, vehicleId: Int, start: Double, end: Double) =
        testTrip(id, vehicleId = vehicleId, distance = end - start, startOdometer = start, endOdometer = end)

    // Input fields

    @Test
    fun format_showsOneDecimalOnlyWhenThereIsOne() {
        assertEquals("1014", OdometerInput.format(1_014.0, DistanceUnit.KM))
        assertEquals("1013.8", OdometerInput.format(1_013.8, DistanceUnit.KM))
        assertEquals("1013.8", OdometerInput.format(1_013.8000001, DistanceUnit.KM))
    }

    @Test
    fun resolve_keepsTheExactReadingWhileTheTextIsUnchanged() {
        val exact = 1_013.83
        val shown = OdometerInput.format(exact, DistanceUnit.KM)
        assertEquals(exact, OdometerInput.resolve(shown, exact, DistanceUnit.KM) ?: -1.0, 0.0)
        assertEquals(exact, OdometerInput.resolve(shown.replace('.', ','), exact, DistanceUnit.KM) ?: -1.0, 0.0)
    }

    @Test
    fun resolve_readsTheTextOnceEdited() {
        assertEquals(1_020.5, OdometerInput.resolve("1020,5", 1_013.83, DistanceUnit.KM) ?: -1.0, 1e-9)
        assertNull(OdometerInput.resolve("", 1_013.83, DistanceUnit.KM))
    }

    @Test
    fun isValidInput_acceptsOneDecimalWithPointOrComma() {
        listOf("", "1", "1013", "1013.", "1013.8", "1013,8", "12345678").forEach { assertTrue(it, OdometerInput.isValidInput(it)) }
        listOf("1013.85", "1.2.3", ".5", "12a", "-3", "123456789").forEach { assertFalse(it, OdometerInput.isValidInput(it)) }
    }

    // Where a trip starts

    @Test
    fun chainStart_isThePreviousTripsEnd() {
        val trips = listOf(confirmed(1, 1, 1_000.0, 1_013.8))
        val newTrip = testTrip(5, isConfirmed = false)
        assertEquals(1_013.8, TripRules.chainStartOdometer(trips, listOf(vehicle(1, 1_013.8)), newTrip, 1, newTrip.date) ?: -1.0, 0.0)
    }

    @Test
    fun chainStart_newestNewTripStartsAtAVehicleReadingSetHigher() {
        // Driven 50 km without odometer mode; the user entered the real reading when turning it on.
        val trips = listOf(confirmed(1, 1, 1_000.0, 1_010.0))
        val newTrip = testTrip(5, isConfirmed = false)
        assertEquals(1_060.0, TripRules.chainStartOdometer(trips, listOf(vehicle(1, 1_060.0)), newTrip, 1, newTrip.date) ?: -1.0, 0.0)
    }

    @Test
    fun chainStart_olderTripIgnoresTheVehicleReading() {
        val trips = listOf(confirmed(1, 1, 1_000.0, 1_010.0), confirmed(9, 1, 1_060.0, 1_070.0))
        val between = testTrip(5, isConfirmed = false)
        assertEquals(1_010.0, TripRules.chainStartOdometer(trips, listOf(vehicle(1, 1_070.0)), between, 1, between.date) ?: -1.0, 0.0)
    }

    @Test
    fun chainStart_savedNewestTripIgnoresItsOwnEndAsVehicleReading() {
        val trips = listOf(confirmed(1, 1, 1_000.0, 1_010.0), confirmed(2, 1, 1_010.0, 1_025.0))
        assertEquals(1_010.0, TripRules.chainStartOdometer(trips, listOf(vehicle(1, 1_025.0)), trips[1], 1, trips[1].date) ?: -1.0, 0.0)
    }

    @Test
    fun chainStart_withoutTripsIsTheVehicleReading() {
        val newTrip = testTrip(5, isConfirmed = false)
        assertEquals(500.0, TripRules.chainStartOdometer(emptyList(), listOf(vehicle(1, 500.0)), newTrip, 1, newTrip.date) ?: -1.0, 0.0)
    }

    // Review: approving one trip

    @Test
    fun approve_startsAtTheChainStartNotTheVehicleReading() {
        val approved = TripRules.approve(testTrip(5, isConfirmed = false), TripType.BUSINESS, null, endOdometer = 1_030.0, startOdometer = 1_010.0)
        assertEquals(1_010.0, approved.startOdometer ?: -1.0, 0.0)
        assertEquals(20.0, approved.distance, 1e-9)
    }

    @Test
    fun olderPendingTrip_blocksOnlyTheSameVehicle() {
        val older = testTrip(1, vehicleId = 1, isConfirmed = false)
        val newer = testTrip(2, vehicleId = 1, isConfirmed = false)
        val otherCar = testTrip(3, vehicleId = 2, isConfirmed = false)
        val waiting = listOf(older, newer, otherCar)
        assertTrue(TripRules.hasOlderPendingTrip(waiting, newer, 1))
        assertFalse(TripRules.hasOlderPendingTrip(waiting, older, 1))
        assertFalse(TripRules.hasOlderPendingTrip(waiting, otherCar, 2))
        assertFalse(TripRules.hasOlderPendingTrip(waiting, newer, null))
    }

    // Vehicle reading after a save

    @Test
    fun vehicleReading_followsTheChain() {
        assertEquals(1_030.0, TripRules.vehicleOdometerAfterChange(1_025.0, 1_025.0, 1_030.0), 0.0)
        assertEquals(1_020.0, TripRules.vehicleOdometerAfterChange(1_025.0, 1_025.0, 1_020.0), 0.0)
    }

    @Test
    fun vehicleReading_setAboveTheChainIsKeptUntilTripsPassIt() {
        assertEquals(1_060.0, TripRules.vehicleOdometerAfterChange(1_060.0, 1_010.0, 1_012.0), 0.0)
        assertEquals(1_075.0, TripRules.vehicleOdometerAfterChange(1_060.0, 1_010.0, 1_075.0), 0.0)
    }

    // Moving a trip to another vehicle

    @Test
    fun rechain_keepsTheDistanceAndJoinsTheNewChain() {
        val moved = confirmed(5, 1, 1_000.0, 1_012.5)
        val car2 = listOf(confirmed(1, 2, 80_000.0, 80_040.0), moved.copy(vehicleId = 2))
        val result = TripRules.rechainToVehicle(moved, 2, car2, listOf(vehicle(1, 1_012.5), vehicle(2, 80_040.0)))
        assertEquals(2, result?.vehicleId)
        assertEquals(80_040.0, result?.startOdometer ?: -1.0, 0.0)
        assertEquals(80_052.5, result?.endOdometer ?: -1.0, 1e-9)
        assertEquals(12.5, result?.distance ?: -1.0, 1e-9)
    }

    @Test
    fun rechain_skipsTripsWithoutReadingsOrSameVehicle() {
        val vehicles = listOf(vehicle(1, 0.0), vehicle(2, 0.0))
        assertNull(TripRules.rechainToVehicle(testTrip(5, vehicleId = 1), 2, emptyList(), vehicles))
        assertNull(TripRules.rechainToVehicle(confirmed(5, 1, 10.0, 20.0), 1, emptyList(), vehicles))
        assertNull(TripRules.rechainToVehicle(confirmed(5, 1, 10.0, 20.0), null, emptyList(), vehicles))
    }
}
