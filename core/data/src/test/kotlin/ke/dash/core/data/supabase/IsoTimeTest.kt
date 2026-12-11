package ke.dash.core.data.supabase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsoTimeTest {
    private val nineAm = 1_796_979_600_000L // 2026-12-11T09:00:00Z

    @Test fun readsPostgresTimestamps() {
        assertEquals(nineAm, IsoTime.parseMillis("2026-12-11T09:00:00+00:00"))
        assertEquals(nineAm + 123, IsoTime.parseMillis("2026-12-11T09:00:00.123456+00:00"))
        assertEquals(nineAm, IsoTime.parseMillis("2026-12-11T09:00:00Z"))
        assertEquals(nineAm, IsoTime.parseMillis("2026-12-11T12:00:00+03:00"))
        assertEquals(nineAm, IsoTime.parseMillis("2026-12-11 09:00:00"))
    }

    @Test fun anythingElseIsNull() {
        assertNull(IsoTime.parseMillis(null))
        assertNull(IsoTime.parseMillis("yesterday"))
    }
}
