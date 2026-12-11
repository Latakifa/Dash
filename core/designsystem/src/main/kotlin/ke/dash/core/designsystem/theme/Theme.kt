package ke.dash.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

/**
 * The deep-green brand panel (safety card, icon badges): forest on light, a lifted green on dark so it
 * doesn't sink into the background. Text on it stays white or mint in both.
 */
val ColorScheme.brandPanel: Color
    get() = if (isDark) DashBrand.ForestRaised else DashBrand.Forest

/** True for the dark scheme. Reads the colours, so it follows DashTheme(darkTheme = …) too. */
val ColorScheme.isDark: Boolean
    get() = surface.luminance() < 0.5f

/**
 * Sheets and cards that float over the map. White in light mode; in dark mode a step lighter than the
 * background, because shadows don't show on near-black.
 */
val ColorScheme.raisedSurface: Color
    get() = if (isDark) surfaceContainer else surface

/** Brand theme. Dynamic colour is deliberately off so the brand stays consistent. */
@Composable
fun DashTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DashDarkColors else DashLightColors
    MaterialTheme(colorScheme = colors, typography = DashTypography) {
        // Text and icons outside any Surface would otherwise default to black, unreadable in dark mode.
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}
