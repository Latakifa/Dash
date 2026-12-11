package ke.dash.customer.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ke.dash.customer.BuildConfig
import ke.dash.maps.osm.MapConfig

@Module
@InstallIn(SingletonComponent::class)
object MapConfigModule {
    /** Values come from local.properties (gitignored) via BuildConfig. */
    @Provides
    fun mapConfig() = MapConfig(
        styleUrl = BuildConfig.MAPLIBRE_STYLE_URL,
        apiKey = BuildConfig.MAPLIBRE_API_KEY,
        darkStyleUrl = BuildConfig.MAPLIBRE_STYLE_URL_DARK,
    )
}
