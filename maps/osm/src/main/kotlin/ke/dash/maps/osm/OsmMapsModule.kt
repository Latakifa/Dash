package ke.dash.maps.osm

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ke.dash.core.maps.DashMapRenderer

/** :app must also provide a [MapConfig]. */
@Module
@InstallIn(SingletonComponent::class)
abstract class OsmMapsModule {
    @Binds abstract fun dashMapRenderer(impl: MapLibreDashMapRenderer): DashMapRenderer
}
