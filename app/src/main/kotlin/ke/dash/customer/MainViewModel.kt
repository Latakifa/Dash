package ke.dash.customer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.profile.ProfileRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data object SignedIn : SessionState
}

@HiltViewModel
class MainViewModel @Inject constructor(
    authRepository: AuthRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {
    val session: StateFlow<SessionState> = authRepository.isSignedIn
        .map { if (it) SessionState.SignedIn else SessionState.SignedOut }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SessionState.Loading)

    /**
     * Signed in, and the account is known to have no name yet: the app asks for one.
     * Unknown (offline, never fetched) counts as false, so nobody is blocked without a network.
     */
    val needsProfile: StateFlow<Boolean> = combine(authRepository.isSignedIn, profiles.profile) { signedIn, profile ->
        signedIn && profile != null && !profile.isComplete
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        // Each time someone signs in (or the app opens signed in), get their profile from the server.
        viewModelScope.launch {
            authRepository.isSignedIn.filter { it }.collect { runCatching { profiles.refresh() } }
        }
    }
}
