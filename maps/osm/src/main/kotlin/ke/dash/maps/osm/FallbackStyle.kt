package ke.dash.maps.osm

/** Tile-less style used when no MAPLIBRE_STYLE_URL is configured: plain background, overlays still work. */
internal object FallbackStyle {
    fun json(dark: Boolean): String {
        val bg = if (dark) "#10261C" else "#E8EFEA"
        return """{"version":8,"name":"dash-fallback","sources":{},"layers":[{"id":"bg","type":"background","paint":{"background-color":"$bg"}}]}"""
    }
}
