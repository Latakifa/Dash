package ke.dash.core.data.auth

import ke.dash.core.data.BuildConfig
import ke.dash.core.model.PhoneNumber
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject

/** Stand-in until the backend exists. Accepts only [VALID_CODE] in debug builds. Delays mimic a slow 3G network. */
class FakeAuthRepository @Inject constructor(
    private val tokenStore: TokenStore,
) : AuthRepository {

    override val isSignedIn: Flow<Boolean> = tokenStore.token.map { it != null }

    override suspend fun requestOtp(phone: PhoneNumber): OtpRequestResult {
        delay(NETWORK_DELAY_MS)
        val devHint = if (BuildConfig.DEBUG) "Use $VALID_CODE" else null
        return OtpRequestResult.Sent(resendAfterSeconds = RESEND_AFTER_SECONDS, devHint = devHint)
    }

    override suspend fun verifyOtp(phone: PhoneNumber, code: String): VerifyOtpResult {
        delay(NETWORK_DELAY_MS)
        if (!BuildConfig.DEBUG && code == VALID_CODE) return VerifyOtpResult.InvalidCode
        if (code != VALID_CODE) return VerifyOtpResult.InvalidCode
        tokenStore.save("fake-${UUID.randomUUID()}")
        return VerifyOtpResult.Success
    }

    override suspend fun signOut() = tokenStore.clear()

    companion object {
        const val VALID_CODE = "123456"
        const val RESEND_AFTER_SECONDS = 30
        private const val NETWORK_DELAY_MS = 800L
    }
}
