package ke.dash.core.data.maps.places

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.distanceMetersTo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Places the user picked lately, newest first. Kept on the phone only (app backups are off). */
interface RecentPlacesRepository {
    val recent: Flow<List<Place>>
    suspend fun add(place: Place)
    suspend fun clear()
}

@Singleton
class DataStoreRecentPlaces @Inject constructor(
    private val store: DataStore<Preferences>,
) : RecentPlacesRepository {

    override val recent: Flow<List<Place>> = store.data
        .map { prefs -> decode(prefs[KEY]) }
        .catch { emit(emptyList()) }
        .distinctUntilChanged()

    override suspend fun add(place: Place) {
        if (place.id == CURRENT_LOCATION_ID) return // "Current location" moves with the phone
        store.edit { prefs ->
            prefs[KEY] = encode(remember(decode(prefs[KEY]), place))
        }
    }

    override suspend fun clear() {
        store.edit { it.remove(KEY) }
    }

    @Serializable
    private data class Stored(val id: String, val name: String, val address: String, val lat: Double, val lon: Double)

    private fun decode(raw: String?): List<Place> = if (raw.isNullOrBlank()) emptyList() else try {
        json.decodeFromString<List<Stored>>(raw).map { Place(it.id, it.name, it.address, GeoPoint(it.lat, it.lon)) }
    } catch (e: Exception) {
        emptyList() // unreadable: start a fresh list rather than crash
    }

    private fun encode(places: List<Place>): String =
        json.encodeToString(places.map { Stored(it.id, it.name, it.address, it.location.latitude, it.location.longitude) })

    companion object {
        const val MAX_RECENT = 5
        internal const val CURRENT_LOCATION_ID = "current-location"
        private val KEY = stringPreferencesKey("recent_places")
        private val json = Json { ignoreUnknownKeys = true }

        /** Puts [place] first; drops an older entry for the same spot (same name within 50 m). Pure, for tests. */
        internal fun remember(current: List<Place>, place: Place): List<Place> {
            val rest = current.filterNot {
                it.id == place.id || (it.name == place.name && it.location.distanceMetersTo(place.location) < 50.0)
            }
            return (listOf(place) + rest).take(MAX_RECENT)
        }
    }
}
