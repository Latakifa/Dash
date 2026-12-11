package ke.dash.core.data.supabase

import java.util.Calendar
import java.util.TimeZone

/**
 * Postgres timestamps as Supabase sends them ("2026-12-11T09:15:02.123456+00:00", or with "Z").
 * Written by hand because java.time needs Android 8 and the app supports Android 7.
 */
internal object IsoTime {
    private val PATTERN = Regex(
        """(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}(?::?\d{2})?)?""",
    )

    /** Milliseconds since 1970, or null if [text] isn't a timestamp. Without a zone it is read as UTC. */
    fun parseMillis(text: String?): Long? {
        val m = PATTERN.matchEntire(text?.trim() ?: return null) ?: return null
        val (y, mo, d, h, mi, s) = m.destructured
        val fraction = m.groupValues[7]
        val zone = m.groupValues[8]
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(y.toInt(), mo.toInt() - 1, d.toInt(), h.toInt(), mi.toInt(), s.toInt())
        }
        val millis = fraction.take(3).padEnd(3, '0').ifEmpty { "000" }.toInt()
        return calendar.timeInMillis + millis - offsetMillis(zone)
    }

    private fun offsetMillis(zone: String): Long {
        if (zone.isEmpty() || zone == "Z") return 0
        val sign = if (zone[0] == '-') -1 else 1
        val digits = zone.drop(1).replace(":", "")
        val hours = digits.take(2).toInt()
        val minutes = digits.drop(2).take(2).ifEmpty { "0" }.toInt()
        return sign * (hours * 60L + minutes) * 60_000L
    }
}
