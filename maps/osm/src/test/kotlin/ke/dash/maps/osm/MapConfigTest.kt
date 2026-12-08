package ke.dash.maps.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapConfigTest {
    @Test fun blankUsesFallback() = assertNull(MapConfig("", "").resolvedStyleUrl())

    @Test fun substitutesKey() = assertEquals(
        "https://tiles.example.com/style.json?key=abc",
        MapConfig("https://tiles.example.com/style.json?key={key}", " abc ").resolvedStyleUrl(),
    )

    @Test fun missingKeyForPlaceholderUsesFallback() =
        assertNull(MapConfig("https://tiles.example.com/style.json?key={key}", "").resolvedStyleUrl())

    @Test fun rejectsCleartext() = assertNull(MapConfig("http://tiles.example.com/style.json", "").resolvedStyleUrl())

    @Test fun rejectsOsmfTileServerAndNominatim() {
        assertNull(MapConfig("https://tile.openstreetmap.org/{z}/{x}/{y}.png", "").resolvedStyleUrl())
        assertNull(MapConfig("https://nominatim.openstreetmap.org/search", "").resolvedStyleUrl())
    }

    @Test fun keepsUrlWithoutPlaceholder() = assertEquals(
        "https://tiles.example.com/styles/liberty",
        MapConfig("https://tiles.example.com/styles/liberty", "").resolvedStyleUrl(),
    )
}
