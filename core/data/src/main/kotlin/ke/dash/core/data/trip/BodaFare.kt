package ke.dash.core.data.trip

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Upfront boda fare from the road route (blueprint formula), used when the app runs without the
 * Dash backend. With Supabase the server prices every ride (quote_fare); its placeholder rule
 * uses these same numbers until pricing is set in the admin panel.
 *
 * fare = max(MINIMUM, BASE + PER_KM × km + PER_MIN × min), rounded to the nearest KES 10.
 */
object BodaFare {
    /** Longest boda trip we accept, by road. Murang'a Town → Kenol is about 33 km. */
    const val MAX_TRIP_KM = 40

    private const val BASE_KES = 50.0
    private const val PER_KM_KES = 25.0
    private const val PER_MIN_KES = 2.0
    private const val MINIMUM_KES = 100.0

    fun isTooFar(distanceMeters: Int): Boolean = distanceMeters > MAX_TRIP_KM * 1000

    fun quoteKes(distanceMeters: Int, durationSeconds: Int): Int {
        val km = distanceMeters / 1000.0
        val minutes = durationSeconds / 60.0
        val raw = max(MINIMUM_KES, BASE_KES + PER_KM_KES * km + PER_MIN_KES * minutes)
        return (raw / 10).roundToInt() * 10
    }

    /** Whole minutes, at least 1. */
    fun etaMinutes(durationSeconds: Int): Int = ((durationSeconds + 59) / 60).coerceAtLeast(1)
}
