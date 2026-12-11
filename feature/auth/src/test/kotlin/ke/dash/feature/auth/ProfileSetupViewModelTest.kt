@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package ke.dash.feature.auth

import android.graphics.Bitmap
import android.net.Uri
import ke.dash.core.data.profile.PersonName
import ke.dash.core.data.profile.ProfilePhotoRepository
import ke.dash.core.data.profile.ProfileRepository
import ke.dash.core.data.profile.SaveResult
import ke.dash.core.data.profile.UserProfile
import ke.dash.feature.auth.profile.ProfileSetupError
import ke.dash.feature.auth.profile.ProfileSetupViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProfileSetupViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val profiles = FakeProfiles()
    private val photos = FakePhotos()

    @Test fun accountWithANameSkipsTheScreen() = runTest(main.dispatcher) {
        profiles.onServer = UserProfile(fullName = "Wanjiku Kamau")
        val vm = ProfileSetupViewModel(profiles, photos)
        advanceUntilIdle()
        assertTrue(vm.state.value.done)
    }

    @Test fun newAccountAsksAndSavesTheName() = runTest(main.dispatcher) {
        profiles.onServer = UserProfile(phone = "+254700000001")
        val vm = ProfileSetupViewModel(profiles, photos)
        advanceUntilIdle()
        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.canContinue)

        vm.onNameChange("Wanjiku Kamau")
        assertTrue(vm.state.value.canContinue)
        vm.onContinue()
        advanceUntilIdle()
        assertEquals("Wanjiku Kamau", profiles.savedName)
        assertTrue(vm.state.value.done)
    }

    @Test fun offlineSaveStaysWithAMessage() = runTest(main.dispatcher) {
        profiles.onServer = UserProfile()
        profiles.saveResult = SaveResult.NetworkError
        val vm = ProfileSetupViewModel(profiles, photos)
        advanceUntilIdle()
        vm.onNameChange("Wanjiku Kamau")
        vm.onContinue()
        advanceUntilIdle()
        assertFalse(vm.state.value.done)
        assertFalse(vm.state.value.saving)
        assertEquals(ProfileSetupError.Network, vm.state.value.error)
    }

    @Test fun continueWithAnUnusableNameExplains() = runTest(main.dispatcher) {
        profiles.onServer = UserProfile()
        val vm = ProfileSetupViewModel(profiles, photos)
        advanceUntilIdle()
        vm.onNameChange("007")
        vm.onContinue()
        assertEquals(ProfileSetupError.InvalidName, vm.state.value.error)
        assertNull(profiles.savedName)
        vm.onNameChange("Wanjiku")
        assertNull(vm.state.value.error) // typing clears it
    }

    @Test fun longNamesAreCutToTheLimit() = runTest(main.dispatcher) {
        val vm = ProfileSetupViewModel(profiles, photos)
        vm.onNameChange("a".repeat(100))
        assertEquals(PersonName.MAX_LENGTH, vm.state.value.name.length)
    }

    private class FakeProfiles : ProfileRepository {
        var onServer: UserProfile? = null
        var saveResult: SaveResult = SaveResult.Saved
        var savedName: String? = null
        override val profile = MutableStateFlow<UserProfile?>(null)
        override suspend fun refresh(): Boolean {
            onServer?.let { profile.value = it }
            return onServer != null
        }
        override suspend fun setName(name: String): SaveResult {
            if (saveResult == SaveResult.Saved) {
                savedName = name
                profile.value = (profile.value ?: UserProfile()).copy(fullName = name)
            }
            return saveResult
        }
        override suspend fun clearLocal() { profile.value = null }
    }

    private class FakePhotos : ProfilePhotoRepository {
        var setResult = true
        override val photo = MutableStateFlow<Bitmap?>(null)
        override suspend fun load() = Unit
        override suspend fun set(uri: Uri) = setResult
        override suspend fun remove() = Unit
        override suspend fun clearLocal() = Unit
    }
}
