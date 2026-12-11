package ke.dash.core.data.maps.places

import ke.dash.core.model.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceIndexTest {
    private val town = GeoPoint(-0.7196, 37.1526)

    private val entries = listOf(
        PlaceEntry("osm-1", "Murang'a", "Village & town", -0.7210, 37.1520),
        PlaceEntry("osm-2", "Kenol", "Village & town", -0.9930, 37.1400),
        PlaceEntry("osm-3", "Murang'a Level 5 Hospital", "Health", -0.7160, 37.1500),
        PlaceEntry("osm-4", "Rubis", "Fuel", -0.7230, 37.1550),
        PlaceEntry("osm-5", "Rubis", "Fuel", -0.9920, 37.1410),
        PlaceEntry("osm-6", "Mukuyu Bus Station", "Stage & transport", -0.7300, 37.1600),
        PlaceEntry("osm-7", "Kenol Road", "Road", -0.9000, 37.1450),
        // The same hospital again, from the second source: dropped.
        PlaceEntry("ovt-1", "Muranga Level 5 Hospital", "Health", -0.7161, 37.1501),
        PlaceEntry("ovt-2", "The Dalton Grand Hotel", "Hotel & lodging", -0.7190, 37.1530),
    )
    private val index = PlaceIndex(entries)

    private fun names(query: String) = index.search(query, town).map { it.name }

    @Test fun apostropheAndCaseDoNotMatter() {
        assertEquals("Murang'a", names("MURANGA").first())
        assertEquals("Murang'a", names("murang'a").first())
    }

    @Test fun partialWordsAndOneTypoMatch() {
        assertTrue("The Dalton Grand Hotel" in names("dalt"))
        assertTrue("The Dalton Grand Hotel" in names("daltn"))
    }

    @Test fun kindWordsFindTheGroupInEnglishAndSwahili() {
        assertEquals(listOf("Murang'a Level 5 Hospital"), names("hospitali"))
        assertTrue("Mukuyu Bus Station" in names("stage"))
    }

    @Test fun duplicatesAcrossSourcesAreDropped() {
        assertEquals(1, names("level 5").size)
        assertEquals(entries.size - 1, index.size)
    }

    @Test fun repeatedNamesGetTheirArea() {
        val rubis = names("rubis")
        assertEquals(listOf("Rubis · Murang'a", "Rubis · Kenol"), rubis) // nearest first
    }

    @Test fun townBeatsRoadOfTheSameName() {
        assertEquals("Kenol", names("kenol").first())
    }

    @Test fun emptyQuerySuggestsUsefulPlacesNearby() {
        val suggestions = index.search("", town)
        assertFalse(suggestions.any { it.name == "Kenol Road" })
        assertEquals("The Dalton Grand Hotel", suggestions.first().name)
    }

    @Test fun unknownWordsFindNothing() {
        assertTrue(names("zzzz").isEmpty())
    }

    @Test fun reverseNamesTheSpotOrTheNearestTown() {
        val tapped = GeoPoint(-0.71905, 37.15302) // a few metres from the hotel
        assertEquals("The Dalton Grand Hotel", index.reverse(tapped)?.name)
        assertEquals(tapped, index.reverse(tapped)?.location)
        assertEquals("Near Murang'a", index.reverse(GeoPoint(-0.7400, 37.1700))?.name)
        assertNull(index.reverse(GeoPoint(-1.2864, 36.8172))) // Nairobi: nothing we know nearby
    }

    @Test fun withinEditsIsBounded() {
        assertTrue(PlaceIndex.withinEdits("kangma", "kangema", 1))
        assertFalse(PlaceIndex.withinEdits("kenol", "sagana", 2))
    }
}
