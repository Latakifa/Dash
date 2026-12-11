package ke.dash.core.designsystem.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Raw brand colours, sampled from design/Variations.pdf. Prefer MaterialTheme.colorScheme in UI. */
object DashBrand {
    val Mint = Color(0xFF62E3A2)      // gradient start (logo top-left)
    val Green = Color(0xFF0E9F6E)     // gradient end / brand primary
    val DeepGreen = Color(0xFF067250) // "on green" panel end; accessible text-on-white green
    val Forest = Color(0xFF0B2B1E)    // wordmark, dark backgrounds
    val ForestRaised = Color(0xFF123B2A) // brand panels in dark mode, lifted off the near-black background
    val Mist = Color(0xFFF3F9F5)      // light background
    val Mist2 = Color(0xFFDDF3E7)
    val Mist3 = Color(0xFFBFEBD4)

    /** Top-left to bottom-right logo gradient. */
    val Gradient: Brush = Brush.linearGradient(listOf(Mint, Green))
}
