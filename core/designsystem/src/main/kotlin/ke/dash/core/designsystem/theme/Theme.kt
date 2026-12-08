package ke.dash.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Wordmark-like style: heavy italic, tight tracking (system font; no bundled font to keep APK small). */
val DashWordmarkStyle = TextStyle(
    fontWeight = FontWeight.Black,
    fontStyle = FontStyle.Italic,
    fontSize = 40.sp,
    letterSpacing = (-1).sp,
)

private val DashTypography = Typography()

/** Brand theme. Dynamic colour is deliberately off so the brand stays consistent. */
@Composable
fun DashTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DashDarkColors else DashLightColors,
        typography = DashTypography,
        content = content,
    )
}
