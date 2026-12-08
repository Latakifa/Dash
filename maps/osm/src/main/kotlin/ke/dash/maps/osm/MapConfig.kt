package ke.dash.maps.osm

/**
 * Map style settings, supplied by :app from local.properties (never committed).
 * [styleUrl] may contain a `{key}` placeholder that is replaced with [apiKey].
 */
data class MapConfig(val styleUrl: String, val apiKey: String) {

    /** The HTTPS style URL to load, or null to use the offline fallback style. */
    fun resolvedStyleUrl(): String? {
        val url = styleUrl.trim().replace("{key}", apiKey.trim())
        return when {
            url.isEmpty() || "{key}" in styleUrl && apiKey.isBlank() -> null
            !url.startsWith("https://") -> null // HTTPS only
            BLOCKED_HOSTS.any { url.contains(it, ignoreCase = true) } -> null
            else -> url
        }
    }

    private companion object {
        // OSMF tile servers and public Nominatim are not for app traffic (usage policy).
        val BLOCKED_HOSTS = listOf("tile.openstreetmap.org", "nominatim.openstreetmap.org")
    }
}
