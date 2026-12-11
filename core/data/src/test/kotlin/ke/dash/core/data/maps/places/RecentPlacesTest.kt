package ke.dash.core.data.maps.places

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentPlacesTest {
    private fun place(id: String, name: String = id, lat: Double = -0.72) = Place(id, name, "", GeoPoint(lat, 37.15))

    @Test fun newestFirstAndCapped() {
        var list = emptyList<Place>()
        for (i in 1..7) list = DataStoreRecentPlaces.remember(list, place("p$i", lat = -0.72 - i * 0.01))
        assertEquals(listOf("p7", "p6", "p5", "p4", "p3"), list.map { it.id })
    }

    @Test fun pickingAgainMovesToTheTop() {
        val list = listOf(place("a"), place("b"), place("c"))
        assertEquals(listOf("c", "a", "b"), DataStoreRecentPlaces.remember(list, place("c")).map { it.id })
    }

    @Test fun sameSpotUnderAnotherIdIsReplaced() {
        val pin = Place("pin-1", "Near Kenol", "Pin on the map", GeoPoint(-0.9930, 37.1400))
        val again = Place("pin-2", "Near Kenol", "Pin on the map", GeoPoint(-0.9931, 37.1401))
        assertEquals(listOf("pin-2"), DataStoreRecentPlaces.remember(listOf(pin), again).map { it.id })
    }
}
