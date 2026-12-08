@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.auth

import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.core.data.auth.VerifyOtpResult
import ke.dash.core.model.PhoneNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

class MainDispatcherRule(val dispatcher: TestDispatcher = StandardTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

class TestAuthRepository : AuthRepository {
    override val isSignedIn = MutableStateFlow(false)
    var otpResult: OtpRequestResult = OtpRequestResult.Sent(resendAfterSeconds = 30, devHint = "Use 123456")
    val requestedFor = mutableListOf<PhoneNumber>()

    override suspend fun requestOtp(phone: PhoneNumber): OtpRequestResult {
        delay(500); requestedFor += phone; return otpResult
    }

    override suspend fun verifyOtp(phone: PhoneNumber, code: String): VerifyOtpResult {
        delay(500)
        return if (code == "123456") VerifyOtpResult.Success.also { isSignedIn.value = true } else VerifyOtpResult.InvalidCode
    }

    override suspend fun signOut() { isSignedIn.value = false }
}
