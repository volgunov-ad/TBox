package vad.dashing.tbox.daynight

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Compose: follow head-unit day/night Settings (not [androidx.compose.foundation.isSystemInDarkTheme]).
 * Starts a shared [HeadUnitDayNightReader] for this process while the composition is active.
 *
 * [HeadUnitDayNightReader.obtain] sync-reads Settings on construction (main / before first frame),
 * so [collectAsState] already has the HU theme for the first paint — no light-flash default.
 */
@Composable
fun rememberIsHeadUnitDarkTheme(): Boolean {
    val appContext = LocalContext.current.applicationContext
    val reader = remember(appContext) { HeadUnitDayNightReader.obtain(appContext) }
    DisposableEffect(reader) {
        reader.start()
        onDispose { reader.stop() }
    }
    val theme by reader.theme.collectAsState(initial = reader.theme.value)
    return theme == HeadUnitDayNightMapping.THEME_DARK
}
