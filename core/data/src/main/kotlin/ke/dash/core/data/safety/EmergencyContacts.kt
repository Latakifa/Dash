package ke.dash.core.data.safety

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ke.dash.core.model.EmergencyContact
import ke.dash.core.model.KenyanPhoneNumber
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

/** Up to [MAX] people the customer trusts. On the phone only (backups are off); cleared on sign-out. */
interface EmergencyContactsRepository {
    val contacts: Flow<List<EmergencyContact>>

    /** False if the number isn't a phone number, or the list is full and this is a new contact. */
    suspend fun add(name: String, phone: String): Boolean
    suspend fun remove(id: String)
    suspend fun clear()

    companion object {
        const val MAX = 3
    }
}

@Singleton
class DataStoreEmergencyContacts @Inject constructor(
    private val store: DataStore<Preferences>,
) : EmergencyContactsRepository {

    override val contacts: Flow<List<EmergencyContact>> = store.data
        .map { decode(it[KEY]) }
        .catch { emit(emptyList()) }
        .distinctUntilChanged()

    override suspend fun add(name: String, phone: String): Boolean {
        val number = normalizePhone(phone) ?: return false
        var added = false
        store.edit { prefs ->
            val current = decode(prefs[KEY])
            val next = addContact(current, EmergencyContact(UUID.randomUUID().toString(), cleanName(name, number), number))
            added = next !== current
            prefs[KEY] = encode(next)
        }
        return added
    }

    override suspend fun remove(id: String) {
        store.edit { prefs -> prefs[KEY] = encode(decode(prefs[KEY]).filterNot { it.id == id }) }
    }

    override suspend fun clear() {
        store.edit { it.remove(KEY) }
    }

    @Serializable
    private data class Stored(val id: String, val name: String, val phone: String)

    private fun decode(raw: String?): List<EmergencyContact> = if (raw.isNullOrBlank()) emptyList() else try {
        json.decodeFromString<List<Stored>>(raw).map { EmergencyContact(it.id, it.name, it.phone) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun encode(list: List<EmergencyContact>): String = json.encodeToString(list.map { Stored(it.id, it.name, it.phone) })

    companion object {
        private val KEY = stringPreferencesKey("emergency_contacts")
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Kenyan mobiles become +254…; other numbers keep their digits (and a leading +), so a
         * relative abroad or a landline still works. Null when it can't be a phone number.
         */
        internal fun normalizePhone(raw: String): String? {
            KenyanPhoneNumber.parse(raw)?.let { return it.e164 }
            val trimmed = raw.trim()
            val digits = trimmed.filter { it.isDigit() }
            if (digits.length !in 7..15) return null
            return if (trimmed.startsWith("+")) "+$digits" else digits
        }

        internal fun cleanName(name: String, phone: String): String = name.trim().take(40).ifEmpty { phone }

        /** Pure, for tests: no duplicates by number, at most MAX. Returns [current] itself when nothing changes. */
        internal fun addContact(current: List<EmergencyContact>, contact: EmergencyContact): List<EmergencyContact> {
            val existing = current.indexOfFirst { it.phone == contact.phone }
            return when {
                existing >= 0 -> current.toMutableList().also { it[existing] = it[existing].copy(name = contact.name) }
                current.size >= EmergencyContactsRepository.MAX -> current
                else -> current + contact
            }
        }
    }
}
