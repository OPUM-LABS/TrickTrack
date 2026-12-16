package ch.opum.tricktrack.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TripDateTest {

    private fun local(zone: String, y: Int, m: Int, d: Int, h: Int, min: Int, s: Int = 0): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone(zone)).apply {
            clear()
            set(y, m, d, h, min, s)
        }

    @Test
    fun pickingTheSameDayKeepsTheTimes() {
        val start = local("Europe/Zurich", 2026, Calendar.DECEMBER, 16, 9, 43)
        val picked = TripRules.onPickedDate(start, TripRules.utcMidnightOf(start))
        assertEquals(start.timeInMillis, picked.timeInMillis)
    }

    @Test
    fun pickingAnotherDayMovesOnlyTheDay() {
        val start = local("America/New_York", 2026, Calendar.DECEMBER, 16, 21, 30)
        val utcDec3 = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, Calendar.DECEMBER, 3) }
        val picked = TripRules.onPickedDate(start, utcDec3.timeInMillis)
        assertEquals(3, picked[Calendar.DAY_OF_MONTH])
        assertEquals(21, picked[Calendar.HOUR_OF_DAY])
        assertEquals(30, picked[Calendar.MINUTE])
    }

    @Test
    fun pickerShowsTheLocalDayJustAfterMidnight() {
        // 00:30 in Zurich is 23:30 UTC the day before; the picker must still show the 16th.
        val start = local("Europe/Zurich", 2026, Calendar.DECEMBER, 16, 0, 30)
        val shown = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = TripRules.utcMidnightOf(start) }
        assertEquals(16, shown[Calendar.DAY_OF_MONTH])
    }

    @Test
    fun endBeforeTheStartTimeIsTheNextDay() {
        val start = local("Europe/Zurich", 2026, Calendar.DECEMBER, 16, 23, 40)
        val end = TripRules.endAt(start, 0, 20)
        assertEquals(17, end[Calendar.DAY_OF_MONTH])
        assertEquals(40 * 60_000L, end.timeInMillis - start.timeInMillis)
    }

    @Test
    fun endInTheSameMinuteAsTheStartStaysOnThatDay() {
        val start = local("Europe/Zurich", 2026, Calendar.DECEMBER, 16, 9, 43, 30)
        val end = TripRules.endAt(start, 9, 43)
        assertEquals(16, end[Calendar.DAY_OF_MONTH])
    }

    @Test
    fun filterCoversTheWholeLocalDay() {
        val saved = TimeZone.getDefault()
        try {
            for (zone in listOf("Europe/Zurich", "America/Los_Angeles", "Asia/Tokyo")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val pickedDec16 = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, Calendar.DECEMBER, 16) }.timeInMillis
                val from = Calendar.getInstance().apply { timeInMillis = TripRules.localStartOfDay(pickedDec16) }
                val to = Calendar.getInstance().apply { timeInMillis = TripRules.localEndOfDay(pickedDec16) }
                assertEquals(zone, 16, from[Calendar.DAY_OF_MONTH])
                assertEquals(zone, 0, from[Calendar.HOUR_OF_DAY])
                assertEquals(zone, 16, to[Calendar.DAY_OF_MONTH])
                assertEquals(zone, 23, to[Calendar.HOUR_OF_DAY])
                // Reopening the filter shows the same day in the picker.
                assertEquals(zone, pickedDec16, TripRules.utcMidnightOf(from.timeInMillis))
            }
        } finally {
            TimeZone.setDefault(saved)
        }
    }
}
