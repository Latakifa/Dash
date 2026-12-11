package ke.dash.core.data.maps

import ke.dash.core.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class OsrmParserTest {
    private val murangaTown = GeoPoint(-0.7196, 37.1526)
    private val kenol = GeoPoint(-0.9500, 37.1333)

    // Trimmed from a real response of the local Kenya server (Murang'a Town → Kenol).
    private val ok = """
        {"code":"Ok","routes":[{"distance":33312.4,"duration":2041.6,"weight":2041.6,"legs":[],
         "geometry":{"type":"LineString","coordinates":[[37.15261,-0.71958],[37.1478,-0.7801],[37.1402,-0.8803],[37.13328,-0.95003]]}}],
         "waypoints":[]}
    """.trimIndent()

    @Test fun parsesDistanceDurationAndPath() {
        val route = OsrmParser.parse(ok, murangaTown, kenol)
        assertNotNull(route)
        route!!
        assertEquals(33312, route.distanceMeters)
        assertEquals(2042, route.durationSeconds)
        assertEquals(4, route.path.size)
        // GeoJSON is [lon, lat]; our GeoPoint is (lat, lon).
        assertEquals(-0.71958, route.path.first().latitude, 1e-9)
        assertEquals(37.15261, route.path.first().longitude, 1e-9)
    }

    @Test fun noRouteIsNull() {
        assertNull(OsrmParser.parse("""{"code":"NoRoute","message":"Impossible route","routes":[]}""", murangaTown, kenol))
    }

    @Test fun garbageIsNull() {
        assertNull(OsrmParser.parse("<html>502 Bad Gateway</html>", murangaTown, kenol))
    }

    @Test fun outOfRangeCoordinatesAreDropped() {
        val body = """{"code":"Ok","routes":[{"distance":10,"duration":5,"geometry":{"coordinates":[[37.1,-0.7],[500,500],[37.2,-0.8]]}}]}"""
        assertEquals(2, OsrmParser.parse(body, murangaTown, kenol)!!.path.size)
    }

    @Test fun longPathsAreThinnedKeepingEnds() {
        val path = List(5000) { i -> GeoPoint(-0.7 - i * 0.00005, 37.15) }
        val thinned = OsrmParser.thin(path, 1500)
        assertEquals(1500, thinned.size)
        assertEquals(path.first(), thinned.first())
        assertEquals(path.last(), thinned.last())
    }

    @Test fun coordinatesUseDotDecimalsInAnyLanguage() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY) // uses a comma decimal separator
            assertEquals("37.152600,-0.719600", murangaTown.lonLat())
        } finally {
            Locale.setDefault(previous)
        }
    }
}
