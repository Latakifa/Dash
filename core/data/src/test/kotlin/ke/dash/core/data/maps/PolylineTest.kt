package ke.dash.core.data.maps

import ke.dash.core.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PolylineTest {
    @Test fun decodesTheReferenceExample() {
        // From the format's documentation.
        val points = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")!!
        assertEquals(3, points.size)
        assertEquals(GeoPoint(38.5, -120.2), points[0])
        assertEquals(GeoPoint(40.7, -120.95), points[1])
        assertEquals(43.252, points[2].latitude, 1e-9)
        assertEquals(-126.453, points[2].longitude, 1e-9)
    }

    @Test fun emptyIsNoPoints() = assertEquals(emptyList<GeoPoint>(), Polyline.decode(""))

    @Test fun cutOffOrJunkIsNull() {
        assertNull(Polyline.decode("_p~iF~ps|U_ulL"))
        assertNull(Polyline.decode("_p~iF~ps|U ulLnnqC"))
    }
}
