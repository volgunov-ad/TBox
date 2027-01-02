package vad.dashing.tbox.ui

import vad.dashing.tbox.MainScreenWindowModeExitButtonPosition
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import vad.dashing.tbox.FloatingScreenFrameEdit
import vad.dashing.tbox.FloatingScreenGeometry
import vad.dashing.tbox.FloatingScreenWindowState
import vad.dashing.tbox.PanelPxBounds
import vad.dashing.tbox.R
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
import vad.dashing.tbox.normalizePanelLayoutSnapDp
import vad.dashing.tbox.ui.theme.TboxAppTheme

/** Holding an empty spot this long brings back a hidden ×. */
internal const val FLOATING_SCREEN_REVEAL_CLOSE_MS = 5_000L

internal fun isFloatingScreenCloseVisible(showClose: Boolean, panelEditing: Boolean, revealed: Boolean): Boolean =
    showClose || panelEditing || revealed

/** The «Экран» button stays in panel edit, so a screen without empty space can still be edited. */
internal fun isFloatingScreenFrameButtonVisible(panelEditing: Boolean, frameEditing: Boolean): Boolean =
    panelEditing && !frameEditing

/** What a hold on an empty spot does. */
internal enum class FloatingScreenHoldAction { NONE, START_FRAME_EDIT, END_FRAME_EDIT }

internal fun floatingScreenHoldAction(frameEditEnabled: Boolean, frameEditing: Boolean): FloatingScreenHoldAction = when {
    frameEditing -> FloatingScreenHoldAction.END_FRAME_EDIT
    frameEditEnabled -> FloatingScreenHoldAction.START_FRAME_EDIT
    else -> FloatingScreenHoldAction.NONE
}

/** Per-window state shared by [MainScreen] and its panels inside a floating screen. */
@Stable
internal class FloatingScreenChrome {
    private val editing = mutableStateMapOf<Any, Boolean>()
    private val panelBounds = HashMap<Any, Rect>()
    var closeRevealed by mutableStateOf(false)
    var frameEdit by mutableStateOf<FloatingScreenFrameEdit?>(null)
    val frameEditing: Boolean get() = frameEdit != null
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
@Composable
private fun Modifier.watchEmptySpaceHold(
    onTouch: () -> Unit,
    isEmptyAt: (Offset) -> Boolean,
    stages: List<Pair<Long, () -> Unit>>,
    /** Called when the finger lifts; [heldStill] is false if it moved or a second finger came down. */
    onHoldReleased: (heldStill: Boolean) -> Unit = {},
): Modifier {
    val latestStages by rememberUpdatedState(stages)
    val latestReleased by rememberUpdatedState(onHoldReleased)
    return pointerInput(stages.map { it.first }) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onTouch()
            if (!isEmptyAt(down.position)) return@awaitEachGesture
            var elapsed = 0L
            var fired = false
            var still = true
            for ((atMs, action) in latestStages) {
                val released = withTimeoutOrNull(atMs - elapsed) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (event.changes.size > 1 ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) {
                            still = false
                            break
                        }
                    }
                    true
                }
                if (released != null) {
                    if (fired) latestReleased(still)
                    return@awaitEachGesture
                }
                elapsed = atMs
                fired = true
                action()
            }
            // Every stage fired; still report the release.
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.none { it.id == down.id && it.pressed }) break
            }
            latestReleased(still)
        }
    }
}

/** Content of one floating screen window. Compose dialogs must not open here. */
@Composable
internal fun FloatingScreenOverlayUI(
    source: FloatingScreenSource,
    window: FloatingScreenWindowState,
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
    val config by source.config.collectAsStateWithLifecycle()
    val frameEditEnabled = config.settings.frameEditEnabled
    val longPressMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val density = LocalDensity.current
    val snapStepPx = if (config.settings.layoutSnapEnabled) {
        with(density) { normalizePanelLayoutSnapDp(config.settings.layoutSnapDp).dp.toPx() }
    } else {
        0f
    }
    /** Geometry under the finger; the content follows a move and keeps its size during a resize. */
    var preview by remember { mutableStateOf<FloatingScreenFrameEdit?>(null) }
    /** The window grows to the whole display only after the finger that started edit lifts. */
    var expanded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf<FloatingScreenFrameEdit?>(null) }
    /** Set when a hold started edit; the window expands once that finger lifts. */
    var expandOnRelease by remember { mutableStateOf(false) }
    val fullDisplay = PanelPxBounds(0, 0, window.displayWidth, window.displayHeight)

    fun startFrameEdit() {
        saving = null
        preview = null
        expanded = false
        chrome.frameEdit = FloatingScreenFrameEdit.start(config, window.displayWidth, window.displayHeight, snapStepPx)
    }

    fun endFrameEdit() {
        preview = null
        expanded = false
        expandOnRelease = false
        chrome.frameEdit = null
    }

    fun expandFrameEdit() {
        if (!chrome.frameEditing || expanded) return
        expanded = true
        window.setOverride(fullDisplay)
    }

    fun commit(next: FloatingScreenFrameEdit) {
        chrome.frameEdit = next
        source.saveFrame(next)
        saving = next
    }

    val frameEditing = chrome.frameEditing
    LaunchedEffect(frameEditing) {
        if (frameEditing) {
            delay(FloatingScreenFrameEdit.TIMEOUT_MS)
            endFrameEdit()
        }
    }
    LaunchedEffect(frameEditing, saving) {
        if (frameEditing) return@LaunchedEffect
        val saved = saving
        if (saved != null) {
            // Hold the new bounds until storage catches up, or the window jumps back for a moment.
            withTimeoutOrNull(1_000) {
                source.config.first {
                    FloatingScreenGeometry.resolve(it, saved.displayWidth, saved.displayHeight) == saved.bounds
                }
            }
            saving = null
        }
        if (window.override != null) window.setOverride(null)
    }
    val editRequests by FloatingScreenController.frameEditRequests.collectAsStateWithLifecycle()
    LaunchedEffect(editRequests) {
        if (editRequests[source.id] == null) return@LaunchedEffect
        FloatingScreenController.consumeFrameEditRequest(source.id)
        startFrameEdit()
        expanded = true
        window.setOverride(fullDisplay)
    }

    TboxAppTheme(theme = currentTheme, fontFamilyId = appFontFamilyId, textSizeScales = appTextSizeScales) {
        CompositionLocalProvider(
            LocalClickSoundEnabled provides uiClickSoundsEnabled,
            LocalLayoutDirection provides LayoutDirection.Ltr,
            LocalScreenSource provides source,
            LocalFloatingScreenChrome provides chrome,
        ) {
            val edit = chrome.frameEdit
            val live = preview ?: edit
            Box(modifier = Modifier.fillMaxSize()) {
                val contentBounds = when {
                    edit == null -> null
                    !expanded -> edit.bounds
                    live != null && preview != null &&
                        (live.bounds.width != edit.bounds.width || live.bounds.height != edit.bounds.height) -> edit.bounds
                    else -> live?.bounds ?: edit.bounds
                }
                Box(
                    modifier = (if (contentBounds != null && expanded) Modifier.atPxBounds(contentBounds) else Modifier.fillMaxSize())
                        .clipToBounds()
                        .watchEmptySpaceHold(
                            onTouch = { FloatingScreenController.markTouched(source.id) },
                            onHoldReleased = { heldStill ->
                                if (expandOnRelease) {
                                    expandOnRelease = false
                                    // A finger that moved on was a swipe or a page turn, not a hold.
                                    if (heldStill) expandFrameEdit() else endFrameEdit()
                                }
                            },
                            isEmptyAt = chrome::isEmptyAt,
                            stages = listOfNotNull(
                                longPressMs to {
                                    when (floatingScreenHoldAction(frameEditEnabled, chrome.frameEditing)) {
                                        FloatingScreenHoldAction.START_FRAME_EDIT -> {
                                            startFrameEdit()
                                            expandOnRelease = true
                                        }
                                        FloatingScreenHoldAction.END_FRAME_EDIT -> endFrameEdit()
                                        FloatingScreenHoldAction.NONE -> Unit
                                    }
                                },
                                FLOATING_SCREEN_REVEAL_CLOSE_MS to { chrome.closeRevealed = true },
                            ),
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
                    if (edit != null && !expanded) {
                        Box(Modifier.fillMaxSize().border(2.dp, Color(0xFF00BCD4)))
                    }
                    if (isFloatingScreenFrameButtonVisible(chrome.panelEditing, frameEditing)) {
                        FloatingScreenFrameButton(
                            text = stringResource(R.string.floating_screen_frame_edit),
                            primary = true,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                        ) {
                            startFrameEdit()
                            expanded = true
                            window.setOverride(fullDisplay)
                        }
                    }
                }
                if (edit != null && expanded && contentBounds != null) {
                    FloatingScreenFrameEditor(
                        edit = edit,
                        holdExitMs = longPressMs,
                        onPreview = { preview = it },
                        onCommit = ::commit,
                        onDone = ::endFrameEdit,
                    )
                    // The × stays usable during edit, even when hidden in settings.
                    FloatingScreenEditCloseButton(
                        source = source,
                        bounds = contentBounds,
                        currentTheme = currentTheme,
                        onClick = {
                            endFrameEdit()
                            FloatingScreenController.apply(source.id, FloatingScreenOp.HIDE)
                        },
                    )
                }
            }
        }
    }
}

/** The screen's × drawn above the edit frame, at the same place as on the screen itself. */
@Composable
private fun FloatingScreenEditCloseButton(
    source: FloatingScreenSource,
    bounds: PanelPxBounds,
    currentTheme: Int,
    onClick: () -> Unit,
) {
    val sizeDp by source.mainScreenCornerButtonSizeDp.collectAsStateWithLifecycle()
    val bgLight by source.mainScreenCornerButtonBackgroundLight.collectAsStateWithLifecycle()
    val bgDark by source.mainScreenCornerButtonBackgroundDark.collectAsStateWithLifecycle()
    val iconLight by source.mainScreenCornerButtonIconLight.collectAsStateWithLifecycle()
    val iconDark by source.mainScreenCornerButtonIconDark.collectAsStateWithLifecycle()
    val position by source.mainScreenWindowModeExitButtonPosition.collectAsStateWithLifecycle()
    val dark = currentTheme == 2
    Box(modifier = Modifier.atPxBounds(bounds)) {
        MainScreenDraggableCornerButton(
            iconKey = UiIconCatalog.MAIN_SCREEN_WINDOW_EXIT,
            drawableRes = R.drawable.ic_main_screen_close,
            contentDescription = stringResource(R.string.floating_screen_close_cd),
            iconSize = sizeDp.dp,
            backgroundColor = Color(if (dark) bgDark else bgLight),
            iconTint = Color(if (dark) iconDark else iconLight),
            maxWidthPx = bounds.width.toFloat(),
            maxHeightPx = bounds.height.toFloat(),
            normalizedX = position.x,
            normalizedY = position.y,
            onSaveNormalized = { x, y ->
                source.saveMainScreenWindowModeExitButton(MainScreenWindowModeExitButtonPosition(x, y))
            },
            onClick = onClick,
            layoutSnapStepPx = 0f,
        )
    }
}
