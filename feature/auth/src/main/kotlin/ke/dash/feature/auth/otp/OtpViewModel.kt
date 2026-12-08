package ke.dash.feature.auth.otp

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ke.dash.core.data.auth.AuthRepository
import ke.dash.core.data.auth.OtpRequestResult
import ke.dash.core.data.auth.VerifyOtpResult
import ke.dash.core.model.KenyanPhoneNumber
import ke.dash.core.model.PhoneNumber
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class OtpError { Invalid, Network }

@Immutable
data class OtpUiState(
    val phoneFormatted: String,
    val code: String = "",
    val isVerifying: Boolean = false,
    val error: OtpError? = null,
    val resendInSeconds: Int = 0,
    val devHint: String? = null,
    val verified: Boolean = false,
) {
    val canResend: Boolean get() = resendInSeconds == 0 && !isVerifying
}

@HiltViewModel
class OtpViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authRepository: AuthRepository,
) : ViewModel() {

    // Type-safe nav stores OtpDestination.phone under the "phone" key.
    private val phone: PhoneNumber = requireNotNull(
        KenyanPhoneNumber.parse(requireNotNull(savedStateHandle.get<String>("phone")) { "phone arg missing" }),
    ) { "invalid phone arg" }

    private val _state = MutableStateFlow(
        OtpUiState(phoneFormatted = phone.formatted(), devHint = savedStateHandle.get<String>("devHint")),
    )
    val state: StateFlow<OtpUiState> = _state.asStateFlow()

    private var countdown: Job? = null

    init {
        // The phone screen just sent a code; start the resend window the backend gave us.
        startCountdown(savedStateHandle.get<Int>("resendAfterSeconds") ?: DEFAULT_RESEND_SECONDS)
    }

    fun onCodeChange(input: String) {
        if (_state.value.isVerifying) return
        val code = input.filter(Char::isDigit).take(CODE_LENGTH)
        if (code == _state.value.code) return // echo from the text field; keep any error visible
        _state.update { it.copy(code = code, error = null) }
        if (code.length == CODE_LENGTH) verify(code)
    }

    private fun verify(code: String) {
        _state.update { it.copy(isVerifying = true) }
        viewModelScope.launch {
            when (authRepository.verifyOtp(phone, code)) {
                VerifyOtpResult.Success -> {
                    countdown?.cancel()
                    _state.update { it.copy(isVerifying = false, verified = true) }
                }
                VerifyOtpResult.InvalidCode ->
                    _state.update { it.copy(isVerifying = false, code = "", error = OtpError.Invalid) }
                VerifyOtpResult.NetworkError ->
                    _state.update { it.copy(isVerifying = false, error = OtpError.Network) }
            }
        }
    }

    fun resend() {
        if (!_state.value.canResend) return
        _state.update { it.copy(resendInSeconds = DEFAULT_RESEND_SECONDS, error = null, code = "") }
        viewModelScope.launch {
            when (val result = authRepository.requestOtp(phone)) {
                is OtpRequestResult.Sent -> {
                    _state.update { it.copy(devHint = result.devHint) }
                    startCountdown(result.resendAfterSeconds)
                }
                OtpRequestResult.NetworkError -> _state.update { it.copy(resendInSeconds = 0, error = OtpError.Network) }
            }
        }
    }

    private fun startCountdown(seconds: Int) {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (left in seconds downTo 1) {
                _state.update { it.copy(resendInSeconds = left) }
                delay(1_000)
            }
            _state.update { it.copy(resendInSeconds = 0) }
        }
    }

    companion object {
        const val CODE_LENGTH = 6
        const val DEFAULT_RESEND_SECONDS = 30
    }
}
