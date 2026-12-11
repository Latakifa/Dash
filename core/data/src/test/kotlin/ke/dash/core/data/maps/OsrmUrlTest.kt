package ke.dash.core.data.maps

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OsrmUrlTest {
    @Test fun httpsIsAlwaysAllowed() {
        assertNotNull(OsrmUrl.validate("https://routing.example.com", allowLocalCleartext = false))
    }

    @Test fun localHttpOnlyInDebug() {
        assertNotNull(OsrmUrl.validate("http://localhost:5000", allowLocalCleartext = true))
        assertNotNull(OsrmUrl.validate("http://127.0.0.1:5000/", allowLocalCleartext = true))
        assertNull(OsrmUrl.validate("http://localhost:5000", allowLocalCleartext = false))
    }

    @Test fun plainHttpToOtherHostsIsRefused() {
        assertNull(OsrmUrl.validate("http://192.168.1.20:5000", allowLocalCleartext = true))
        assertNull(OsrmUrl.validate("http://routing.example.com", allowLocalCleartext = true))
    }

    @Test fun blankOrCredentialsAreRefused() {
        assertNull(OsrmUrl.validate("", allowLocalCleartext = true))
        assertNull(OsrmUrl.validate("https://user:secret@routing.example.com", allowLocalCleartext = true))
    }
}
