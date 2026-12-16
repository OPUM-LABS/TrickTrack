package ch.opum.tricktrack.domain

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import ch.opum.tricktrack.data.DistanceUnit
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.logging.AppLogger
import ch.opum.tricktrack.ui.PdfGenerator
import ch.opum.tricktrack.util.DistanceFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What goes into an export, read from the settings and the export dialog. */
data class ExportOptions(
    val columns: Set<String>,
    val isExpenseEnabled: Boolean,
    val expenseRate: Float,
    val expenseCurrency: String,
    val isOdometerMode: Boolean,
    val distanceUnit: DistanceUnit,
    val includeDriver: Boolean,
    val includeCompany: Boolean,
    val driverName: String?,
    val companyName: String?,
    val vehicleName: String?,
    val vehicleBrand: String?,
)

/** Writes trips to a CSV or PDF file in the cache folder and returns a shareable link to it. */
class TripExporter(private val context: Context) {

    suspend fun csv(trips: List<TripWithVehicle>, options: ExportOptions): Uri? = withContext(Dispatchers.IO) {
        try {
            shareable(writeCacheFile("csv", TripCsv.build(trips, options)))
        } catch (e: Exception) {
            AppLogger.log("TripExporter", "CSV export failed: ${e.javaClass.simpleName}")
            null
        }
    }

    suspend fun pdf(trips: List<TripWithVehicle>, options: ExportOptions): Uri? = withContext(Dispatchers.IO) {
        val file = PdfGenerator().generateTripReport(
            context = context,
            tripsWithVehicle = trips,
            columns = options.columns,
            isExpenseEnabled = options.isExpenseEnabled,
            expenseRate = options.expenseRate,
            expenseCurrency = options.expenseCurrency,
            driverName = options.driverName.takeIf { options.includeDriver },
            companyName = options.companyName.takeIf { options.includeCompany },
            vehicleName = options.vehicleName,
            vehicleBrand = options.vehicleBrand,
            distanceUnit = options.distanceUnit,
            isOdometerMode = options.isOdometerMode
        )
        file?.let { shareable(it) }
    }

    private fun writeCacheFile(extension: String, content: String): File {
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault()).format(Date())
        return File(context.cacheDir, "tricktrack-trips_$timestamp.$extension").apply { writeText(content) }
    }

    private fun shareable(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
}

/** The CSV text of an export. No Android classes, so unit tests can check it. */
object TripCsv {

    /**
     * Numbers always use a decimal point: a decimal comma (German, French, Italian) would split the column.
     * Distances are in the app's unit, named in the header; expenses use the rate per km, so they are the same in
     * every unit.
     */
    fun build(trips: List<TripWithVehicle>, options: ExportOptions): String {
        val columns = options.columns
        val includeExpenses = options.isExpenseEnabled
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

        fun escape(s: String?) = if (s == null) "" else "\"${s.replace("\"", "\"\"")}\""

        val headers = buildList {
            if ("DATE" in columns) add("Date")
            if ("TIME" in columns) { add("Start time"); add("End time") }
            if ("START_LOCATION" in columns) add("Start Location")
            if ("END_LOCATION" in columns) add("End Location")
            if ("DISTANCE" in columns) add("Distance (${DistanceFormatter.getUnitSuffix(options.distanceUnit)})")
            if ("TYPE" in columns) add("Type")
            if (includeExpenses) add("Expenses")
            if (options.includeDriver) add("Driver")
            if (options.includeCompany) add("Company")
            if ("VEHICLE" in columns) add("Vehicle")
        }

        val rows = trips.map { item ->
            val trip = item.trip
            val distance = trip.getEffectiveDistance(options.isOdometerMode)
            buildList {
                if ("DATE" in columns) add(dateFormat.format(trip.date))
                if ("TIME" in columns) { add(timeFormat.format(trip.date)); add(timeFormat.format(Date(trip.endDate))) }
                if ("START_LOCATION" in columns) add(escape(trip.startLoc))
                if ("END_LOCATION" in columns) add(escape(trip.endLoc))
                if ("DISTANCE" in columns) add("%.2f".format(Locale.ROOT, DistanceFormatter.convert(distance, options.distanceUnit)))
                if ("TYPE" in columns) add(trip.type)
                if (includeExpenses) add("%.2f".format(Locale.ROOT, distance * options.expenseRate))
                if (options.includeDriver) add(escape(options.driverName))
                if (options.includeCompany) add(escape(options.companyName))
                // A trip without a vehicle stays empty; the chosen vehicle is not filled in for it.
                if ("VEHICLE" in columns) add(escape(item.vehicle?.licensePlate))
            }.joinToString(",")
        }
        return headers.joinToString(",") + "\n" + rows.joinToString("\n")
    }
}
