package ke.dash.core.data.auth

import app.cash.turbine.test
import ke.dash.core.model.KenyanPhoneNumber
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeAuthRepositoryTest {
    private val tokens = InMemoryTokenStore()
    private val repo = FakeAuthRepository(tokens)
    private val phone = KenyanPhoneNumber.parse("0712345678")!!

    @Test fun requestOtpReturnsHint() = runTest {
        val result = repo.requestOtp(phone)
        assertTrue(result is OtpRequestResult.Sent)
        assertEquals("Use 123456", (result as OtpRequestResult.Sent).devHint)
    }

    @Test fun wrongCodeIsRejectedAndStoresNothing() = runTest {
        assertEquals(VerifyOtpResult.InvalidCode, repo.verifyOtp(phone, "000000"))
        assertEquals(null, tokens.token.value)
    }

    @Test fun correctCodeSignsInAndSignOutClears() = runTest {
        repo.isSignedIn.test {
            assertEquals(false, awaitItem())
            assertEquals(VerifyOtpResult.Success, repo.verifyOtp(phone, "123456"))
            assertEquals(true, awaitItem())
            repo.signOut()
            assertEquals(false, awaitItem())
        }
    }
}
