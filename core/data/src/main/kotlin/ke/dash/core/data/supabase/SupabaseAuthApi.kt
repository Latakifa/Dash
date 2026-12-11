package ke.dash.core.data.supabase

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
import kotlin.coroutines.resume

/** The four Supabase Auth calls Dash uses. Separate from the repository so tests can fake it. */
interface SupabaseAuthApi {
    suspend fun sendOtp(phoneE164: String): ApiResult
    suspend fun verifyOtp(phoneE164: String, code: String): ApiResult
    suspend fun refresh(refreshToken: String): ApiResult
    suspend fun logout(accessToken: String): ApiResult
}

sealed interface ApiResult {
    data class Ok(val body: String) : ApiResult
    data class HttpError(val code: Int, val body: String) : ApiResult
    data object NetworkFailure : ApiResult
}

class HttpSupabaseAuthApi internal constructor(
    private val client: OkHttpClient,
    private val config: SupabaseConfig,
) : SupabaseAuthApi {

    /** Only built when SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY are set (see DataProviders). */
    @Inject constructor(client: OkHttpClient) :
        this(client, requireNotNull(SupabaseConfig.fromBuildConfig) { "Supabase is not configured" })

    override suspend fun sendOtp(phoneE164: String) =
        post("otp", buildJsonObject { put("phone", phoneE164) }.toString())

    override suspend fun verifyOtp(phoneE164: String, code: String) =
        post("verify", buildJsonObject { put("type", "sms"); put("phone", phoneE164); put("token", code) }.toString())

    override suspend fun refresh(refreshToken: String) =
        post("token", buildJsonObject { put("refresh_token", refreshToken) }.toString(),
             query = "grant_type" to "refresh_token")

    override suspend fun logout(accessToken: String) = post("logout", "{}", bearer = accessToken)

    private suspend fun post(
        path: String,
        json: String,
        bearer: String? = null,
        query: Pair<String, String>? = null,
    ): ApiResult {
        val url: HttpUrl = config.baseUrl.newBuilder()
            .addPathSegments("auth/v1/$path")
            .apply { query?.let { addQueryParameter(it.first, it.second) } }
            .build()
        val request = Request.Builder()
            .url(url)
            .header("apikey", config.publishableKey)
            .header("Accept", "application/json")
            .apply { bearer?.let { header("Authorization", "Bearer $it") } }
            .post(json.toRequestBody(JSON))
            .build()
        return execute(request)
    }

    /** Enqueued so cancelling the coroutine cancels the call. Never throws: failures become [ApiResult]. */
    private suspend fun execute(request: Request): ApiResult = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resume(ApiResult.NetworkFailure)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use {
                        val body = it.peekBody(MAX_BODY_BYTES).string()
                        if (it.isSuccessful) ApiResult.Ok(body) else ApiResult.HttpError(it.code, body)
                    }
                } catch (e: IOException) {
                    ApiResult.NetworkFailure
                }
                if (cont.isActive) cont.resume(result)
            }
        })
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val MAX_BODY_BYTES = 256L * 1024
    }
}
