package ke.dash.core.data.supabase

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Signed-in calls to the Dash database and file storage. Every call carries the person's
 * access token, so Row Level Security and the server functions decide what it may do.
 * Signed out or offline: [ApiResult.NetworkFailure], and callers try again later.
 */
@Singleton
class SupabaseRest internal constructor(
    private val client: OkHttpClient,
    private val config: SupabaseConfig,
    private val sessions: SessionProvider,
) {
    /** Only built when SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY are set (see DataProviders). */
    @Inject constructor(client: OkHttpClient, sessions: SessionProvider) :
        this(client, requireNotNull(SupabaseConfig.fromBuildConfig) { "Supabase is not configured" }, sessions)

    /** POST /rest/v1/rpc/<function>: one of the server functions in supabase/migrations. */
    suspend fun rpc(function: String, args: JsonObject): ApiResult =
        text(url("rest/v1/rpc/$function")) { post(args.toString().toRequestBody(JSON)) }

    /** POST /functions/v1/<name>: one of the Edge Functions in supabase/functions. */
    suspend fun function(name: String, body: JsonObject): ApiResult =
        text(url("functions/v1/$name")) { post(body.toString().toRequestBody(JSON)) }

    /** GET /rest/v1/<table>?…: rows the person may read. */
    suspend fun select(table: String, query: Map<String, String>): ApiResult {
        val url = url("rest/v1/$table").newBuilder()
            .apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        return text(url) { get() }
    }

    /** Creates or replaces a file in a bucket. */
    suspend fun upload(bucket: String, path: String, bytes: ByteArray, contentType: String): ApiResult =
        text(objectUrl("storage/v1/object/$bucket", path)) {
            header("x-upsert", "true").post(bytes.toRequestBody(contentType.toMediaType()))
        }

    /** A private file the person may read; null when it can't be fetched. */
    suspend fun download(bucket: String, path: String): ByteArray? {
        val reply = send(objectUrl("storage/v1/object/authenticated/$bucket", path), MAX_FILE_BYTES) { get() }
        return reply?.takeIf { it.ok }?.body
    }

    suspend fun delete(bucket: String, path: String): ApiResult =
        text(objectUrl("storage/v1/object/$bucket", path)) { delete() }

    private fun url(path: String): HttpUrl = config.baseUrl.newBuilder().addPathSegments(path).build()

    private fun objectUrl(prefix: String, path: String): HttpUrl =
        config.baseUrl.newBuilder().addPathSegments(prefix).addPathSegments(path).build()

    private suspend fun text(url: HttpUrl, configure: Request.Builder.() -> Request.Builder): ApiResult {
        val reply = send(url, MAX_TEXT_BYTES, configure) ?: return ApiResult.NetworkFailure
        val body = reply.body.decodeToString()
        return if (reply.ok) ApiResult.Ok(body) else ApiResult.HttpError(reply.code, body)
    }

    /** Null when signed out, offline or the call fails on the way. */
    private suspend fun send(url: HttpUrl, maxBytes: Long, configure: Request.Builder.() -> Request.Builder): Reply? {
        val token = sessions.accessToken() ?: return null
        val request = Request.Builder()
            .url(url)
            .header("apikey", config.publishableKey)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .configure()
            .build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    val reply = try {
                        response.use { Reply(it.code, it.peekBody(maxBytes).bytes()) }
                    } catch (e: IOException) {
                        null
                    }
                    if (cont.isActive) cont.resume(reply)
                }
            })
        }
    }

    private class Reply(val code: Int, val body: ByteArray) {
        val ok: Boolean get() = code in 200..299
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val MAX_TEXT_BYTES = 256L * 1024
        const val MAX_FILE_BYTES = 2L * 1024 * 1024
    }
}
