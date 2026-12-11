package ke.dash.core.data.maps.places

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import ke.dash.core.data.di.IoDispatcher
import ke.dash.core.maps.Geocoder
import ke.dash.core.maps.PlaceSearch
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.ServiceArea
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads the bundled place files once, on first use, off the main thread.
 *
 * The files stay separate in assets/places/, one per source, so each keeps its own licence:
 * OpenStreetMap (ODbL) and Overture Maps (CDLA Permissive 2.0 / Apache 2.0). Rebuild them with the
 * extraction scripts; never hand-merge OSM rows into the Overture file or the other way round.
 */
@Singleton
class OfflinePlaces @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val mutex = Mutex()
    @Volatile private var index: PlaceIndex? = null

    internal suspend fun index(): PlaceIndex = index ?: mutex.withLock {
        index ?: withContext(io) { PlaceIndex(FILES.flatMap(::read)) }.also { index = it }
    }

    /** Runs a search off the main thread. */
    internal suspend fun <T> query(block: (PlaceIndex) -> T): T {
        val loaded = index()
        return withContext(io) { block(loaded) }
    }

    private fun read(asset: String): List<PlaceEntry> = try {
        context.assets.open(asset).bufferedReader().use { json.decodeFromString<PlaceFile>(it.readText()).places }
    } catch (e: Exception) {
        // A missing or broken file must not take search down: the other file still works.
        emptyList()
    }

    private companion object {
        val FILES = listOf("places/muranga_places_osm.json", "places/muranga_places_overture.json")
        val json = Json { ignoreUnknownKeys = true }
    }
}

class OfflinePlaceSearch @Inject constructor(private val places: OfflinePlaces) : PlaceSearch {
    override suspend fun search(query: String, near: GeoPoint?): List<Place> =
        places.query { it.search(query, near ?: ServiceArea.centre) }
}

class OfflineGeocoder @Inject constructor(private val places: OfflinePlaces) : Geocoder {
    override suspend fun reverse(point: GeoPoint): Place? = places.query { it.reverse(point) }
}
