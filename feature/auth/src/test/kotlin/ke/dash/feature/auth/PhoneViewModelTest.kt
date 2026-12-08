@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.auth

import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.feature.auth.navigation.OtpDestination
import ke.dash.feature.auth.phone.PhoneError
import ke.dash.feature.auth.phone.PhoneViewModel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PhoneViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val repo = TestAuthRepository()
    private val vm = PhoneViewModel(repo)

    @Test fun keepsDigitsOnlyAndStripsPastedCountryCode() {
        vm.onDigitsChange("+254 712-345-678")
        assertEquals("712345678", vm.state.value.digits)
        assertTrue(vm.state.value.canSubmit)
    }

    @Test fun leadingZeroIsDropped() {
        vm.onDigitsChange("0712345678")
        assertEquals("712345678", vm.state.value.digits)
        assertTrue(vm.state.value.canSubmit)
    }

    @Test fun invalidNumberShowsErrorWithoutCallingBackend() = runTest(main.dispatcher) {
        vm.onDigitsChange("212345678")
        vm.submit()
        advanceUntilIdle()
        assertEquals(PhoneError.Invalid, vm.state.value.error)
        assertTrue(repo.requestedFor.isEmpty())
    }

    @Test fun validNumberSendsOtpAndNavigatesOnce() = runTest(main.dispatcher) {
        vm.onDigitsChange("712345678")
        vm.submit()
        assertTrue(vm.state.value.isSubmitting)
        vm.submit() // double tap is ignored
        advanceUntilIdle()
        assertEquals(1, repo.requestedFor.size)
        assertEquals(OtpDestination("+254712345678", 30, "Use 123456"), vm.state.value.otpSent)
        assertFalse(vm.state.value.isSubmitting)
        vm.onNavigated()
        assertNull(vm.state.value.otpSent)
    }

    @Test fun networkErrorIsShown() = runTest(main.dispatcher) {
        repo.otpResult = OtpRequestResult.NetworkError
        vm.onDigitsChange("712345678")
        vm.submit()
        advanceUntilIdle()
        assertEquals(PhoneError.Network, vm.state.value.error)
    }
}
