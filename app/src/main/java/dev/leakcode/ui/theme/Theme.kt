package dev.leakcode.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Brand palette: sampled from the supplied logo/banner (red, white, black)
// plus the holiday accents used across the revamp.
val BrandRed = Color(0xFFE8112D)
val BrandGold = Color(0xFFE5B95C)
val BrandPine = Color(0xFF2F6B4F)
val BrandBerry = Color(0xFFC8434B)
val BrandSnow = Color(0xFFEEF3F8)
val BrandBlack = Color(0xFF0A0A0A)
val BrandWhite = Color(0xFFFFFFFF)

// Readable-on-dark variants of the pine/berry accents for diff text.
val PineBright = Color(0xFF63B58A)
val BerryBright = Color(0xFFE8757C)

// Kept for existing callers; maps to the brighter grey used for body copy.
val BrandGrey = Color(0xFFC9D0D8)

/** One radius everywhere: cards, fields, buttons, dialogs. */
val LeakRadius = 12.dp

/** Base spacing unit; use multiples of this. */
val LeakSpacing = 8.dp

/** Minimum touch target for every interactive element. */
val LeakTapTarget = 48.dp

private val LeakCodeColors = darkColorScheme(
    primary = BrandGold,
    onPrimary = BrandBlack,
    primaryContainer = Color(0xFF3A2F16),
    onPrimaryContainer = BrandSnow,
    secondary = BrandPine,
    onSecondary = BrandSnow,
    secondaryContainer = Color(0xFF1B3A2B),
    onSecondaryContainer = BrandSnow,
    tertiary = BrandBerry,
    onTertiary = BrandSnow,
    background = BrandBlack,
    onBackground = BrandSnow,
    surface = Color(0xFF121212),
    onSurface = BrandSnow,
    surfaceVariant = Color(0xFF1C1C1C),
    onSurfaceVariant = BrandGrey,
    outline = Color(0xFF3A3A3A),
    outlineVariant = Color(0xFF262626),
    error = BrandBerry,
    onError = BrandSnow,
)

private val LeakCodeShapes = Shapes(
    extraSmall = RoundedCornerShape(LeakRadius),
    small = RoundedCornerShape(LeakRadius),
    medium = RoundedCornerShape(LeakRadius),
    large = RoundedCornerShape(LeakRadius),
    extraLarge = RoundedCornerShape(LeakRadius),
)

@Composable
fun LeakCodeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LeakCodeColors,
        shapes = LeakCodeShapes,
        content = content,
    )
}
