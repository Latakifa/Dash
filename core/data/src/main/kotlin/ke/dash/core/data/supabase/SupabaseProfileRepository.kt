package ke.dash.core.data.supabase

import ke.dash.core.data.profile.PersonName
import ke.dash.core.data.profile.ProfileCache
import ke.dash.core.data.profile.ProfileRepository
import ke.dash.core.data.profile.SaveResult
import ke.dash.core.data.profile.UserProfile
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject
import javax.inject.Singleton

/** The person's row in public.profiles. Reads it directly; changes it only through server functions. */
@Singleton
class SupabaseProfileRepository @Inject constructor(
    private val rest: SupabaseRest,
    private val sessions: SessionProvider,
    private val cache: ProfileCache,
) : ProfileRepository {

    override val profile: StateFlow<UserProfile?> = cache.profile

    override suspend fun refresh(): Boolean {
        val userId = sessions.userId.first() ?: return false
        val result = rest.select("profiles", mapOf("id" to "eq.$userId", "select" to "full_name,phone,photo_path"))
        if (result !is ApiResult.Ok) return false
        val row = runCatching { json.decodeFromString(ListSerializer(ProfileRow.serializer()), result.body) }
            .getOrNull()?.firstOrNull() ?: return false
        cache.save(row.toProfile())
        return true
    }

    override suspend fun setName(name: String): SaveResult {
        val clean = PersonName.normalize(name) ?: return SaveResult.Invalid
        return when (val result = rest.rpc("update_my_profile", buildJsonObject { put("p_full_name", JsonPrimitive(clean)) })) {
            is ApiResult.Ok -> if (applyServerProfile(result.body)) SaveResult.Saved else SaveResult.NetworkError
            is ApiResult.HttpError -> if (result.code in 400..499 && result.code != 401) SaveResult.Invalid else SaveResult.NetworkError
            ApiResult.NetworkFailure -> SaveResult.NetworkError
        }
    }

    override suspend fun clearLocal() = cache.clear()

    /** The profile a server function returned (update_my_profile, clear_my_photo). */
    internal fun applyServerProfile(body: String): Boolean {
        val row = runCatching { json.decodeFromString(ProfileRow.serializer(), body) }.getOrNull() ?: return false
        cache.save(row.toProfile())
        return true
    }

    @Serializable
    private data class ProfileRow(
        @SerialName("full_name") val fullName: String? = null,
        val phone: String? = null,
        @SerialName("photo_path") val photoPath: String? = null,
    ) {
        fun toProfile() = UserProfile(fullName, phone, photoPath)
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
