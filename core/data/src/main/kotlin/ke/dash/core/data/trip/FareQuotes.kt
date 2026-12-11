package ke.dash.core.data.trip

import ke.dash.core.model.Place
import ke.dash.core.model.Route
import javax.inject.Inject

/** The price of a ride, before booking it. */
sealed interface FareQuote {
    /** [route]: the server's own road route, when it sent one (draw it, it's what the fare is for). */
    data class Ready(val fareKes: Int, val route: Route? = null) : FareQuote
    /** Longer than a boda trip may be. */
    data class TooFar(val maxKm: Int) : FareQuote
    /** The pickup is outside the area Dash serves. */
    data object OutsideArea : FareQuote
    /** No price right now (offline, routing down): the customer can try again. */
    data object Unavailable : FareQuote
}

interface FareQuotes {
    /** [route] is the road route the app already drew; the server may route again for its own price. */
    suspend fun quote(pickup: Place, destination: Place, route: Route): FareQuote
}

/** Prices on the phone with [BodaFare]: for the demo build without a backend. */
class LocalFareQuotes @Inject constructor() : FareQuotes {
    override suspend fun quote(pickup: Place, destination: Place, route: Route): FareQuote =
        if (BodaFare.isTooFar(route.distanceMeters)) {
            FareQuote.TooFar(BodaFare.MAX_TRIP_KM)
        } else {
            FareQuote.Ready(BodaFare.quoteKes(route.distanceMeters, route.durationSeconds))
        }
}

/** Booking refused or not answered. [code] is the server's short code, e.g. already_on_a_trip, too_far. */
class TripRequestException(val code: String) : Exception(code)
