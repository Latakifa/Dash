package ke.dash.core.model

/** A Kenyan mobile number in E.164 form, e.g. "+254712345678". Create via [KenyanPhoneNumber.parse]. */
@JvmInline
value class PhoneNumber internal constructor(val e164: String) {
    /** "+254 712 345 678" */
    fun formatted(): String = "+254 ${e164.substring(4, 7)} ${e164.substring(7, 10)} ${e164.substring(10)}"
}

object KenyanPhoneNumber {
    /** Digits the user types after the fixed "+254" prefix (e.g. 712345678). */
    const val LOCAL_DIGITS = 9

    /**
     * Accepts 0712345678, 712345678, 254712345678 and +254712345678 (spaces, dashes and
     * brackets ignored). Kenyan mobile numbers start with 7 or 1 after the country code.
     */
    fun parse(input: String): PhoneNumber? {
        val digits = input.filter { it.isDigit() }
        val local = when {
            digits.length == 12 && digits.startsWith("254") -> digits.substring(3)
            digits.length == 10 && digits.startsWith("0") -> digits.substring(1)
            digits.length == 9 -> digits
            else -> return null
        }
        if (local.first() != '7' && local.first() != '1') return null
        return PhoneNumber("+254$local")
    }
}
