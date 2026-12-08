package ke.dash.core.maps

import androidx.compose.foundation.layout.PaddingValues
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
    val zoom: Double = 13.0,
    /**
     * The map moves to [camera]/[zoom] when first shown and whenever this id changes,
     * so features can re-centre on the same point (e.g. a "my location" button).
     */
    val cameraRequestId: Long = 0,
    /** Drawn as a "you are here" dot. Null hides it. */
    val userLocation: GeoPoint? = null,
    val markers: List<GeoPoint> = emptyList(),
    val route: Route? = null,
)

/** Implemented by a map provider module (e.g. :maps:osm) and supplied by :app. */
interface DashMapRenderer {
    /**
     * [contentPadding] is the area covered by the feature's overlays (search bars, sheets).
     * Attribution and map controls are kept inside it so they are never hidden.
     */
    @Composable
    fun Render(state: DashMapState, modifier: Modifier, contentPadding: PaddingValues)
}

val LocalDashMapRenderer = staticCompositionLocalOf<DashMapRenderer> {
    error("No DashMapRenderer provided. :app must provide one via LocalDashMapRenderer.")
}

/** The only map composable features should use. */
@Composable
fun DashMap(state: DashMapState, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues()) {
    LocalDashMapRenderer.current.Render(state, modifier, contentPadding)
}
