@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.auth

import androidx.lifecycle.SavedStateHandle
import ke.dash.feature.auth.otp.OtpError
import ke.dash.feature.auth.otp.OtpViewModel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OtpViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val repo = TestAuthRepository()

    private fun vm(resend: Int = 30) = OtpViewModel(
        SavedStateHandle(mapOf("phone" to "+254712345678", "resendAfterSeconds" to resend, "devHint" to "Use 123456")),
        repo,
    )

    @Test fun showsFormattedPhoneAndHint() {
        val vm = vm()
        assertEquals("+254 712 345 678", vm.state.value.phoneFormatted)
        assertEquals("Use 123456", vm.state.value.devHint)
    }

    @Test fun correctCodeVerifiesAutomatically() = runTest(main.dispatcher) {
        val vm = vm()
        vm.onCodeChange("123456")
        assertTrue(vm.state.value.isVerifying)
        advanceTimeBy(600)
        assertTrue(vm.state.value.verified)
        assertTrue(repo.isSignedIn.value)
    }

    @Test fun wrongCodeClearsInputAndKeepsError() = runTest(main.dispatcher) {
        val vm = vm()
        vm.onCodeChange("000000")
        advanceTimeBy(600)
        assertEquals(OtpError.Invalid, vm.state.value.error)
        assertEquals("", vm.state.value.code)
        vm.onCodeChange("") // text field echoing the cleared value must not hide the error
        assertEquals(OtpError.Invalid, vm.state.value.error)
        assertFalse(vm.state.value.verified)
    }

    @Test fun ignoresNonDigitsAndExtraDigits() {
        val vm = vm()
        vm.onCodeChange("12a3")
        assertEquals("123", vm.state.value.code)
    }

    @Test fun resendUnlocksAfterCountdown() = runTest(main.dispatcher) {
        val vm = vm(resend = 3)
        runCurrent()
        assertEquals(3, vm.state.value.resendInSeconds)
        assertFalse(vm.state.value.canResend)
        vm.resend() // ignored while counting down
        advanceTimeBy(3_100)
        assertTrue(vm.state.value.canResend)
        vm.resend()
        advanceTimeBy(600)
        assertEquals(1, repo.requestedFor.size)
        assertEquals(30, vm.state.value.resendInSeconds)
        advanceUntilIdle()
    }
}
