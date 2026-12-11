package ke.dash.maps.osm

/**
 * Map style settings, supplied by :app from local.properties (never committed).
 * Style URLs may contain a `{key}` placeholder that is replaced with [apiKey].
 * [darkStyleUrl] is used in dark mode; blank means the light style everywhere.
 */
data class MapConfig(val styleUrl: String, val apiKey: String, val darkStyleUrl: String = "") {

    /** The HTTPS style URL to load, or null to use the offline fallback style. */
    fun resolvedStyleUrl(dark: Boolean = false): String? =
        (if (dark) resolve(darkStyleUrl) else null) ?: resolve(styleUrl)

    private fun resolve(raw: String): String? {
        val url = raw.trim().replace("{key}", apiKey.trim())
        return when {
            url.isEmpty() || "{key}" in raw && apiKey.isBlank() -> null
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
