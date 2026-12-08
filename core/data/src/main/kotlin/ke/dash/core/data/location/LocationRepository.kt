package ke.dash.core.data.location

import ke.dash.core.model.GeoPoint

interface LocationRepository {
    /** A recent fix, or null if permission is missing, location is off, or no fix arrives in time. */
    suspend fun currentLocation(): GeoPoint?
}
