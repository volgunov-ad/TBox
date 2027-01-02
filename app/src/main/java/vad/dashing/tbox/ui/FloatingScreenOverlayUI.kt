package vad.dashing.tbox.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import vad.dashing.tbox.AppDataManager
import vad.dashing.tbox.AppDataViewModel
import vad.dashing.tbox.AppDataViewModelFactory
import vad.dashing.tbox.CanDataViewModel
import vad.dashing.tbox.FloatingScreenController
import vad.dashing.tbox.FloatingScreenOp
import vad.dashing.tbox.FloatingScreenSource
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.SettingsViewModelFactory
import vad.dashing.tbox.TboxViewModel
import vad.dashing.tbox.ui.theme.TboxAppTheme

/** Holding an empty spot this long brings back a hidden ×. */
internal const val FLOATING_SCREEN_REVEAL_CLOSE_MS = 5_000L

internal fun isFloatingScreenCloseVisible(showClose: Boolean, panelEditing: Boolean, revealed: Boolean): Boolean =
    showClose || panelEditing || revealed

/** Per-window state shared by [MainScreen] and its panels inside a floating screen. */
@Stable
internal class FloatingScreenChrome {
    private val editing = mutableStateMapOf<Any, Boolean>()
    private val panelBounds = HashMap<Any, Rect>()
    var closeRevealed by mutableStateOf(false)
    var cacheNeighborWallpapers: () -> Boolean = { false }

    val panelEditing: Boolean get() = editing.isNotEmpty()

    fun setPanelEditing(key: Any, value: Boolean) {
        if (value) editing[key] = true else editing.remove(key)
    }

    fun setPanelBounds(key: Any, bounds: Rect?) {
        if (bounds == null) panelBounds.remove(key) else panelBounds[key] = bounds
    }

    fun isEmptyAt(point: Offset): Boolean = panelBounds.values.none { it.contains(point) }
}

internal val LocalFloatingScreenChrome = staticCompositionLocalOf<FloatingScreenChrome?> { null }

/** Watches touches without consuming them. */
internal fun Modifier.watchEmptySpaceHold(
    onTouch: () -> Unit,
    isEmptyAt: (Offset) -> Boolean,
    stages: List<Pair<Long, () -> Unit>>,
): Modifier = pointerInput(stages.map { it.first }) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onTouch()
        if (!isEmptyAt(down.position)) return@awaitEachGesture
        var elapsed = 0L
        for ((atMs, action) in stages) {
            val released = withTimeoutOrNull(atMs - elapsed) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || event.changes.size > 1) break
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                true
            }
            if (released != null) return@awaitEachGesture
            elapsed = atMs
            action()
        }
    }
}

/** Content of one floating screen window. Compose dialogs must not open here. */
@Composable
internal fun FloatingScreenOverlayUI(
    source: FloatingScreenSource,
    settingsManager: SettingsManager,
    appDataManager: AppDataManager,
    onRebootTbox: () -> Unit,
    onTripFinishAndStart: () -> Unit,
) {
    val tboxViewModel: TboxViewModel = viewModel()
    val canViewModel: CanDataViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModelFactory(settingsManager, ownsThemeFlushHook = false),
    )
    val appDataViewModel: AppDataViewModel = viewModel(
        factory = AppDataViewModelFactory(appDataManager, settingsManager),
    )
    val currentTheme by tboxViewModel.currentTheme.collectAsStateWithLifecycle()
    val appFontFamilyId by settingsViewModel.appFontFamilyId.collectAsStateWithLifecycle()
    val appTextSizeScales by settingsViewModel.appTextSizeScales.collectAsStateWithLifecycle()
    val uiClickSoundsEnabled by settingsViewModel.uiClickSoundsEnabled.collectAsStateWithLifecycle()
    val lastTouched = FloatingScreenController.lastTouched.collectAsStateWithLifecycle()
    val chrome = remember {
        FloatingScreenChrome().apply { cacheNeighborWallpapers = { lastTouched.value == source.id } }
    }

    TboxAppTheme(theme = currentTheme, fontFamilyId = appFontFamilyId, textSizeScales = appTextSizeScales) {
        CompositionLocalProvider(
            LocalClickSoundEnabled provides uiClickSoundsEnabled,
            LocalLayoutDirection provides LayoutDirection.Ltr,
            LocalScreenSource provides source,
            LocalFloatingScreenChrome provides chrome,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .watchEmptySpaceHold(
                        onTouch = { FloatingScreenController.markTouched(source.id) },
                        isEmptyAt = chrome::isEmptyAt,
                        stages = listOf(FLOATING_SCREEN_REVEAL_CLOSE_MS to { chrome.closeRevealed = true }),
                    ),
            ) {
                MainScreen(
                    tboxViewModel = tboxViewModel,
                    canViewModel = canViewModel,
                    appDataViewModel = appDataViewModel,
                    settingsViewModel = settingsViewModel,
                    onOpenConsole = {},
                    onTboxRestart = onRebootTbox,
                    onTripFinishAndStart = onTripFinishAndStart,
                    onExitWindowMode = { FloatingScreenController.apply(source.id, FloatingScreenOp.HIDE) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
