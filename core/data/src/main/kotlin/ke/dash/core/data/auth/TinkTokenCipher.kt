package ke.dash.core.data.auth

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AES-256-GCM via Tink. The keyset lives in its own SharedPreferences file, wrapped by a
 * non-exportable Android Keystore master key. Created lazily (Keystore is slow on low-end phones);
 * callers already run on the IO dispatcher.
 */
@Singleton
class TinkTokenCipher @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : TokenCipher {

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray =
        aead.encrypt(plaintext, associatedData)

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray =
        aead.decrypt(ciphertext, associatedData)

    private companion object {
        const val KEYSET_NAME = "dash_token_keyset"
        const val KEYSET_PREFS = "dash_crypto_prefs"
        const val MASTER_KEY_URI = "android-keystore://dash_token_master_key"
    }
}
