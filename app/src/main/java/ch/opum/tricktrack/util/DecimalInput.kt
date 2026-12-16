package ch.opum.tricktrack.util

import ch.opum.tricktrack.data.DistanceUnit
import java.util.Locale

/**
 * Text in decimal fields (distance, expense rate). Fields show '.' as decimal mark whatever the language, and accept
 * '.' or ',' when typed, so a value shown by the app can always be read back.
 */
object DecimalInput {
    fun format(value: Double, decimals: Int = 2): String = String.format(Locale.ROOT, "%.${decimals}f", value)

    fun parse(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

    /**
     * The expense rate is stored per km. In the settings it is shown and typed per [unit] (per mile when the app
     * uses miles), so the cost of a trip is the same whichever unit is set.
     */
    fun ratePerUnit(ratePerKm: Double, unit: DistanceUnit): Double =
        ratePerKm / DistanceFormatter.convert(1.0, unit)

    fun ratePerKm(ratePerUnit: Double, unit: DistanceUnit): Double =
        ratePerUnit * DistanceFormatter.convert(1.0, unit)
}
