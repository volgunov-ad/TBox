package vad.dashing.tbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import vad.dashing.tbox.ScreenSource
import vad.dashing.tbox.SettingsViewModel

/** Screen that owns the surrounding panels; null means the main screen. */
internal val LocalScreenSource = staticCompositionLocalOf<ScreenSource?> { null }

@Composable
@ReadOnlyComposable
internal fun currentScreenSource(settingsViewModel: SettingsViewModel): ScreenSource =
    LocalScreenSource.current ?: settingsViewModel
