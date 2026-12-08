package ke.dash.feature.auth.otp

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ke.dash.core.designsystem.theme.DashTheme
import ke.dash.feature.auth.R

@Composable
internal fun OtpRoute(
    onVerified: () -> Unit,
    onChangeNumber: () -> Unit,
    viewModel: OtpViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.verified) { if (state.verified) onVerified() }
    OtpScreen(
        state = state,
        onCodeChange = viewModel::onCodeChange,
        onResend = viewModel::resend,
        onChangeNumber = onChangeNumber,
    )
}

@Composable
internal fun OtpScreen(
    state: OtpUiState,
    onCodeChange: (String) -> Unit,
    onResend: () -> Unit,
    onChangeNumber: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val label = stringResource(R.string.auth_otp_label)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(24.dp)) {
            Text(stringResource(R.string.auth_otp_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.auth_otp_subtitle, state.phoneFormatted),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
            )

            // Field state is UI-owned; the ViewModel's code is the source of truth and is mirrored back
            // (e.g. cleared after a wrong code).
            val field = rememberTextFieldState(state.code)
            LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect(onCodeChange) }
            LaunchedEffect(state.code) {
                if (field.text.toString() != state.code) field.setTextAndPlaceCursorAtEnd(state.code)
            }
            BasicTextField(
                state = field,
                // readOnly (not disabled) keeps focus and the keyboard up while a code is checked.
                readOnly = state.isVerifying,
                inputTransformation = InputTransformation.maxLengthReject(OtpViewModel.CODE_LENGTH).then(DigitsOnly),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier
                    .focusRequester(focus)
                    .semantics {
                        contentType = ContentType.SmsOtpCode
                        contentDescription = label
                    },
                decorator = { innerTextField ->
                    Box {
                        CodeBoxes(state.code, isError = state.error != null)
                        // Keeps focus, IME and autofill working; the boxes above do the drawing.
                        Box(Modifier.matchParentSize().alpha(0f)) { innerTextField() }
                    }
                },
            )

            val message = when {
                state.isVerifying -> stringResource(R.string.auth_otp_verifying)
                state.error == OtpError.Invalid -> stringResource(R.string.auth_otp_invalid)
                state.error == OtpError.Network -> stringResource(R.string.auth_network_error)
                else -> null
            }
            Row(Modifier.padding(top = 16.dp).height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.isVerifying) {
                    CircularProgressIndicator(Modifier.size(16.dp).padding(end = 0.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                }
                if (message != null) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            state.devHint?.let {
                Text(
                    stringResource(R.string.auth_otp_dev_hint, it),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onChangeNumber, enabled = !state.isVerifying) {
                    Text(stringResource(R.string.auth_otp_change_number))
                }
                TextButton(onClick = onResend, enabled = state.canResend) {
                    Text(
                        if (state.resendInSeconds > 0) stringResource(R.string.auth_otp_resend_in, state.resendInSeconds)
                        else stringResource(R.string.auth_otp_resend),
                    )
                }
            }
        }
    }
}

private val DigitsOnly = InputTransformation {
    if (!asCharSequence().all(Char::isDigit)) revertAllChanges()
}

@Composable
private fun CodeBoxes(code: String, isError: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(OtpViewModel.CODE_LENGTH) { i ->
            val active = i == code.length
            val color = when {
                isError -> MaterialTheme.colorScheme.error
                active -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outline
            }
            Box(
                modifier = Modifier
                    .size(width = 46.dp, height = 56.dp)
                    .border(if (active) 2.dp else 1.dp, color, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(code.getOrNull(i)?.toString().orEmpty(), style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Preview
@Composable
private fun OtpScreenPreview() = DashTheme {
    OtpScreen(OtpUiState(phoneFormatted = "+254 712 345 678", code = "123", resendInSeconds = 24, devHint = "Use 123456"), {}, {}, {})
}
