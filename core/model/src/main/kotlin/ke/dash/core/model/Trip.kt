package ke.dash.core.model

/** A booked boda ride, from the request until the customer has paid and rated. */
data class Trip(
    val id: String,
    val status: TripStatus,
    val pickup: Place,
    val destination: Place,
    val fareKes: Int,
    /** Road distance and time of the ride itself, from the quote. */
    val distanceMeters: Int,
    val durationSeconds: Int,
    /** Told to the rider before getting on, so the customer knows it's the right bike. */
    val code: String,
    val requestedAtMillis: Long,
    val rider: Rider? = null,
    val riderLocation: GeoPoint? = null,
    /** The leg being driven now: rider → pickup while arriving, pickup → destination on the trip. */
    val leg: Route? = null,
    /** Minutes until the rider reaches the pickup (arriving) or the destination (on the trip). */
    val etaMinutes: Int? = null,
    /** 0..1 along [leg]. */
    val legProgress: Float = 0f,
    val completedAtMillis: Long? = null,
    val payment: PaymentMethod = PaymentMethod.Cash,
    val stars: Int? = null,
) {
    val isActive: Boolean get() = status in TripStatus.ACTIVE
}

enum class TripStatus {
    Searching, RiderOnTheWay, RiderArrived, OnTrip, Completed, NoRiderFound, Cancelled;

    companion object {
        /** A trip in these states shows on Home and can be reopened. */
        val ACTIVE = setOf(Searching, RiderOnTheWay, RiderArrived, OnTrip, Completed)
        /** The customer may still cancel. */
        val CANCELLABLE = setOf(Searching, RiderOnTheWay, RiderArrived)
    }
}

data class Rider(
    val id: String,
    val name: String,
    /** Average stars; null for a new rider with no ratings yet. */
    val rating: Double?,
    val bike: String,
    val plate: String,
    /** Null until riders' numbers can be shared through the service (masked calling). */
    val phone: String? = null,
)

enum class PaymentMethod { Cash, MPesa }
