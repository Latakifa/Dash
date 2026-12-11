package ke.dash.core.data.supabase

import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.core.data.auth.TokenStore
import ke.dash.core.data.auth.VerifyOtpResult
import ke.dash.core.model.PhoneNumber
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Gives other repositories a valid access token for calls to the Dash database. */
interface SessionProvider {
    /** The signed-in user's id, or null when signed out. */
    val userId: Flow<String?>

    /** A token valid for at least a minute, refreshed when needed. Null when signed out or offline. */
    suspend fun accessToken(): String?
}

/** Phone sign-in with Supabase Auth. The session is kept encrypted in [TokenStore]. */
@Singleton
class SupabaseAuthRepository internal constructor(
    private val api: SupabaseAuthApi,
    private val tokenStore: TokenStore,
    private val nowEpochSeconds: () -> Long,
) : AuthRepository, SessionProvider {

    @Inject constructor(api: SupabaseAuthApi, tokenStore: TokenStore) :
        this(api, tokenStore, { System.currentTimeMillis() / 1000 })

    private val refreshLock = Mutex()

    private val session: Flow<SupabaseSession?> = tokenStore.token.map { SupabaseSession.decodeOrNull(it) }

    override val isSignedIn: Flow<Boolean> = session.map { it != null }.distinctUntilChanged()

    override val userId: Flow<String?> = session.map { it?.userId }.distinctUntilChanged()

    override suspend fun requestOtp(phone: PhoneNumber): OtpRequestResult =
        when (api.sendOtp(phone.e164)) {
            is ApiResult.Ok -> OtpRequestResult.Sent(resendAfterSeconds = RESEND_AFTER_SECONDS)
            // Too many requests, a number Auth refuses, or no network: the screen offers a retry.
            is ApiResult.HttpError, ApiResult.NetworkFailure -> OtpRequestResult.NetworkError
        }

    override suspend fun verifyOtp(phone: PhoneNumber, code: String): VerifyOtpResult =
        when (val result = api.verifyOtp(phone.e164, code)) {
            is ApiResult.Ok -> {
                val s = SupabaseSession.fromAuthResponse(result.body, nowEpochSeconds())
                if (s == null) {
                    VerifyOtpResult.NetworkError
                } else {
                    tokenStore.save(s.encode())
                    VerifyOtpResult.Success
                }
            }
            // Auth answers a wrong or expired code with a 4xx (403 "Token has expired or is invalid").
            is ApiResult.HttpError -> if (result.code in 400..499) VerifyOtpResult.InvalidCode else VerifyOtpResult.NetworkError
            ApiResult.NetworkFailure -> VerifyOtpResult.NetworkError
        }

    override suspend fun accessToken(): String? = refreshLock.withLock { currentOrRefreshed() }

    /** Called under [refreshLock], so two screens asking at once trigger one refresh, not two. */
    private suspend fun currentOrRefreshed(): String? {
        val current = session.first() ?: return null
        if (!current.expiresWithin(REFRESH_MARGIN_SECONDS, nowEpochSeconds())) return current.accessToken
        return when (val result = api.refresh(current.refreshToken)) {
            is ApiResult.Ok -> {
                val fresh = SupabaseSession.fromAuthResponse(result.body, nowEpochSeconds())
                fresh?.let { tokenStore.save(it.encode()) }
                fresh?.accessToken
            }
            is ApiResult.HttpError -> {
                // A refresh token Auth refuses (revoked, already used, account deleted) ends the session.
                if (result.code in 400..499) tokenStore.clear()
                null
            }
            ApiResult.NetworkFailure -> null
        }
    }

    override suspend fun signOut() {
        val current = session.first()
        tokenStore.clear()
        // Best effort: the phone is signed out either way; this also ends the session on the server.
        current?.let { api.logout(it.accessToken) }
    }

    companion object {
        /** Supabase sends at most one code a minute to the same number by default. */
        const val RESEND_AFTER_SECONDS = 60
        private const val REFRESH_MARGIN_SECONDS = 60L
    }
}
