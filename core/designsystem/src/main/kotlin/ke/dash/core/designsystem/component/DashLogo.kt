package ke.dash.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ke.dash.core.designsystem.R
import ke.dash.core.designsystem.theme.DashTheme
import ke.dash.core.designsystem.theme.DashWordmarkStyle

/** The Dash logo mark (decorative: pair it with visible text or give it a description). */
@Composable
fun DashMark(modifier: Modifier = Modifier, height: Dp = 48.dp, contentDescription: String? = null) {
    Image(
        painter = painterResource(R.drawable.dash_mark),
        contentDescription = contentDescription,
        modifier = modifier.height(height),
    )
}

/** Horizontal lockup: mark + "Dash" wordmark (system font approximation). */
@Composable
fun DashLockup(modifier: Modifier = Modifier, markHeight: Dp = 48.dp) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(markHeight / 4),
    ) {
        DashMark(height = markHeight)
        Text("Dash", style = DashWordmarkStyle, color = MaterialTheme.colorScheme.onBackground)
    }
}

@Preview(showBackground = true)
@Composable
private fun DashLockupPreview() = DashTheme { DashLockup() }
