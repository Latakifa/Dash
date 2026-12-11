package ke.dash.core.data.profile

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** What Dash knows about the signed-in person. Riders see the first name and the photo. */
@Serializable
data class UserProfile(
    val fullName: String? = null,
    val phone: String? = null,
    /** Where the photo lives in storage ("<user id>/avatar.jpg"); null when there is none. */
    val photoPath: String? = null,
) {
    val isComplete: Boolean get() = !fullName.isNullOrBlank()
}

sealed interface SaveResult {
    data object Saved : SaveResult
    data object Invalid : SaveResult
    data object NetworkError : SaveResult
}

interface ProfileRepository {
    /** The last known profile, kept on the phone so it shows offline. Null until first known. */
    val profile: StateFlow<UserProfile?>

    /** Fetches the profile from the server. False when it couldn't (offline). */
    suspend fun refresh(): Boolean

    /** [name] is cleaned with [PersonName.normalize] first. */
    suspend fun setName(name: String): SaveResult

    /** Forgets the profile on this phone (sign-out). Nothing changes on the server. */
    suspend fun clearLocal()
}

object PersonName {
    const val MIN_LENGTH = 2
    const val MAX_LENGTH = 60

    /** Trimmed, single-spaced; letters with spaces, hyphens, apostrophes and dots. Null if not a usable name. */
    fun normalize(raw: String): String? {
        val name = raw.trim().replace(Regex("\\s+"), " ")
        if (name.length !in MIN_LENGTH..MAX_LENGTH) return null
        if (name.count { it.isLetter() } < MIN_LENGTH) return null
        if (!name.all { it.isLetter() || it == ' ' || it == '-' || it == '\'' || it == '.' }) return null
        return name
    }
}

/** The profile as last seen, in the app's private storage. Cleared on sign-out. */
@Singleton
class ProfileCache internal constructor(private val prefs: SharedPreferences) {

    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    private val _profile = MutableStateFlow(read())
    val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    fun save(profile: UserProfile) {
        prefs.edit().putString(KEY, json.encodeToString(UserProfile.serializer(), profile)).apply()
        _profile.value = profile
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
        _profile.value = null
    }

    private fun read(): UserProfile? =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(UserProfile.serializer(), it) }.getOrNull() }

    private companion object {
        const val PREFS = "dash_profile"
        const val KEY = "profile"
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** Without a backend (no Supabase settings): the name lives on the phone only. */
class LocalProfileRepository @Inject constructor(private val cache: ProfileCache) : ProfileRepository {
    override val profile: StateFlow<UserProfile?> = cache.profile

    override suspend fun refresh(): Boolean {
        if (cache.profile.value == null) cache.save(UserProfile())
        return true
    }

    override suspend fun setName(name: String): SaveResult {
        val clean = PersonName.normalize(name) ?: return SaveResult.Invalid
        cache.save((cache.profile.value ?: UserProfile()).copy(fullName = clean))
        return SaveResult.Saved
    }

    override suspend fun clearLocal() = cache.clear()
}
