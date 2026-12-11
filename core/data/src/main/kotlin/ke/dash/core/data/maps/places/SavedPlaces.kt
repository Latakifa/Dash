package ke.dash.core.data.maps.places

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.SavedKind
import ke.dash.core.model.SavedPlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Home, Work and other named places. Kept on the phone only (app backups are off); cleared on sign-out. */
interface SavedPlacesRepository {
    /** Home first, then Work, then the others in the order they were added. */
    val saved: Flow<List<SavedPlace>>

    /** Saves a place. Home and Work replace the old one; [id] edits an existing "other" place. */
    suspend fun save(kind: SavedKind, label: String, place: Place, id: String? = null): SavedPlace
    suspend fun remove(id: String)
    suspend fun clear()
}

@Singleton
class DataStoreSavedPlaces @Inject constructor(
    private val store: DataStore<Preferences>,
) : SavedPlacesRepository {

    override val saved: Flow<List<SavedPlace>> = store.data
        .map { decode(it[KEY]) }
        .catch { emit(emptyList()) }
        .distinctUntilChanged()

    override suspend fun save(kind: SavedKind, label: String, place: Place, id: String?): SavedPlace {
        val entry = SavedPlace(
            id = id ?: UUID.randomUUID().toString(),
            kind = kind,
            label = cleanLabel(kind, label, place),
            place = place,
        )
        store.edit { it[KEY] = encode(upsert(decode(it[KEY]), entry)) }
        return entry
    }

    override suspend fun remove(id: String) {
        store.edit { prefs -> prefs[KEY] = encode(decode(prefs[KEY]).filterNot { it.id == id }) }
    }

    override suspend fun clear() {
        store.edit { it.remove(KEY) }
    }

    @Serializable
    private data class Stored(
        val id: String, val kind: String, val label: String,
        val placeId: String, val name: String, val address: String, val lat: Double, val lon: Double,
    )

    private fun decode(raw: String?): List<SavedPlace> = if (raw.isNullOrBlank()) emptyList() else try {
        json.decodeFromString<List<Stored>>(raw).mapNotNull { s ->
            val kind = SavedKind.entries.firstOrNull { it.name == s.kind } ?: return@mapNotNull null
            SavedPlace(s.id, kind, s.label, Place(s.placeId, s.name, s.address, GeoPoint(s.lat, s.lon)))
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun encode(places: List<SavedPlace>): String = json.encodeToString(
        places.map {
            Stored(it.id, it.kind.name, it.label, it.place.id, it.place.name, it.place.address, it.place.location.latitude, it.place.location.longitude)
        },
    )

    companion object {
        const val MAX_OTHERS = 20
        const val MAX_LABEL = 40
        private val KEY = stringPreferencesKey("saved_places")
        private val json = Json { ignoreUnknownKeys = true }

        internal fun cleanLabel(kind: SavedKind, label: String, place: Place): String = when (kind) {
            SavedKind.Home -> "Home"
            SavedKind.Work -> "Work"
            SavedKind.Other -> label.trim().ifEmpty { place.name }.take(MAX_LABEL)
        }

        /** Pure, for tests: one Home, one Work, editing by id, others capped, Home → Work → others. */
        internal fun upsert(current: List<SavedPlace>, entry: SavedPlace): List<SavedPlace> {
            val rest = current.filterNot { it.id == entry.id || (entry.kind != SavedKind.Other && it.kind == entry.kind) }
            val all = rest + entry
            val others = all.filter { it.kind == SavedKind.Other }.takeLast(MAX_OTHERS)
            return all.filter { it.kind == SavedKind.Home } + all.filter { it.kind == SavedKind.Work } + others
        }
    }
}
