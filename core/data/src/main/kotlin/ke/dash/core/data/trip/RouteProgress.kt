package ke.dash.core.data.trip

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route
import ke.dash.core.model.distanceMetersTo

/**
 * How far along this route [point] is, 0..1, by distance: the share of the route up to its
 * nearest point on the path. Good enough for an ETA from a rider's GPS position.
 */
internal fun Route.progressOf(point: GeoPoint): Float {
    val points = path.ifEmpty { listOf(origin, destination) }
    if (points.size < 2) return 0f
    var total = 0.0
    var best = Double.MAX_VALUE
    var bestAt = 0.0
    for (i in 0 until points.lastIndex) {
        val a = points[i]
        val b = points[i + 1]
        val length = a.distanceMetersTo(b)
        val t = projection(point, a, b)
        val onSegment = GeoPoint(a.latitude + (b.latitude - a.latitude) * t, a.longitude + (b.longitude - a.longitude) * t)
        val d = point.distanceMetersTo(onSegment)
        if (d < best) {
            best = d
            bestAt = total + length * t
        }
        total += length
    }
    return if (total <= 0.0) 0f else (bestAt / total).toFloat().coerceIn(0f, 1f)
}

/** 0..1 along a→b of the point nearest [p], on a flat local approximation (fine over a few km). */
private fun projection(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
    val cos = kotlin.math.cos(Math.toRadians(a.latitude))
    val bx = (b.longitude - a.longitude) * cos
    val by = b.latitude - a.latitude
    val px = (p.longitude - a.longitude) * cos
    val py = p.latitude - a.latitude
    val lengthSquared = bx * bx + by * by
    if (lengthSquared == 0.0) return 0.0
    return ((px * bx + py * by) / lengthSquared).coerceIn(0.0, 1.0)
}
