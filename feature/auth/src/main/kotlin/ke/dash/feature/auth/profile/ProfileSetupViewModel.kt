package ke.dash.feature.auth.profile

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.profile.PersonName
import ke.dash.core.data.profile.ProfilePhotoRepository
import ke.dash.core.data.profile.ProfileRepository
import ke.dash.core.data.profile.SaveResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ProfileSetupError { InvalidName, Network, PhotoUnreadable }

data class ProfileSetupUiState(
    /** True while checking whether this person already has a name (signed in before, on another phone). */
    val checking: Boolean = true,
    val name: String = "",
    val saving: Boolean = false,
    val error: ProfileSetupError? = null,
    /** The profile is complete: leave this screen. */
    val done: Boolean = false,
) {
    val canContinue: Boolean get() = !checking && !saving && PersonName.normalize(name) != null
}

/** After the first sign-in: a name (required) and a photo (optional), both saved to the account. */
@HiltViewModel
class ProfileSetupViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val photos: ProfilePhotoRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileSetupUiState())
    val state: StateFlow<ProfileSetupUiState> = _state.asStateFlow()
    val photo: StateFlow<Bitmap?> = photos.photo

    init {
        viewModelScope.launch {
            runCatching { profiles.refresh() }
            val known = profiles.profile.value
            _state.update { it.copy(checking = false, done = known?.isComplete == true, name = known?.fullName.orEmpty()) }
            // Also fetches a photo already on the account.
            runCatching { photos.load() }
        }
    }

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value.take(PersonName.MAX_LENGTH), error = null) }
    }

    fun onPhotoPicked(uri: Uri) {
        viewModelScope.launch {
            val ok = runCatching { photos.set(uri) }.getOrDefault(false)
            if (!ok) _state.update { it.copy(error = ProfileSetupError.PhotoUnreadable) }
        }
    }

    fun onContinue() {
        val current = _state.value
        if (!current.canContinue) {
            if (!current.checking && !current.saving) _state.update { it.copy(error = ProfileSetupError.InvalidName) }
            return
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = runCatching { profiles.setName(current.name) }.getOrDefault(SaveResult.NetworkError)
            _state.update {
                when (result) {
                    SaveResult.Saved -> it.copy(saving = false, done = true)
                    SaveResult.Invalid -> it.copy(saving = false, error = ProfileSetupError.InvalidName)
                    SaveResult.NetworkError -> it.copy(saving = false, error = ProfileSetupError.Network)
                }
            }
        }
    }
}
