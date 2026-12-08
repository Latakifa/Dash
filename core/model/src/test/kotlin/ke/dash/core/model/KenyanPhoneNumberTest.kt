package ke.dash.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KenyanPhoneNumberTest {
    @Test fun acceptsCommonFormats() {
        listOf("0712345678", "712345678", "254712345678", "+254712345678", "+254 712 345 678", "0712-345-678")
            .forEach { assertEquals(it, "+254712345678", KenyanPhoneNumber.parse(it)?.e164) }
    }

    @Test fun accepts01Prefix() = assertEquals("+254110123456", KenyanPhoneNumber.parse("0110123456")?.e164)

    @Test fun rejectsNonMobileOrWrongLength() {
        listOf("", "0212345678", "71234567", "07123456789", "255712345678", "abc").forEach {
            assertNull(it, KenyanPhoneNumber.parse(it))
        }
    }

    @Test fun formatsForDisplay() =
        assertEquals("+254 712 345 678", KenyanPhoneNumber.parse("0712345678")!!.formatted())
}
