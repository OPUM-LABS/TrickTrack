package ch.opum.tricktrack.util

import ch.opum.tricktrack.data.DistanceUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/**
 * Text in odometer fields. Readings are stored in km with decimals (an approved trip ends at the vehicle's reading
 * plus its GPS distance), but shown in the user's unit with at most one decimal.
 *
 * A field must not change a reading the user didn't touch: [resolve] returns the exact stored value while the field
 * still shows its formatted text, and only parses the text once it was edited.
 */
object OdometerInput {
    private const val MAX_WHOLE_DIGITS = 8

    /** The reading in [unit]: a whole number, or one decimal when it has one ('.' as decimal mark). */
    fun format(km: Double, unit: DistanceUnit): String {
        val tenths = round(DistanceFormatter.convert(km, unit) * 10.0) / 10.0
        return if (tenths % 1.0 == 0.0) String.format(Locale.ROOT, "%.0f", tenths)
        else String.format(Locale.ROOT, "%.1f", tenths)
    }

    /** Whether [text] may be typed: digits, optionally one '.' or ',' and one decimal. */
    fun isValidInput(text: String): Boolean {
        val parts = text.split('.', ',')
        if (parts.size > 2) return false
        val whole = parts[0]
        val fraction = parts.getOrNull(1) ?: ""
        return whole.length <= MAX_WHOLE_DIGITS && fraction.length <= 1 &&
            whole.all { it.isDigit() } && fraction.all { it.isDigit() } &&
            (whole.isNotEmpty() || parts.size == 1)
    }

    /** The typed reading in km, or null when [text] is empty or not a number. */
    fun parse(text: String, unit: DistanceUnit): Double? =
        text.replace(',', '.').toDoubleOrNull()?.let { DistanceFormatter.toKm(it, unit) }

    /** [exactKm] while [text] still shows it unchanged, else the typed reading. */
    fun resolve(text: String, exactKm: Double?, unit: DistanceUnit): Double? {
        if (exactKm != null && sameText(text, format(exactKm, unit))) return exactKm
        return parse(text, unit)
    }

    private fun sameText(a: String, b: String): Boolean {
        val x = a.replace(',', '.').toDoubleOrNull() ?: return false
        val y = b.toDoubleOrNull() ?: return false
        return abs(x - y) < 1e-9
    }
}
