package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.DaySchedule
import ch.opum.tricktrack.data.ScheduleSettings
import ch.opum.tricktrack.data.ScheduleTypeTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.util.Calendar

class ScheduleWindowTest {

    private val weekdays = DayOfWeek.entries.associateWith { DaySchedule(it.value <= 5, 8, 0, 17, 0) }
    private val settings = ScheduleSettings(
        globalStartHour = 8, globalStartMinute = 0, globalEndHour = 17, globalEndMinute = 0,
        dailySchedules = weekdays, insideTarget = ScheduleTypeTarget.BUSINESS, outsideTarget = ScheduleTypeTarget.NONE,
    )

    // 2026-12-16 is a Wednesday.
    private fun at(day: Int, h: Int, m: Int): Calendar = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, day, h, m)
    }

    private fun assertAt(expected: Calendar, actual: Calendar?) =
        assertEquals(expected.time, actual?.time)

    @Test
    fun beforeTheStartTheNextChangeIsTheStart() {
        assertAt(at(16, 8, 0), TripRules.nextTrackingWindowChange(settings, at(16, 6, 30)))
    }

    @Test
    fun duringTheDayTheNextChangeIsAMinuteAfterTheEnd() {
        assertAt(at(16, 17, 1), TripRules.nextTrackingWindowChange(settings, at(16, 9, 0)))
    }

    @Test
    fun fridayEveningWaitsForMonday() {
        assertAt(at(21, 8, 0), TripRules.nextTrackingWindowChange(settings, at(18, 18, 0)))
    }

    @Test
    fun aScheduleThatAlwaysTracksNeverChanges() {
        val always = settings.copy(outsideTarget = ScheduleTypeTarget.PERSONAL)
        assertNull(TripRules.nextTrackingWindowChange(always, at(16, 9, 0)))
    }

    @Test
    fun overnightWindowEndsTheNextMorning() {
        val night = settings.copy(
            globalStartHour = 22, globalEndHour = 2,
            dailySchedules = DayOfWeek.entries.associateWith { DaySchedule(true, 22, 0, 2, 0) },
        )
        assertAt(at(17, 2, 1), TripRules.nextTrackingWindowChange(night, at(16, 23, 0)))
    }
}
