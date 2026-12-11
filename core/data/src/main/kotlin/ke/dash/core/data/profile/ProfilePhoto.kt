package ke.dash.core.data.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import ke.dash.core.data.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * The customer's profile photo. Kept as a small square JPEG in the app's private storage (not backed up),
 * removed on sign-out. With Supabase set up, SyncedProfilePhoto also sends it to the server for riders to see.
 */
interface ProfilePhotoRepository {
    /** Null when there is no photo. Load with [load] first. */
    val photo: StateFlow<Bitmap?>

    suspend fun load()
    /** Copies, crops and shrinks the picked image. False if it can't be read as an image. */
    suspend fun set(uri: Uri): Boolean
    /** The person removes their photo. */
    suspend fun remove()
    /** Forgets the photo on this phone only (sign-out); the server keeps it. */
    suspend fun clearLocal()
}

@Singleton
class FileProfilePhoto @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ProfilePhotoRepository {

    private val _photo = MutableStateFlow<Bitmap?>(null)
    override val photo: StateFlow<Bitmap?> = _photo.asStateFlow()
    private val mutex = Mutex()
    private var loaded = false
    private val file get() = File(context.filesDir, FILE_NAME)

    override suspend fun load() = mutex.withLock {
        if (loaded) return@withLock
        _photo.value = withContext(io) { runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() }
        loaded = true
    }

    override suspend fun set(uri: Uri): Boolean = mutex.withLock {
        val square = withContext(io) {
            runCatching {
                val decoded = decode(uri) ?: return@runCatching null
                val square = cropSquare(decoded, SIZE_PX)
                file.outputStream().use { square.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                square
            }.getOrNull()
        } ?: return@withLock false
        _photo.value = square
        loaded = true
        true
    }

    override suspend fun remove() = mutex.withLock {
        withContext(io) { runCatching { file.delete() } }
        _photo.value = null
        loaded = true
    }

    override suspend fun clearLocal() = remove()

    /** The stored JPEG, for upload. Null when there is no photo. */
    suspend fun jpegBytes(): ByteArray? = withContext(io) {
        runCatching { file.takeIf { it.exists() }?.readBytes() }.getOrNull()
    }

    /** Stores a JPEG fetched from the server (already square and small). False if it isn't a picture. */
    suspend fun setJpeg(bytes: ByteArray): Boolean = mutex.withLock {
        val bitmap = withContext(io) {
            runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { file.writeBytes(bytes) }
            }.getOrNull()
        } ?: return@withLock false
        _photo.value = bitmap
        loaded = true
        true
    }

    /** Reads the image at a reasonable size. Android 9+ also turns it the right way up. */
    private fun decode(uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = sampleSize(info.size.width, info.size.height, SIZE_PX)
            decoder.setTargetSize(info.size.width / scale, info.size.height / scale)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, SIZE_PX) }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    companion object {
        const val SIZE_PX = 512
        private const val JPEG_QUALITY = 85
        private const val FILE_NAME = "profile_photo.jpg"

        /** Largest power of two that keeps the shorter side at least [target]. Pure, for tests. */
        internal fun sampleSize(width: Int, height: Int, target: Int): Int {
            var sample = 1
            val shorter = min(width, height)
            while (shorter / (sample * 2) >= target) sample *= 2
            return max(sample, 1)
        }

        /** The centre square, scaled to [size]. */
        private fun cropSquare(source: Bitmap, size: Int): Bitmap {
            val side = min(source.width, source.height)
            val x = (source.width - side) / 2
            val y = (source.height - side) / 2
            val square = Bitmap.createBitmap(source, x, y, side, side)
            return if (side == size) square else Bitmap.createScaledBitmap(square, size, size, true)
        }
    }
}
