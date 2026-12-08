package ke.dash.core.maps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route

/** Everything a feature may ask the map to show. Provider-agnostic. */
@Immutable
data class DashMapState(
    val camera: GeoPoint = GeoPoint.NairobiCbd,
    val zoom: Double = 15.0,
    val showUserLocation: Boolean = false,
    val markers: List<GeoPoint> = emptyList(),
    val route: Route? = null,
)

/** Implemented by a map provider module (e.g. :maps:osm) and supplied by :app. */
interface DashMapRenderer {
    @Composable
    fun Render(state: DashMapState, modifier: Modifier)
}

val LocalDashMapRenderer = staticCompositionLocalOf<DashMapRenderer> {
    error("No DashMapRenderer provided. :app must provide one via LocalDashMapRenderer.")
}

/** The only map composable features should use. */
@Composable
fun DashMap(state: DashMapState, modifier: Modifier = Modifier) {
    LocalDashMapRenderer.current.Render(state, modifier)
}
