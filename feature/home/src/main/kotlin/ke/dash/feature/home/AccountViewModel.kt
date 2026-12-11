package ke.dash.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.maps.places.RecentPlacesRepository
import ke.dash.core.data.maps.places.SavedPlacesRepository
import ke.dash.core.data.profile.ProfilePhotoRepository
import ke.dash.core.data.safety.EmergencyContactsRepository
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val recentPlaces: RecentPlacesRepository,
    private val savedPlaces: SavedPlacesRepository,
    private val emergencyContacts: EmergencyContactsRepository,
    private val profilePhoto: ProfilePhotoRepository,
) : ViewModel() {

    /** Clears where this person has been, then signs out. The app's NavHost returns to sign-in on its own. */
    fun signOut() {
        viewModelScope.launch {
            runCatching { recentPlaces.clear() }
            runCatching { savedPlaces.clear() }
            runCatching { emergencyContacts.clear() }
            runCatching { profilePhoto.remove() }
            authRepository.signOut()
        }
    }
}
