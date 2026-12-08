package ke.dash.core.maps

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.Route

/** Text search for places (destinations, pickups). */
interface PlaceSearch {
    suspend fun search(query: String, near: GeoPoint? = null): List<Place>
}

/** Converts between coordinates and human-readable places. */
interface Geocoder {
    suspend fun reverse(point: GeoPoint): Place?
}

/** Computes a route between two points. */
interface RouteService {
    suspend fun route(origin: GeoPoint, destination: GeoPoint): Route?
}
