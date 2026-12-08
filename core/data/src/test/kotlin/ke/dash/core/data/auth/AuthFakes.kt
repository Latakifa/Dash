package ke.dash.core.data.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Base64

class InMemoryTokenStore : TokenStore {
    override val token: StateFlow<String?> get() = _token
    private val _token = MutableStateFlow<String?>(null)
    override suspend fun save(token: String) { _token.value = token }
    override suspend fun clear() { _token.value = null }
}

/** Reversible stand-in for Tink: XOR with a key, bound to the associated data. Test-only. */
class XorTestCipher : TokenCipher {
    private val key = 0x5A.toByte()
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) =
        associatedData.size.toByte().let { tag -> byteArrayOf(tag) + plaintext.map { (it.toInt() xor key.toInt()).toByte() } }
    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray {
        require(ciphertext.first() == associatedData.size.toByte()) { "associated data mismatch" }
        return ciphertext.drop(1).map { (it.toInt() xor key.toInt()).toByte() }.toByteArray()
    }
}

class JvmBase64Codec : Base64Codec {
    override fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    override fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)
}
