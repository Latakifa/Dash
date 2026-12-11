package ke.dash.core.data.maps

import ke.dash.core.model.GeoPoint
import kotlin.math.pow

/** The encoded polyline format (precision 5) that OSRM returns with `geometries=polyline`. */
object Polyline {

    /** The points, or null if [encoded] is malformed. */
    fun decode(encoded: String, precision: Int = 5): List<GeoPoint>? {
        val factor = 10.0.pow(precision)
        val points = ArrayList<GeoPoint>()
        var index = 0
        var lat = 0L
        var lng = 0L
        while (index < encoded.length) {
            val dLat = readValue(encoded, index) ?: return null
            index = dLat.second
            val dLng = readValue(encoded, index) ?: return null
            index = dLng.second
            lat += dLat.first
            lng += dLng.first
            val latitude = lat / factor
            val longitude = lng / factor
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
            points += GeoPoint(latitude, longitude)
        }
        return points
    }

    /** One zig-zag encoded number starting at [start], and the index after it. */
    private fun readValue(s: String, start: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var i = start
        while (true) {
            if (i >= s.length || shift > 60) return null
            val chunk = s[i++].code - 63
            if (chunk !in 0..63) return null
            result = result or ((chunk and 0x1f).toLong() shl shift)
            shift += 5
            if (chunk < 0x20) break
        }
        val value = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        return value to i
    }
}
