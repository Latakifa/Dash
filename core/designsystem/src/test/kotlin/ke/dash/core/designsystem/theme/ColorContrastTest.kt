package ke.dash.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA (4.5:1) for every text/background pair we rely on, in both themes. */
class ColorContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun ColorScheme.pairs() = mapOf(
        "onPrimary/primary" to (onPrimary to primary),
        "onPrimaryContainer/primaryContainer" to (onPrimaryContainer to primaryContainer),
        "onSecondaryContainer/secondaryContainer" to (onSecondaryContainer to secondaryContainer),
        "onBackground/background" to (onBackground to background),
        "onSurface/surface" to (onSurface to surface),
        "onSurfaceVariant/surface" to (onSurfaceVariant to surface),
        "onSurface/surfaceContainerHighest" to (onSurface to surfaceContainerHighest),
        "primary/surface (text buttons)" to (primary to surface),
    )

    private fun assertAa(name: String, scheme: ColorScheme) {
        scheme.pairs().forEach { (pair, colors) ->
            val ratio = contrast(colors.first, colors.second)
            assertTrue("$name $pair contrast is ${"%.2f".format(ratio)}", ratio >= 4.5)
        }
    }

    @Test fun lightSchemeMeetsAa() = assertAa("light", DashLightColors)

    @Test fun darkSchemeMeetsAa() = assertAa("dark", DashDarkColors)
}
