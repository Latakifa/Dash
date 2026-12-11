package ke.dash.core.model

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Great-circle distance in metres (haversine). Accurate to well under 1% at boda distances. */
fun GeoPoint.distanceMetersTo(other: GeoPoint): Double {
    val p1 = Math.toRadians(latitude)
    val p2 = Math.toRadians(other.latitude)
    val dLat = p2 - p1
    val dLon = Math.toRadians(other.longitude - longitude)
    val a = sin(dLat / 2) * sin(dLat / 2) + cos(p1) * cos(p2) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

private const val EARTH_RADIUS_M = 6_371_000.0

/**
 * Where Dash picks people up: a circle around Murang'a Town. The maps open here, and our place
 * data covers exactly this circle. Destinations may lie outside it (up to the boda trip limit).
 */
object ServiceArea {
    val centre: GeoPoint = GeoPoint.MurangaTown
    const val RADIUS_KM = 30

    /** Zoom that shows Murang'a Town and its nearest stages. */
    const val DEFAULT_ZOOM = 14.0

    fun contains(point: GeoPoint): Boolean = point.distanceMetersTo(centre) <= RADIUS_KM * 1000.0
}
