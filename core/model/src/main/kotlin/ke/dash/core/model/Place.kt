package ke.dash.core.model

data class Place(
    val id: String,
    val name: String,
    val address: String,
    val location: GeoPoint,
)
