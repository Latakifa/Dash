package ke.dash.feature.auth.phone

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.core.model.KenyanPhoneNumber
import ke.dash.feature.auth.navigation.OtpDestination
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PhoneError { Invalid, Network }

@Immutable
data class PhoneUiState(
    /** Digits after "+254"; a typed leading 0 is dropped. */
    val digits: String = "",
    val isSubmitting: Boolean = false,
    val error: PhoneError? = null,
    /** Set once when the OTP is sent; the screen navigates and calls [PhoneViewModel.onNavigated]. */
    val otpSent: OtpDestination? = null,
) {
    val canSubmit: Boolean get() = !isSubmitting && digits.length == KenyanPhoneNumber.LOCAL_DIGITS
}

@HiltViewModel
class PhoneViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PhoneUiState())
    val state: StateFlow<PhoneUiState> = _state.asStateFlow()

    fun onDigitsChange(input: String) {
        val digits = input.filter(Char::isDigit).let { d ->
            // Allow pasting "+254712..." or "254712...": drop the country code.
            if (d.length > 10 && d.startsWith("254")) d.substring(3) else d
        }.trimStart('0').take(KenyanPhoneNumber.LOCAL_DIGITS) // the +254 prefix replaces the trunk 0
        _state.update { it.copy(digits = digits, error = null) }
    }

    fun submit() {
        val current = _state.value
        if (current.isSubmitting) return
        val phone = KenyanPhoneNumber.parse(current.digits)
        if (phone == null) {
            _state.update { it.copy(error = PhoneError.Invalid) }
            return
        }
        _state.update { it.copy(isSubmitting = true, error = null) }
        viewModelScope.launch {
            when (val result = authRepository.requestOtp(phone)) {
                is OtpRequestResult.Sent -> _state.update {
                    it.copy(isSubmitting = false, otpSent = OtpDestination(phone.e164, result.resendAfterSeconds, result.devHint))
                }
                OtpRequestResult.NetworkError -> _state.update { it.copy(isSubmitting = false, error = PhoneError.Network) }
            }
        }
    }

    fun onNavigated() = _state.update { it.copy(otpSent = null) }
}
