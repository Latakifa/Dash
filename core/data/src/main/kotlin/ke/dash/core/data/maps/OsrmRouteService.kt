package ke.dash.core.data.maps

import ke.dash.core.data.BuildConfig
import ke.dash.core.data.di.IoDispatcher
import ke.dash.core.maps.RouteService
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Road routes from our own OSRM server (Kenya extract). Returns null when there is no route
 * or the server can't be reached; callers show an error, never a straight line.
 */
@Singleton
class OsrmRouteService internal constructor(
    private val client: OkHttpClient,
    private val io: CoroutineDispatcher,
    baseUrl: String,
    allowLocalCleartext: Boolean,
) : RouteService {

    @Inject constructor(
        client: OkHttpClient,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(client, io, BuildConfig.OSRM_BASE_URL, allowLocalCleartext = BuildConfig.DEBUG)

    private val base: HttpUrl? = OsrmUrl.validate(baseUrl, allowLocalCleartext)

    // Small LRU cache: re-picking the same destination (or retrying the sheet) costs no request.
    private val cache = object : LinkedHashMap<String, Route>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Route>?) = size > CACHE_SIZE
    }
    private val cacheLock = Mutex()

    override suspend fun route(origin: GeoPoint, destination: GeoPoint): Route? {
        val server = base ?: return null
        val key = "${origin.lonLat(CACHE_DECIMALS)};${destination.lonLat(CACHE_DECIMALS)}"
        cacheLock.withLock { cache[key] }?.let { return it }

        val url = server.newBuilder()
            .addPathSegments("route/v1/driving")
            // Digits, '.', '-', ',' and ';' only, so it is safe to add unencoded (OSRM needs the raw ';').
            .addEncodedPathSegment("${origin.lonLat()};${destination.lonLat()}")
            .addQueryParameter("overview", "full")
            .addQueryParameter("geometries", "geojson")
            .addQueryParameter("alternatives", "false")
            .addQueryParameter("steps", "false")
            .build()

        val body = try {
            fetch(url)
        } catch (e: IOException) {
            return null
        } ?: return null

        val route = withContext(io) { OsrmParser.parse(body, origin, destination) } ?: return null
        cacheLock.withLock { cache[key] = route }
        return route
    }

    /** Enqueued so cancelling the coroutine cancels the HTTP call. Reads at most [MAX_BODY_BYTES]. */
    private suspend fun fetch(url: HttpUrl): String? = suspendCancellableCoroutine { cont ->
        val call = client.newCall(Request.Builder().url(url).header("Accept", "application/json").build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                // OSRM answers "no route" with HTTP 400 and a JSON body, so read the body either way.
                val text = try {
                    response.use { it.peekBody(MAX_BODY_BYTES).string() }
                } catch (e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                    return
                }
                if (cont.isActive) cont.resume(text)
            }
        })
    }

    private companion object {
        const val CACHE_SIZE = 32
        const val CACHE_DECIMALS = 4 // ~11 m: same pickup and drop-off reuse the cached route
        const val MAX_BODY_BYTES = 2L * 1024 * 1024
    }
}

/** "lon,lat" with a dot decimal separator whatever the phone's language (Locale.ROOT). */
internal fun GeoPoint.lonLat(decimals: Int = 6): String =
    String.format(Locale.ROOT, "%.${decimals}f,%.${decimals}f", longitude, latitude)
