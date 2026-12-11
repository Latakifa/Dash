package ke.dash.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Every role is set explicitly so no Material baseline (purple) tints leak through.

val DashLightColors = lightColorScheme(
    primary = DashBrand.DeepGreen,
    onPrimary = Color.White,
    primaryContainer = DashBrand.Mist3,
    onPrimaryContainer = DashBrand.Forest,
    inversePrimary = DashBrand.Mint,
    secondary = Color(0xFF3D6656),
    onSecondary = Color.White,
    secondaryContainer = DashBrand.Mist2,
    onSecondaryContainer = DashBrand.Forest,
    tertiary = Color(0xFF2D6576),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFB9EAFE),
    onTertiaryContainer = Color(0xFF001F28),
    background = DashBrand.Mist,
    onBackground = DashBrand.Forest,
    surface = DashBrand.Mist,
    onSurface = DashBrand.Forest,
    surfaceVariant = Color(0xFFDDE8E1),
    onSurfaceVariant = Color(0xFF3F4943),
    surfaceTint = DashBrand.DeepGreen,
    inverseSurface = DashBrand.Forest,
    inverseOnSurface = Color(0xFFE7F3EC),
    outline = Color(0xFF6F7A73),
    outlineVariant = Color(0xFFBFC9C2),
    surfaceBright = DashBrand.Mist,
    surfaceDim = Color(0xFFD5DED8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEDF5F0),
    surfaceContainer = Color(0xFFE7F0EA),
    surfaceContainerHigh = Color(0xFFE1EAE4),
    surfaceContainerHighest = Color(0xFFDBE5DE),
)

/**
 * Dark theme: near-black, faintly green-grey surfaces so content and the map stand out, with the brand
 * mint kept for actions and highlights only. Each container step is a little lighter, so sheets and
 * cards read as raised without shadows. Text on surfaces is at least 7:1, secondary text at least 4.5:1.
 */
val DashDarkColors = darkColorScheme(
    primary = DashBrand.Mint,
    onPrimary = Color(0xFF00391F),
    primaryContainer = Color(0xFF133A29),
    onPrimaryContainer = DashBrand.Mist3,
    inversePrimary = DashBrand.DeepGreen,
    secondary = Color(0xFFA9C9BA),
    onSecondary = Color(0xFF133528),
    secondaryContainer = Color(0xFF24332D),
    onSecondaryContainer = Color(0xFFCFE6DA),
    tertiary = Color(0xFFA4CDDD),
    onTertiary = Color(0xFF04363F),
    tertiaryContainer = Color(0xFF224D57),
    onTertiaryContainer = Color(0xFFB9EAFE),
    background = Color(0xFF0E1311),
    onBackground = Color(0xFFE8EDEA),
    surface = Color(0xFF0E1311),
    onSurface = Color(0xFFE8EDEA),
    surfaceVariant = Color(0xFF28312D),
    onSurfaceVariant = Color(0xFFA8B3AD),
    surfaceTint = DashBrand.Mint,
    inverseSurface = Color(0xFFE8EDEA),
    inverseOnSurface = Color(0xFF141A17),
    outline = Color(0xFF8A958F),
    // Bright enough that card edges, dividers and empty stars still show on the near-black background.
    outlineVariant = Color(0xFF3A4440),
    surfaceBright = Color(0xFF333D39),
    surfaceDim = Color(0xFF0E1311),
    surfaceContainerLowest = Color(0xFF090C0B),
    surfaceContainerLow = Color(0xFF141A17),
    surfaceContainer = Color(0xFF19201D),
    surfaceContainerHigh = Color(0xFF1D2522),
    surfaceContainerHighest = Color(0xFF28312D),
)
