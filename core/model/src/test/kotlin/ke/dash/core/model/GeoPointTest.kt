package ke.dash.core.model

import org.junit.Assert.assertThrows
import org.junit.Test

class GeoPointTest {
    @Test
    fun rejectsOutOfRangeLatitude() {
        assertThrows(IllegalArgumentException::class.java) { GeoPoint(91.0, 0.0) }
    }

    @Test
    fun acceptsNairobi() {
        GeoPoint.NairobiCbd
    }
}
