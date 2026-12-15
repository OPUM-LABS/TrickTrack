package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.DaySchedule
import ch.opum.tricktrack.data.ScheduleSettings
import ch.opum.tricktrack.data.ScheduleTypeTarget
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.ui.FilterState
import ch.opum.tricktrack.ui.MergeValidationResult
import ch.opum.tricktrack.ui.TripType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.util.Calendar

class TripRulesTest {

    private fun withVehicle(vararg ids: Long) = ids.map { TripWithVehicle(testTrip(it), null) }

    private val day = 24 * 60 * 60 * 1_000L

    // --- Filter and grouping

    @Test
    fun filter_matchesKeywordTypeAndHidesPendingTrips() {
        val trips = listOf(
            TripWithVehicle(testTrip(1, startLoc = "Zürich"), null),
            TripWithVehicle(testTrip(2, startLoc = "Bern", type = TripRules.TYPE_PERSONAL), null),
            TripWithVehicle(testTrip(3, startLoc = "zürich HB"), null),
        )
        val result = TripRules.filter(trips, FilterState(type = TripType.BUSINESS, keyword = "ZÜRICH"), hiddenIds = setOf(3))
        assertEquals(listOf(1L), result.map { it.trip.id })
    }

    @Test
    fun filter_byVehicleSkipsTripsWithoutVehicle() {
        val trips = listOf(
            TripWithVehicle(testTrip(1, vehicleId = 7), null),
            TripWithVehicle(testTrip(2, vehicleId = null), null),
        )
        assertEquals(listOf(1L), TripRules.filter(trips, FilterState(vehicleIds = setOf(7))).map { it.trip.id })
    }

    @Test
    fun groupByDay_newestDayFirstAndSumsDistance() {
        val dayOne = TripRules.startOfDay(java.util.Date(10 * day))
        val trips = listOf(
            TripWithVehicle(testTrip(1, time = dayOne + 1_000, distance = 5.0), null),
            TripWithVehicle(testTrip(2, time = dayOne + 2_000, distance = 7.0), null),
            TripWithVehicle(testTrip(3, time = dayOne + day + 1_000, distance = 1.0), null),
        )
        val groups = TripRules.groupByDay(trips, isOdometerMode = false, newestFirstWithinDay = true)
        assertEquals(2, groups.size)
        assertEquals(listOf(3L), groups[0].trips.map { it.trip.id })
        assertEquals(listOf(2L, 1L), groups[1].trips.map { it.trip.id })
        assertEquals(12.0, groups[1].totalDistance, 0.001)
    }

    // --- Odometer chain (bug fix: it used to read the filtered list)

    @Test
    fun previousConfirmedTrip_isTheLatestEarlierTripOfTheSameVehicle() {
        val all = listOf(
            testTrip(1, time = 1_000),
            testTrip(2, time = 2_000, vehicleId = 2),
            testTrip(3, time = 3_000),
            testTrip(4, time = 5_000),
        )
        val previous = TripRules.previousConfirmedTrip(all, trip = null, vehicleId = 1, tripDate = java.util.Date(4_000))
        assertEquals(3L, previous?.id)
    }

    @Test
    fun startOdometer_followsThePreviousTripEvenWhenAFilterHidesIt() {
        // The list passed in is every confirmed trip; a filter (e.g. "Personal only") must not break the chain.
        val all = listOf(
            testTrip(1, time = 1_000, type = TripRules.TYPE_BUSINESS, endOdometer = 50_100.0),
            testTrip(2, time = 2_000, type = TripRules.TYPE_PERSONAL, endOdometer = 50_000.0),
        )
        val vehicles = listOf(VehicleEntity(id = 1, licensePlate = "ZH 1", carModel = null, currentOdometer = 49_000.0))
        val start = TripRules.startOdometerForTrip(all, vehicles, trip = null, vehicleId = 1, tripDate = java.util.Date(3_000))
        assertEquals(50_000.0, start ?: -1.0, 0.001)
    }

    @Test
    fun startOdometer_usesOwnStartThenVehicleReading() {
        val vehicles = listOf(VehicleEntity(id = 1, licensePlate = "ZH 1", carModel = null, currentOdometer = 49_000.0))
        val own = testTrip(5, startOdometer = 48_000.0)
        assertEquals(48_000.0, TripRules.startOdometerForTrip(emptyList(), vehicles, own, 1, own.date) ?: -1.0, 0.001)
        assertEquals(49_000.0, TripRules.startOdometerForTrip(emptyList(), vehicles, null, 1, own.date) ?: -1.0, 0.001)
        assertNull(TripRules.startOdometerForTrip(emptyList(), vehicles, null, null, own.date))
    }

    // --- Merge

    @Test
    fun validateMerge_needsTwoTripsOfOneVehicle() {
        assertEquals(MergeValidationResult.TooFewTrips, TripRules.validateMerge(listOf(testTrip(1)), emptyList()))
        val a = testTrip(1, vehicleId = 1)
        val b = testTrip(2, vehicleId = 2)
        assertEquals(MergeValidationResult.DifferentVehicles, TripRules.validateMerge(listOf(a, b), listOf(a, b)))
    }

    @Test
    fun validateMerge_rejectsAGapEvenWhenTheFilterHidesTheTripInBetween() {
        val all = listOf(testTrip(1), testTrip(2, type = TripRules.TYPE_PERSONAL), testTrip(3))
        assertEquals(MergeValidationResult.NotConsecutive, TripRules.validateMerge(listOf(all[0], all[2]), all))
        assertEquals(MergeValidationResult.Valid, TripRules.validateMerge(listOf(all[0], all[1]), all))
    }

    @Test
    fun buildMergedTrip_spansFirstStartToLastEnd() {
        val first = testTrip(1, time = 1_000, startOdometer = 100.0, endOdometer = 110.0, distance = 10.0)
        val second = testTrip(2, time = 2_000, startOdometer = 110.0, endOdometer = 125.0, distance = 15.0)
        val merged = TripRules.buildMergedTrip(listOf(second, first), TripRules.TYPE_PERSONAL, " ", isOdometerMode = true)
        assertEquals("Start 1", merged.startLoc)
        assertEquals("End 2", merged.endLoc)
        assertEquals(25.0, merged.distance, 0.001)
        assertEquals(100.0, merged.startOdometer ?: -1.0, 0.001)
        assertEquals(TripRules.TYPE_PERSONAL, merged.type)
        assertNull(merged.description)
    }

    // --- Approve (bug fix: "Accept all" must skip trips just discarded)

    @Test
    fun tripsToApprove_skipsDiscardedTripsAndStartsWithTheOldest() {
        val unconfirmed = listOf(
            TripWithVehicle(testTrip(3, time = 3_000, isConfirmed = false), null),
            TripWithVehicle(testTrip(1, time = 1_000, isConfirmed = false), null),
            TripWithVehicle(testTrip(2, time = 2_000, isConfirmed = false), null),
        )
        assertEquals(listOf(1L, 3L), TripRules.tripsToApprove(unconfirmed, skipIds = setOf(2)).map { it.id })
    }

    @Test
    fun approveWithDefaults_setsDefaultTypeAndChainsOdometer() {
        val untyped = testTrip(1, type = "", distance = 25.0, isConfirmed = false)
        val approved = TripRules.approveWithDefaults(untyped, defaultIsBusiness = true, isOdometerMode = true, vehicleOdometer = 50_000.0)
        assertTrue(approved.isConfirmed)
        assertEquals(TripRules.TYPE_BUSINESS, approved.type)
        assertEquals(50_000.0, approved.startOdometer ?: -1.0, 0.001)
        assertEquals(50_025.0, approved.endOdometer ?: -1.0, 0.001)

        val typed = testTrip(2, type = TripRules.TYPE_PERSONAL, isConfirmed = false)
        val kept = TripRules.approveWithDefaults(typed, defaultIsBusiness = true, isOdometerMode = false, vehicleOdometer = 1.0)
        assertEquals(TripRules.TYPE_PERSONAL, kept.type)
        assertNull(kept.endOdometer)
    }

    @Test
    fun approve_takesDistanceFromOdometer() {
        val approved = TripRules.approve(testTrip(1, distance = 9.0), TripType.PERSONAL, "Visit", endOdometer = 1_012.0, vehicleOdometer = 1_000.0)
        assertEquals(12.0, approved.distance, 0.001)
        assertEquals(9.0, approved.gpsDistance ?: -1.0, 0.001)
        assertEquals(TripRules.TYPE_PERSONAL, approved.type)
    }

    // --- Schedule

    private fun at(dayOfWeek: Int, hour: Int, minute: Int = 0): Calendar = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_WEEK, dayOfWeek)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
    }

    private val weekdays = DayOfWeek.entries.associateWith { DaySchedule(it.value <= 5, 22, 0, 6, 0) }

    @Test
    fun activeScheduleTarget_insideAndOutsideTheWindow() {
        val settings = ScheduleSettings(dailySchedules = weekdays, outsideTarget = ScheduleTypeTarget.PERSONAL)
        assertEquals(ScheduleTypeTarget.BUSINESS, TripRules.activeScheduleTarget(true, settings, at(Calendar.MONDAY, 9)))
        assertEquals(ScheduleTypeTarget.PERSONAL, TripRules.activeScheduleTarget(true, settings, at(Calendar.MONDAY, 18)))
        assertEquals(ScheduleTypeTarget.PERSONAL, TripRules.activeScheduleTarget(true, settings, at(Calendar.SATURDAY, 9)))
        assertEquals(ScheduleTypeTarget.NONE, TripRules.activeScheduleTarget(false, settings, at(Calendar.MONDAY, 9)))
    }

    @Test
    fun activeScheduleTarget_overnightWindowPerDay() {
        val settings = ScheduleSettings(isCustomizeIndividualDays = true, dailySchedules = weekdays)
        assertEquals(ScheduleTypeTarget.BUSINESS, TripRules.activeScheduleTarget(true, settings, at(Calendar.TUESDAY, 23)))
        assertEquals(ScheduleTypeTarget.BUSINESS, TripRules.activeScheduleTarget(true, settings, at(Calendar.TUESDAY, 5)))
        assertEquals(ScheduleTypeTarget.NONE, TripRules.activeScheduleTarget(true, settings, at(Calendar.TUESDAY, 12)))
    }
}
