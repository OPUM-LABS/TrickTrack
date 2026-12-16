package ch.opum.tricktrack.util

import ch.opum.tricktrack.data.DistanceUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class DecimalInputTest {
    private val savedLocale = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(savedLocale)

    @Test
    fun aDistanceShownInGermanCanBeReadBack() {
        Locale.setDefault(Locale.GERMANY)
        val shown = DecimalInput.format(12.5)
        assertEquals("12.50", shown)
        assertEquals(12.5, DecimalInput.parse(shown) ?: 0.0, 1e-9)
    }

    @Test
    fun commaAndPointAreBothAccepted() {
        assertEquals(0.7, DecimalInput.parse("0,70") ?: 0.0, 1e-9)
        assertEquals(0.7, DecimalInput.parse(" 0.70 ") ?: 0.0, 1e-9)
        assertEquals(null, DecimalInput.parse("abc"))
    }

    @Test
    fun ratePerMileIsStoredPerKmAndShownBack() {
        val perKm = DecimalInput.ratePerKm(0.70, DistanceUnit.MILES)
        assertEquals(0.435, perKm, 0.001)
        assertEquals(0.70, DecimalInput.ratePerUnit(perKm, DistanceUnit.MILES), 1e-9)
        // 100 miles at 0.70 per mile cost 70, computed the app's way (km times rate per km).
        assertEquals(70.0, DistanceFormatter.toKm(100.0, DistanceUnit.MILES) * perKm, 1e-6)
    }

    @Test
    fun kmRateIsUnchanged() {
        assertEquals(0.70, DecimalInput.ratePerKm(0.70, DistanceUnit.KM), 1e-12)
    }
}
