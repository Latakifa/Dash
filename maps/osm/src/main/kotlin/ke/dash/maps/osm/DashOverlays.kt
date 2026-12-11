package ke.dash.maps.osm

import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Route
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Dash's own layers (route, markers, "you are here", the rider's bike) drawn on top of any style. */
internal object DashOverlays {
    private const val ROUTE = "dash-route"
    private const val MARKERS = "dash-markers"
    private const val USER = "dash-user"
    private const val VEHICLE = "dash-vehicle"
    private const val FOREST = "#0B2B1E"
    private const val MINT = "#62E3A2"
    private const val BRAND = "#0E9F6E"
    private const val BRAND_DARK = "#067250"

    fun install(style: Style) {
        style.addSource(GeoJsonSource(ROUTE))
        style.addSource(GeoJsonSource(MARKERS))
        style.addSource(GeoJsonSource(USER))
        style.addSource(GeoJsonSource(VEHICLE))
        style.addLayer(
            LineLayer(ROUTE, ROUTE).withProperties(
                lineColor(BRAND), lineWidth(5f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            CircleLayer(MARKERS, MARKERS).withProperties(
                circleRadius(8f), circleColor(BRAND_DARK), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f),
            ),
        )
        style.addLayer(
            CircleLayer("$USER-halo", USER).withProperties(circleRadius(16f), circleColor("rgba(14,159,110,0.2)")),
        )
        style.addLayer(
            CircleLayer(USER, USER).withProperties(
                circleRadius(7f), circleColor(BRAND), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f),
            ),
        )
        // The bike: a dark disc with a mint ring and centre, so it stands out from the pickup and stop markers.
        style.addLayer(
            CircleLayer(VEHICLE, VEHICLE).withProperties(
                circleRadius(11f), circleColor(FOREST), circleStrokeColor(MINT), circleStrokeWidth(3f),
            ),
        )
        style.addLayer(
            CircleLayer("$VEHICLE-dot", VEHICLE).withProperties(circleRadius(3.5f), circleColor(MINT)),
        )
    }

    fun update(style: Style, user: GeoPoint?, markers: List<GeoPoint>, route: Route?, vehicle: GeoPoint?) {
        style.getSourceAs<GeoJsonSource>(VEHICLE)?.setGeoJson(collection(listOfNotNull(vehicle?.let { Feature.fromGeometry(it.point()) })))
        style.getSourceAs<GeoJsonSource>(USER)?.setGeoJson(collection(listOfNotNull(user?.let { Feature.fromGeometry(it.point()) })))
        style.getSourceAs<GeoJsonSource>(MARKERS)?.setGeoJson(collection(markers.map { Feature.fromGeometry(it.point()) }))
        style.getSourceAs<GeoJsonSource>(ROUTE)?.setGeoJson(
            collection(
                listOfNotNull(
                    route?.path?.takeIf { it.size >= 2 }?.let { path ->
                        Feature.fromGeometry(LineString.fromLngLats(path.map { it.point() }))
                    },
                ),
            ),
        )
    }

    private fun collection(features: List<Feature>) = FeatureCollection.fromFeatures(features)
    private fun GeoPoint.point() = Point.fromLngLat(longitude, latitude)
}
