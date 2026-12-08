package ke.dash.core.data.auth

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EncryptedTokenStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val dataStore = PreferenceDataStoreFactory.create(scope = scope.backgroundScope) {
        tmp.newFile("session.preferences_pb").also { it.delete() }
    }
    private val store = EncryptedTokenStore(dataStore, XorTestCipher(), JvmBase64Codec(), dispatcher)
    private val key = stringPreferencesKey("auth_token")

    @Test fun roundTripsWithoutStoringPlaintext() = scope.runTest {
        store.save("secret-token")
        assertEquals("secret-token", store.token.first())
        val raw = dataStore.data.first()[key]!!
        assertFalse(raw.contains("secret-token"))
    }

    @Test fun clearRemovesToken() = scope.runTest {
        store.save("secret-token")
        store.clear()
        assertNull(store.token.first())
    }

    @Test fun tamperedValueReadsAsSignedOut() = scope.runTest {
        dataStore.edit { it[key] = "not-valid-base64-or-ciphertext!!" }
        assertNull(store.token.first())
    }
}
