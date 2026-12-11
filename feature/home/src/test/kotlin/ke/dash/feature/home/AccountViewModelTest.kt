@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.home

import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.core.data.auth.VerifyOtpResult
import ke.dash.core.data.maps.places.RecentPlacesRepository
import ke.dash.core.data.maps.places.SavedPlacesRepository
import ke.dash.core.data.profile.ProfilePhotoRepository
import ke.dash.core.data.profile.ProfileRepository
import ke.dash.core.data.profile.SaveResult
import ke.dash.core.data.profile.UserProfile
import ke.dash.core.data.safety.EmergencyContactsRepository
import ke.dash.core.model.EmergencyContact
import ke.dash.core.model.SavedKind
import ke.dash.core.model.SavedPlace
import ke.dash.core.model.GeoPoint
import ke.dash.core.model.Place
import ke.dash.core.model.PhoneNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private class FakeAuth : AuthRepository {
        override val isSignedIn = MutableStateFlow(true)
        override suspend fun requestOtp(phone: PhoneNumber) = OtpRequestResult.NetworkError
        override suspend fun verifyOtp(phone: PhoneNumber, code: String) = VerifyOtpResult.NetworkError
        override suspend fun signOut() { isSignedIn.value = false }
    }

    private class FakeRecent : RecentPlacesRepository {
        override val recent = MutableStateFlow(listOf(Place("p", "Kenol", "", GeoPoint(-0.993, 37.14))))
        override suspend fun add(place: Place) { recent.value = listOf(place) + recent.value }
        override suspend fun clear() { recent.value = emptyList() }
    }

    private class FakeSaved : SavedPlacesRepository {
        override val saved = MutableStateFlow(listOf(SavedPlace("h", SavedKind.Home, "Home", Place("p", "Kahuro", "", GeoPoint(-0.69, 37.07)))))
        override suspend fun save(kind: SavedKind, label: String, place: Place, id: String?) = SavedPlace(id ?: "x", kind, label, place)
        override suspend fun remove(id: String) { saved.value = saved.value.filterNot { it.id == id } }
        override suspend fun clear() { saved.value = emptyList() }
    }

    private val auth = FakeAuth()
    private val savedPlaces = FakeSaved()

    private class FakeContacts : EmergencyContactsRepository {
        override val contacts = MutableStateFlow(listOf(EmergencyContact("1", "Mum", "+254712345678")))
        override suspend fun add(name: String, phone: String) = true
        override suspend fun remove(id: String) = Unit
        override suspend fun clear() { contacts.value = emptyList() }
    }

    private val contacts = FakeContacts()

    private class FakePhoto : ProfilePhotoRepository {
        override val photo = MutableStateFlow<android.graphics.Bitmap?>(null)
        var removed = false
        var clearedLocally = false
        override suspend fun load() = Unit
        override suspend fun set(uri: android.net.Uri) = true
        override suspend fun remove() { removed = true }
        override suspend fun clearLocal() { clearedLocally = true }
    }

    private class FakeProfiles : ProfileRepository {
        override val profile = MutableStateFlow<UserProfile?>(UserProfile(fullName = "Wanjiku Kamau"))
        override suspend fun refresh() = true
        override suspend fun setName(name: String) = SaveResult.Saved
        override suspend fun clearLocal() { profile.value = null }
    }

    private val profiles = FakeProfiles()

    private val photo = FakePhoto()
    private val recent = FakeRecent()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun signOutDelegates() = runTest(dispatcher) {
        AccountViewModel(auth, recent, savedPlaces, contacts, photo, profiles).signOut()
        advanceUntilIdle()
        assertFalse(auth.isSignedIn.value)
        assertTrue(recent.recent.value.isEmpty())
        assertTrue(savedPlaces.saved.value.isEmpty())
        assertTrue(contacts.contacts.value.isEmpty())
        // Sign-out forgets the photo and name on this phone only; the account keeps them.
        assertTrue(photo.clearedLocally)
        assertFalse(photo.removed)
        assertEquals(null, profiles.profile.value)
    }
}
