package ke.dash.core.data.auth

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ke.dash.core.data.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Holds the session token. Implementations must never store it in plain text. */
interface TokenStore {
    val token: Flow<String?>
    suspend fun save(token: String)
    suspend fun clear()
}

/** Symmetric authenticated encryption for small secrets (Tink AEAD in production). */
interface TokenCipher {
    fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray
}

/** Encode/decode is injectable so this class can run in plain JVM tests (android.util.Base64 is a stub there). */
interface Base64Codec {
    fun encode(bytes: ByteArray): String
    fun decode(text: String): ByteArray
}

class AndroidBase64Codec @Inject constructor() : Base64Codec {
    override fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    override fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)
}

/** Token stored in DataStore as Base64(AEAD ciphertext). Unreadable or tampered values read as signed out. */
@Singleton
class EncryptedTokenStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val cipher: TokenCipher,
    private val base64: Base64Codec,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : TokenStore {

    override val token: Flow<String?> = dataStore.data
        .map { prefs -> prefs[KEY]?.let(::decryptOrNull) }
        .distinctUntilChanged()
        .flowOn(io)

    override suspend fun save(token: String) {
        val encrypted = base64.encode(cipher.encrypt(token.encodeToByteArray(), AD))
        dataStore.edit { it[KEY] = encrypted }
    }

    override suspend fun clear() {
        dataStore.edit { it.remove(KEY) }
    }

    private fun decryptOrNull(stored: String): String? =
        runCatching { cipher.decrypt(base64.decode(stored), AD).decodeToString() }.getOrNull()

    private companion object {
        val KEY = stringPreferencesKey("auth_token")
        val AD = "dash.auth_token.v1".encodeToByteArray()
    }
}
