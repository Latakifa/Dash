package ke.dash.core.data.supabase

import ke.dash.core.data.BuildConfig
import ke.dash.core.data.maps.OsrmUrl
import okhttp3.HttpUrl

/**
 * Where the Supabase project lives. Both values come from local.properties (SUPABASE_URL,
 * SUPABASE_PUBLISHABLE_KEY). The publishable key is meant to ship in apps; Row Level
 * Security and the server functions decide what each signed-in person may do.
 */
class SupabaseConfig internal constructor(val baseUrl: HttpUrl, val publishableKey: String) {

    companion object {
        /** Null when either value is missing or the URL isn't HTTPS: the app then uses its fakes. */
        fun from(url: String, key: String, allowLocalCleartext: Boolean): SupabaseConfig? {
            val base = OsrmUrl.validate(url, allowLocalCleartext) ?: return null
            if (key.isBlank()) return null
            return SupabaseConfig(base, key.trim())
        }

        val fromBuildConfig: SupabaseConfig? by lazy {
            from(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY, allowLocalCleartext = BuildConfig.DEBUG)
        }
    }
}
