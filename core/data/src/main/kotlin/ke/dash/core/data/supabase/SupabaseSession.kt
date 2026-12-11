package ke.dash.core.data.supabase

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A signed-in session, stored encrypted through TokenStore as JSON. */
@Serializable
data class SupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    /** Epoch seconds when [accessToken] stops working. */
    val expiresAt: Long,
    val userId: String,
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    fun expiresWithin(seconds: Long, nowEpochSeconds: Long): Boolean = expiresAt - nowEpochSeconds <= seconds

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Anything that isn't a session (e.g. a token left by the old fake sign-in) reads as signed out. */
        fun decodeOrNull(stored: String?): SupabaseSession? =
            stored?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }

        /** The body Supabase Auth returns from /verify and from a refresh. */
        fun fromAuthResponse(body: String, nowEpochSeconds: Long): SupabaseSession? {
            val r = runCatching { json.decodeFromString(AuthResponse.serializer(), body) }.getOrNull() ?: return null
            val userId = r.user?.id ?: return null
            if (r.accessToken.isBlank() || r.refreshToken.isBlank()) return null
            val expiresAt = r.expiresAt ?: (nowEpochSeconds + (r.expiresIn ?: DEFAULT_LIFETIME_SECONDS))
            return SupabaseSession(r.accessToken, r.refreshToken, expiresAt, userId)
        }

        private const val DEFAULT_LIFETIME_SECONDS = 3600L
    }
}

@Serializable
internal data class AuthResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long? = null,
    @SerialName("expires_at") val expiresAt: Long? = null,
    val user: AuthUser? = null,
)

@Serializable
internal data class AuthUser(val id: String)
