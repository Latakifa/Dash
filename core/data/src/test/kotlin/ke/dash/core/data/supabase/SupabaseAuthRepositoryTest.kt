package ke.dash.core.data.supabase

import app.cash.turbine.test
import ke.dash.core.data.auth.InMemoryTokenStore
import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.core.data.auth.VerifyOtpResult
import ke.dash.core.model.KenyanPhoneNumber
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseAuthRepositoryTest {
    private val api = ScriptedAuthApi()
    private val tokens = InMemoryTokenStore()
    private var now = 1_000_000L
    private val repo = SupabaseAuthRepository(api, tokens) { now }
    private val phone = KenyanPhoneNumber.parse("0712345678")!!

    @Test fun sendsTheE164NumberAndWaitsAMinuteBeforeResend() = runTest {
        val result = repo.requestOtp(phone)
        assertEquals(OtpRequestResult.Sent(resendAfterSeconds = 60), result)
        assertEquals("+254712345678", api.lastPhone)
    }

    @Test fun refusedOrUnreachableSendIsANetworkError() = runTest {
        api.next = ApiResult.HttpError(429, "{}")
        assertEquals(OtpRequestResult.NetworkError, repo.requestOtp(phone))
        api.next = ApiResult.NetworkFailure
        assertEquals(OtpRequestResult.NetworkError, repo.requestOtp(phone))
    }

    @Test fun rightCodeStoresTheSessionAndSignsIn() = runTest {
        repo.isSignedIn.test {
            assertEquals(false, awaitItem())
            api.next = ApiResult.Ok(session(access = "a1", refresh = "r1", expiresIn = 3600))
            assertEquals(VerifyOtpResult.Success, repo.verifyOtp(phone, "123456"))
            assertEquals(true, awaitItem())
        }
        assertEquals("a1", repo.accessToken())
        assertEquals("u-1", SupabaseSession.decodeOrNull(tokens.token.value)!!.userId)
    }

    @Test fun wrongCodeIsInvalidAndStoresNothing() = runTest {
        api.next = ApiResult.HttpError(403, """{"code":"otp_expired"}""")
        assertEquals(VerifyOtpResult.InvalidCode, repo.verifyOtp(phone, "000000"))
        assertNull(tokens.token.value)
    }

    @Test fun serverErrorOnVerifyIsANetworkError() = runTest {
        api.next = ApiResult.HttpError(500, "")
        assertEquals(VerifyOtpResult.NetworkError, repo.verifyOtp(phone, "123456"))
    }

    @Test fun nearlyExpiredTokenIsRefreshed() = runTest {
        signIn(expiresIn = 3600)
        now += 3600 - 30 // inside the 60 s margin
        api.next = ApiResult.Ok(session(access = "a2", refresh = "r2", expiresIn = 3600))
        assertEquals("a2", repo.accessToken())
        assertEquals("r1", api.lastRefreshToken)
        assertEquals("a2", repo.accessToken()) // fresh now: no second refresh
        assertEquals(1, api.refreshCalls)
    }

    @Test fun refusedRefreshSignsOut() = runTest {
        signIn(expiresIn = 3600)
        now += 4000
        api.next = ApiResult.HttpError(400, """{"code":"refresh_token_not_found"}""")
        assertNull(repo.accessToken())
        assertNull(tokens.token.value)
    }

    @Test fun offlineRefreshKeepsTheSession() = runTest {
        signIn(expiresIn = 3600)
        now += 4000
        api.next = ApiResult.NetworkFailure
        assertNull(repo.accessToken())
        assertTrue(tokens.token.value != null)
    }

    @Test fun leftoverFakeTokenReadsAsSignedOut() = runTest {
        tokens.save("fake-1234")
        repo.isSignedIn.test { assertEquals(false, awaitItem()) }
        assertNull(repo.accessToken())
    }

    @Test fun signOutClearsEvenWhenLogoutFails() = runTest {
        signIn(expiresIn = 3600)
        api.next = ApiResult.NetworkFailure
        repo.signOut()
        assertNull(tokens.token.value)
        assertEquals("a1", api.lastLogoutToken)
    }

    private suspend fun signIn(expiresIn: Long) {
        api.next = ApiResult.Ok(session(access = "a1", refresh = "r1", expiresIn = expiresIn))
        assertEquals(VerifyOtpResult.Success, repo.verifyOtp(phone, "123456"))
    }

    /** The shape Supabase Auth returns from /verify and /token (trimmed). */
    private fun session(access: String, refresh: String, expiresIn: Long) = """
        {"access_token":"$access","token_type":"bearer","expires_in":$expiresIn,
         "expires_at":${now + expiresIn},"refresh_token":"$refresh",
         "user":{"id":"u-1","phone":"254712345678","role":"authenticated"}}
    """.trimIndent()
}

private class ScriptedAuthApi : SupabaseAuthApi {
    var next: ApiResult = ApiResult.Ok("{}")
    var lastPhone: String? = null
    var lastRefreshToken: String? = null
    var lastLogoutToken: String? = null
    var refreshCalls = 0

    override suspend fun sendOtp(phoneE164: String): ApiResult { lastPhone = phoneE164; return next }
    override suspend fun verifyOtp(phoneE164: String, code: String): ApiResult { lastPhone = phoneE164; return next }
    override suspend fun refresh(refreshToken: String): ApiResult {
        refreshCalls++; lastRefreshToken = refreshToken; return next
    }
    override suspend fun logout(accessToken: String): ApiResult { lastLogoutToken = accessToken; return next }
}
