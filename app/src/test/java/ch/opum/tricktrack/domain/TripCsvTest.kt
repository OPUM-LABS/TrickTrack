package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.TripWithVehicle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class TripCsvTest {

    private lateinit var savedLocale: Locale

    @Before
    fun rememberLocale() {
        savedLocale = Locale.getDefault()
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(savedLocale)
    }

    private fun options(
        columns: Set<String>,
        expenses: Boolean = false,
        driver: String? = null,
        unit: DistanceUnit = DistanceUnit.KM,
    ) = ExportOptions(
        columns = columns,
        isExpenseEnabled = expenses,
        expenseRate = 0.7f,
        expenseCurrency = "CHF",
        isOdometerMode = false,
        distanceUnit = unit,
        includeDriver = driver != null,
        includeCompany = false,
        driverName = driver,
        companyName = null,
        vehicleName = null,
        vehicleBrand = null,
    )

    @Test
    fun build_writesChosenColumnsAndEscapesQuotes() {
        val trip = TripWithVehicle(testTrip(1, startLoc = "Café \"Zentral\"", endLoc = "Bern", distance = 12.5), null)
        val csv = TripCsv.build(listOf(trip), options(setOf("START_LOCATION", "END_LOCATION", "DISTANCE"), driver = "Anna"))
        val lines = csv.lines()
        assertEquals("Start Location,End Location,Distance (km),Driver", lines[0])
        assertEquals("\"Café \"\"Zentral\"\"\",\"Bern\",12.50,\"Anna\"", lines[1])
    }

    @Test
    fun build_usesADecimalPointInEveryLanguage() {
        Locale.setDefault(Locale.GERMANY)
        val trip = TripWithVehicle(testTrip(1, distance = 12.5), null)
        val csv = TripCsv.build(listOf(trip), options(setOf("DISTANCE"), expenses = true))
        assertEquals("12.50,8.75", csv.lines()[1])
    }

    @Test
    fun build_writesDistancesInTheAppsUnitAndExpensesPerKm() {
        // 16.09 km = 10 miles; the rate (0.70) is stored per km, so the cost is the same in every unit.
        val trip = TripWithVehicle(testTrip(1, distance = 16.0934), null)
        val csv = TripCsv.build(listOf(trip), options(setOf("DISTANCE"), expenses = true, unit = DistanceUnit.MILES))
        assertEquals("Distance (mi),Expenses", csv.lines()[0])
        assertEquals("10.00,11.27", csv.lines()[1])
    }
}
