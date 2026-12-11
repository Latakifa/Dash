package ke.dash.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.trip.TripRepository
import ke.dash.core.model.Trip
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ActivityViewModel @Inject constructor(tripRepository: TripRepository) : ViewModel() {
    /** Finished rides, newest first. */
    val pastTrips: StateFlow<List<Trip>> = tripRepository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), tripRepository.history.value)
}
