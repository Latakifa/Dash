package ke.dash.feature.auth.phone

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ke.dash.core.designsystem.component.DashLockup
import ke.dash.core.designsystem.theme.DashTheme
import ke.dash.feature.auth.R
import ke.dash.feature.auth.navigation.OtpDestination

@Composable
internal fun PhoneRoute(onOtpSent: (OtpDestination) -> Unit, viewModel: PhoneViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.otpSent) {
        state.otpSent?.let { onOtpSent(it); viewModel.onNavigated() }
    }
    PhoneScreen(state = state, onDigitsChange = viewModel::onDigitsChange, onSubmit = viewModel::submit)
}

@Composable
internal fun PhoneScreen(state: PhoneUiState, onDigitsChange: (String) -> Unit, onSubmit: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(24.dp)) {
            DashLockup(markHeight = 40.dp)
            Spacer(Modifier.height(40.dp))
            Text(stringResource(R.string.auth_phone_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.auth_phone_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
            )
            OutlinedTextField(
                value = state.digits,
                onValueChange = onDigitsChange,
                label = { Text(stringResource(R.string.auth_phone_label)) },
                placeholder = { Text(stringResource(R.string.auth_phone_placeholder)) },
                prefix = { Text(stringResource(R.string.auth_phone_prefix) + " ") },
                isError = state.error != null,
                supportingText = state.error?.let { error ->
                    {
                        Text(
                            stringResource(
                                when (error) {
                                    PhoneError.Invalid -> R.string.auth_phone_invalid
                                    PhoneError.Network -> R.string.auth_network_error
                                },
                            ),
                        )
                    }
                },
                singleLine = true,
                enabled = !state.isSubmitting,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (state.canSubmit) onSubmit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.weight(1f))
            Button(onClick = onSubmit, enabled = state.canSubmit, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.auth_continue))
                }
            }
        }
    }
}

@Preview
@Composable
private fun PhoneScreenPreview() = DashTheme {
    PhoneScreen(PhoneUiState(digits = "712345678"), {}, {})
}
