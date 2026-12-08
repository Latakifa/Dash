@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.home

import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.core.data.auth.VerifyOtpResult
import ke.dash.core.data.location.LocationRepository
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.PhoneNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val westlands = GeoPoint(-1.2676, 36.8108)

    private class FakeLocation(var fix: GeoPoint?) : LocationRepository {
        var calls = 0
        override suspend fun currentLocation(): GeoPoint? { calls++; delay(100); return fix }
    }

    private class FakeAuth : AuthRepository {
        override val isSignedIn = MutableStateFlow(true)
        override suspend fun requestOtp(phone: PhoneNumber) = OtpRequestResult.NetworkError
        override suspend fun verifyOtp(phone: PhoneNumber, code: String) = VerifyOtpResult.NetworkError
        override suspend fun signOut() { isSignedIn.value = false }
    }

    private val location = FakeLocation(westlands)
    private val auth = FakeAuth()
    private lateinit var vm: HomeViewModel

    @Before fun setUp() { Dispatchers.setMain(dispatcher); vm = HomeViewModel(auth, location) }
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun startsAtNairobiCbdWithoutUserDot() {
        assertEquals(GeoPoint.NairobiCbd, vm.state.value.map.camera)
        assertNull(vm.state.value.map.userLocation)
    }

    @Test fun grantedCentresOnUser() = runTest(dispatcher) {
        vm.onLocationAccess(granted = true)
        assertTrue(vm.state.value.isLocating)
        advanceUntilIdle()
        val map = vm.state.value.map
        assertEquals(westlands, map.userLocation)
        assertEquals(westlands, map.camera)
        assertEquals(HomeViewModel.USER_ZOOM, map.zoom, 0.0)
        assertEquals(1L, map.cameraRequestId)
        assertFalse(vm.state.value.isLocating)
    }

    @Test fun deniedNeverAsksForLocation() = runTest(dispatcher) {
        vm.onLocationAccess(granted = false)
        vm.locate()
        advanceUntilIdle()
        assertEquals(LocationAccess.Denied, vm.state.value.access)
        assertEquals(0, location.calls)
    }

    @Test fun noFixShowsUnavailable() = runTest(dispatcher) {
        location.fix = null
        vm.onLocationAccess(granted = true)
        advanceUntilIdle()
        assertTrue(vm.state.value.locationUnavailable)
        assertEquals(GeoPoint.NairobiCbd, vm.state.value.map.camera)
    }

    @Test fun repeatedGrantDoesNotRelocate() = runTest(dispatcher) {
        vm.onLocationAccess(true)
        advanceUntilIdle()
        vm.onLocationAccess(true) // e.g. every onResume
        advanceUntilIdle()
        assertEquals(1, location.calls)
    }

    @Test fun recenterReusesLastFixAndBumpsRequest() = runTest(dispatcher) {
        vm.onLocationAccess(true)
        advanceUntilIdle()
        vm.recenter()
        assertEquals(2L, vm.state.value.map.cameraRequestId)
        assertEquals(1, location.calls)
    }

    @Test fun signOutDelegates() = runTest(dispatcher) {
        vm.signOut()
        advanceUntilIdle()
        assertFalse(auth.isSignedIn.value)
    }
}
