package ke.dash.core.data.maps

import ke.dash.core.maps.RouteService
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.math.sqrt

/** Offline routes for builds without OSRM_BASE_URL. Places come from the bundled Murang'a data (places/). */
class FakeRouteService @Inject constructor() : RouteService {
    override suspend fun route(origin: GeoPoint, destination: GeoPoint): Route? {
        delay(300L)
        val dLat = destination.latitude - origin.latitude
        val dLon = destination.longitude - origin.longitude
        val distanceMeters = (sqrt(dLat * dLat + dLon * dLon) * 111_000 * 1.25).toInt().coerceAtLeast(800)
        val durationSeconds = (distanceMeters / 8.5).toInt().coerceAtLeast(60)

        val path = mutableListOf<GeoPoint>()
        path.add(origin)

        // If distance is long (e.g. Murang'a to Nairobi corridor), add realistic highway corridor waypoints (A2 / Kenol / Thika / Ruiru)
        if (distanceMeters > 15_000) {
            path.add(GeoPoint(-0.8500, 37.1400))
            path.add(GeoPoint(-0.9500, 37.1333)) // Kenol
            path.add(GeoPoint(-1.0332, 37.0692)) // Thika
            path.add(GeoPoint(-1.1476, 36.9576)) // Ruiru
            path.add(GeoPoint(-1.2200, 36.8800))
        } else {
            path.add(GeoPoint((origin.latitude + destination.latitude) / 2 + 0.002, (origin.longitude + destination.longitude) / 2 - 0.002))
        }
        path.add(destination)

        return Route(
            origin = origin,
            destination = destination,
            distanceMeters = distanceMeters,
            durationSeconds = durationSeconds,
            path = path,
        )
    }
}
