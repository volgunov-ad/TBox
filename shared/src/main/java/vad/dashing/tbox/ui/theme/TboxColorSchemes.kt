package vad.dashing.tbox.ui.theme

import androidx.compose.ui.graphics.Color
import vad.dashing.tbox.DARK_THEME_BACKGROUND_COLOR_PRESET_1_INT
import vad.dashing.tbox.DARK_THEME_BACKGROUND_COLOR_PRESET_2_INT
import vad.dashing.tbox.DARK_THEME_ON_SURFACE_COLOR_INT
import vad.dashing.tbox.DARK_THEME_TEXT_COLOR_PRESET_1_INT
import vad.dashing.tbox.LIGHT_THEME_BACKGROUND_COLOR_PRESET_1_INT
import vad.dashing.tbox.LIGHT_THEME_BACKGROUND_COLOR_PRESET_2_INT
import vad.dashing.tbox.LIGHT_THEME_ON_SURFACE_COLOR_INT
import vad.dashing.tbox.LIGHT_THEME_TEXT_COLOR_PRESET_1_INT

// Shared with the phone app so both look the same.

// Светлая цветовая схема
fun lightColorScheme() = androidx.compose.material3.lightColorScheme(
    primary = Color(0xFF0066CC),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001C3A),
    secondary = Color(0xFF0066CC),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E3FF),
    onSecondaryContainer = Color(0xFF001C3A),
    tertiary = Color(0xFF0066CC),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD6E3FF),
    onTertiaryContainer = Color(0xFF001C3A),
    background = Color(LIGHT_THEME_BACKGROUND_COLOR_PRESET_2_INT),
    onBackground = Color(LIGHT_THEME_TEXT_COLOR_PRESET_1_INT),
    surface = Color(LIGHT_THEME_BACKGROUND_COLOR_PRESET_1_INT),
    onSurface = Color(LIGHT_THEME_ON_SURFACE_COLOR_INT),
    surfaceVariant = Color(0xFFE8ECF0),
    onSurfaceVariant = Color(0xFF211F1F),
    outline = Color(0xFF72777F),
    outlineVariant = Color(0xFFC2C7CF)
)

// Темная цветовая схема
fun darkColorScheme() = androidx.compose.material3.darkColorScheme(
    primary = Color(0xFF0066CC),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF004586),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFA8C7FF),
    onSecondary = Color(0xFF002F5F),
    secondaryContainer = Color(0xFF004586),
    onSecondaryContainer = Color(0xFFD6E3FF),
    tertiary = Color(0xFFA8C7FF),
    onTertiary = Color(0xFF002F5F),
    tertiaryContainer = Color(0xFF004586),
    onTertiaryContainer = Color(0xFFD6E3FF),
    background = Color(DARK_THEME_BACKGROUND_COLOR_PRESET_2_INT),
    onBackground = Color(DARK_THEME_TEXT_COLOR_PRESET_1_INT),
    surface = Color(DARK_THEME_BACKGROUND_COLOR_PRESET_1_INT),
    onSurface = Color(DARK_THEME_ON_SURFACE_COLOR_INT),
    surfaceVariant = Color(0xFF42474E),
    onSurfaceVariant = Color(0xFFC2C7CF),
    outline = Color(0xFF8C9199),
    outlineVariant = Color(0xFF42474E)
)
