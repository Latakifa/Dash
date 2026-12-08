package ke.dash.core.data.auth

import ke.dash.core.model.PhoneNumber
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    /** True while a session token is stored. */
    val isSignedIn: Flow<Boolean>

    suspend fun requestOtp(phone: PhoneNumber): OtpRequestResult

    suspend fun verifyOtp(phone: PhoneNumber, code: String): VerifyOtpResult

    suspend fun signOut()
}

sealed interface OtpRequestResult {
    /** [devHint] is only set by fake/test backends (e.g. "Use 123456"). */
    data class Sent(val resendAfterSeconds: Int, val devHint: String? = null) : OtpRequestResult
    data object NetworkError : OtpRequestResult
}

sealed interface VerifyOtpResult {
    data object Success : VerifyOtpResult
    data object InvalidCode : VerifyOtpResult
    data object NetworkError : VerifyOtpResult
}
