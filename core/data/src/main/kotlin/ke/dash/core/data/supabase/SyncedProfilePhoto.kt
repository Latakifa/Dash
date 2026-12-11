package ke.dash.core.data.supabase

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import ke.dash.core.data.profile.FileProfilePhoto
import ke.dash.core.data.profile.ProfilePhotoRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The profile photo on the phone ([FileProfilePhoto]) kept in step with Supabase Storage
 * (avatars/<user id>/avatar.jpg) and profiles.photo_path. A change made offline is
 * remembered and sent on the next [load], so the server catches up.
 */
@Singleton
class SyncedProfilePhoto internal constructor(
    private val local: FileProfilePhoto,
    private val rest: SupabaseRest,
    private val profiles: SupabaseProfileRepository,
    private val sessions: SessionProvider,
    private val prefs: SharedPreferences,
) : ProfilePhotoRepository {

    @Inject constructor(
        local: FileProfilePhoto,
        rest: SupabaseRest,
        profiles: SupabaseProfileRepository,
        sessions: SessionProvider,
        @ApplicationContext context: Context,
    ) : this(local, rest, profiles, sessions, context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    private val syncLock = Mutex()

    override val photo: StateFlow<Bitmap?> = local.photo

    override suspend fun load() {
        local.load()
        sync()
    }

    override suspend fun set(uri: Uri): Boolean {
        if (!local.set(uri)) return false
        pending = PENDING_UPLOAD
        sync()
        return true
    }

    override suspend fun remove() {
        local.remove()
        pending = PENDING_DELETE
        sync()
    }

    override suspend fun clearLocal() {
        local.clearLocal()
        pending = null
    }

    /** Brings the phone and the server into line. Does nothing when signed out or offline. */
    private suspend fun sync() {
        syncLock.withLock {
            val userId = sessions.userId.first() ?: return
            when (pending) {
                PENDING_UPLOAD -> if (upload(userId)) pending = null
                PENDING_DELETE -> if (deleteRemote(userId)) pending = null
                else -> catchUp(userId)
            }
        }
    }

    /** Nothing waiting: fetch a photo set on another phone, or send one picked before photos synced. */
    private suspend fun catchUp(userId: String) {
        if (!profiles.refresh()) return
        val remotePath = profiles.profile.value?.photoPath
        val hasLocal = local.photo.value != null
        when {
            remotePath != null && !hasLocal -> rest.download(BUCKET, remotePath)?.let { local.setJpeg(it) }
            remotePath == null && hasLocal -> upload(userId)
        }
    }

    private suspend fun upload(userId: String): Boolean {
        val bytes = local.jpegBytes() ?: return true // nothing left to send
        val path = "$userId/$FILE"
        if (rest.upload(BUCKET, path, bytes, "image/jpeg") !is ApiResult.Ok) return false
        val saved = rest.rpc("update_my_profile", buildJsonObject { put("p_photo_path", JsonPrimitive(path)) })
        return saved is ApiResult.Ok && profiles.applyServerProfile(saved.body)
    }

    private suspend fun deleteRemote(userId: String): Boolean {
        when (val deleted = rest.delete(BUCKET, "$userId/$FILE")) {
            is ApiResult.Ok -> Unit
            is ApiResult.HttpError -> if (deleted.code != 400 && deleted.code != 404) return false // already gone is fine
            ApiResult.NetworkFailure -> return false
        }
        val cleared = rest.rpc("clear_my_photo", JsonObject(emptyMap()))
        return cleared is ApiResult.Ok && profiles.applyServerProfile(cleared.body)
    }

    private var pending: String?
        get() = prefs.getString(KEY_PENDING, null)
        set(value) = prefs.edit().apply { if (value == null) remove(KEY_PENDING) else putString(KEY_PENDING, value) }.apply()

    private companion object {
        const val BUCKET = "avatars"
        const val FILE = "avatar.jpg"
        const val PREFS = "dash_profile_photo_sync"
        const val KEY_PENDING = "pending"
        const val PENDING_UPLOAD = "upload"
        const val PENDING_DELETE = "delete"
    }
}
