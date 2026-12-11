package ke.dash.core.data.safety

import ke.dash.core.model.EmergencyContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class EmergencyContactsTest {
    @Test fun kenyanNumbersAreNormalised() {
        assertEquals("+254712345678", DataStoreEmergencyContacts.normalizePhone("0712 345 678"))
        assertEquals("+254712345678", DataStoreEmergencyContacts.normalizePhone("+254 712-345-678"))
    }

    @Test fun otherNumbersKeepTheirDigits() {
        assertEquals("+447700900123", DataStoreEmergencyContacts.normalizePhone("+44 7700 900123"))
        assertEquals("0202222181", DataStoreEmergencyContacts.normalizePhone("020 2222181"))
        assertNull(DataStoreEmergencyContacts.normalizePhone("12"))
        assertNull(DataStoreEmergencyContacts.normalizePhone("call mum"))
    }

    @Test fun atMostThreeAndNoDuplicates() {
        var list = emptyList<EmergencyContact>()
        for (i in 1..3) list = DataStoreEmergencyContacts.addContact(list, EmergencyContact("$i", "P$i", "+25471234567$i"))
        val full = list
        assertSame(full, DataStoreEmergencyContacts.addContact(full, EmergencyContact("4", "P4", "+254712345674")))
        val renamed = DataStoreEmergencyContacts.addContact(full, EmergencyContact("x", "Mum", "+254712345671"))
        assertEquals(3, renamed.size)
        assertEquals("Mum", renamed.first().name)
    }

    @Test fun blankNameFallsBackToTheNumber() {
        assertEquals("+254712345678", DataStoreEmergencyContacts.cleanName("  ", "+254712345678"))
    }
}
