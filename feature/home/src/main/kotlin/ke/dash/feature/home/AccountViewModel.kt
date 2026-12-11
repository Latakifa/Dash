package ke.dash.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.maps.places.RecentPlacesRepository
import ke.dash.core.data.maps.places.SavedPlacesRepository
import ke.dash.core.data.profile.ProfilePhotoRepository
import ke.dash.core.data.profile.ProfileRepository
import ke.dash.core.data.profile.UserProfile
import ke.dash.core.data.safety.EmergencyContactsRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val recentPlaces: RecentPlacesRepository,
    private val savedPlaces: SavedPlacesRepository,
    private val emergencyContacts: EmergencyContactsRepository,
    private val profilePhoto: ProfilePhotoRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {

    val profile: StateFlow<UserProfile?> = profiles.profile

    /** Clears where this person has been and their details on this phone, then signs out. The app's NavHost returns to sign-in on its own. */
    fun signOut() {
        viewModelScope.launch {
            runCatching { recentPlaces.clear() }
            runCatching { savedPlaces.clear() }
            runCatching { emergencyContacts.clear() }
            // This phone only: the photo and name stay on the account for the next sign-in.
            runCatching { profilePhoto.clearLocal() }
            runCatching { profiles.clearLocal() }
            authRepository.signOut()
        }
    }
}
