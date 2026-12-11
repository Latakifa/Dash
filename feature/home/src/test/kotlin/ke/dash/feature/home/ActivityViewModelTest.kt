@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.home

import ke.dash.core.data.trip.TripRepository
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Place
import ke.dash.core.model.Route
import ke.dash.core.model.Trip
import ke.dash.core.model.TripStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class ActivityViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private class FakeTrips : TripRepository {
        override val activeTrip = MutableStateFlow<Trip?>(null)
        override val history = MutableStateFlow<List<Trip>>(emptyList())
        override suspend fun request(pickup: Place, destination: Place, quote: Route, fareKes: Int): Trip = error("not used")
        override suspend fun cancel() = Unit
        override suspend fun finish(payment: PaymentMethod, stars: Int?, tags: Set<String>, note: String) = Unit
        override fun dismiss() = Unit
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun showsFinishedTripsNewestFirst() = runTest(dispatcher) {
        val trips = FakeTrips()
        val vm = ActivityViewModel(trips)
        backgroundScope.launch { vm.pastTrips.collect {} }
        val stop = Place("k", "Kenol", "", GeoPoint(-0.993, 37.14))
        val older = Trip("1", TripStatus.Completed, stop, stop, 500, 1_000, 300, "1111", 1)
        val newer = older.copy(id = "2", stars = 5)
        trips.history.value = listOf(newer, older)
        advanceUntilIdle()
        assertEquals(listOf("2", "1"), vm.pastTrips.value.map { it.id })
    }
}
