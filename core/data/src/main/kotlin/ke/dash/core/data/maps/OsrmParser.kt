package ke.dash.core.data.maps

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.roundToInt

/** Turns an OSRM /route response (geometries=geojson) into our [Route]. Pure: no Android, no network. */
internal object OsrmParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** Keep the map light on low-end phones: long routes are thinned to at most this many points. */
    const val MAX_PATH_POINTS = 1500

    fun parse(body: String, origin: GeoPoint, destination: GeoPoint, maxPoints: Int = MAX_PATH_POINTS): Route? {
        val response = runCatching { json.decodeFromString<OsrmResponse>(body) }.getOrNull() ?: return null
        if (response.code != "Ok") return null
        val first = response.routes.firstOrNull() ?: return null
        if (first.distance < 0 || first.duration < 0) return null

        val path = first.geometry.coordinates.mapNotNull { pair ->
            if (pair.size < 2) null else runCatching { GeoPoint(latitude = pair[1], longitude = pair[0]) }.getOrNull()
        }
        if (path.size < 2) return null

        return Route(
            origin = origin,
            destination = destination,
            distanceMeters = first.distance.roundToInt(),
            durationSeconds = first.duration.roundToInt(),
            path = thin(path, maxPoints),
        )
    }

    /** Keeps the first and last points and evenly spaced points between them. */
    fun thin(path: List<GeoPoint>, maxPoints: Int): List<GeoPoint> {
        if (path.size <= maxPoints || maxPoints < 2) return path
        val step = (path.size - 1).toDouble() / (maxPoints - 1)
        return List(maxPoints) { i -> path[(i * step).roundToInt().coerceAtMost(path.lastIndex)] }
    }
}

@Serializable
internal data class OsrmResponse(val code: String, val routes: List<OsrmRoute> = emptyList())

@Serializable
internal data class OsrmRoute(val distance: Double, val duration: Double, val geometry: OsrmGeometry)

@Serializable
internal data class OsrmGeometry(val coordinates: List<List<Double>> = emptyList())

/** Which routing server addresses the app accepts. */
internal object OsrmUrl {
    private val localHosts = setOf("localhost", "127.0.0.1")

    /**
     * HTTPS always; plain HTTP only for this computer through `adb reverse`, and only when
     * [allowLocalCleartext] (debug builds). Anything else is refused, so the app never sends
     * locations unencrypted over a network.
     */
    fun validate(raw: String, allowLocalCleartext: Boolean): HttpUrl? {
        val url = raw.trim().trimEnd('/').toHttpUrlOrNull() ?: return null
        val ok = url.isHttps || (allowLocalCleartext && url.scheme == "http" && url.host in localHosts)
        return if (ok && url.username.isEmpty() && url.password.isEmpty()) url else null
    }
}
