package ke.dash.core.data.trip

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route
import org.junit.Assert.assertEquals
import org.junit.Test

class RouteProgressTest {
    private val a = GeoPoint(-0.7200, 37.1500)
    private val b = GeoPoint(-0.7200, 37.1600)
    private val c = GeoPoint(-0.7300, 37.1600)
    private val route = Route(a, c, 2_200, 400, listOf(a, b, c))

    @Test fun startMiddleAndEnd() {
        assertEquals(0f, route.progressOf(a), 0.01f)
        assertEquals(0.5f, route.progressOf(b), 0.02f)
        assertEquals(1f, route.progressOf(c), 0.01f)
    }

    @Test fun aPointBesideTheRoadCountsWhereItIsAlongIt() {
        // A quarter of the way, a little off the road.
        assertEquals(0.25f, route.progressOf(GeoPoint(-0.7203, 37.1550)), 0.03f)
    }
}
