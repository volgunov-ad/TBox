package vad.dashing.tbox.ui

import vad.dashing.tbox.FloatingScreenController
import vad.dashing.tbox.FloatingScreenSource
import vad.dashing.tbox.ScreenBackgroundMode
import vad.dashing.tbox.TileEditOwner
import vad.dashing.tbox.ScreenButton
import vad.dashing.tbox.ScreenButtons
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.absoluteValue
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import vad.dashing.tbox.AppDataViewModel
import vad.dashing.tbox.CanDataViewModel
import vad.dashing.tbox.FloatingDashboardTileEditRequestBus
import vad.dashing.tbox.MAIN_SCREEN_LAYOUT_GRID_MIN_SNAP_DP_EXCLUSIVE
import vad.dashing.tbox.MainScreenAddButtonPosition
import vad.dashing.tbox.MainScreenPageNextButtonPosition
import vad.dashing.tbox.MainScreenPagePrevButtonPosition
import vad.dashing.tbox.MainScreenSettingsButtonPosition
import vad.dashing.tbox.MainScreenWindowModeExitButtonPosition
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.TboxViewModel
import vad.dashing.tbox.freeform.FreeformCompanionSession
import vad.dashing.tbox.logicalPageFromMainScreenPagePagerPage
import vad.dashing.tbox.mainScreenPagePagerPageCount
import vad.dashing.tbox.mainScreenPagePagerPageForLogicalPage
import vad.dashing.tbox.normalizePanelLayoutSnapDp

private const val MAIN_SCREEN_PANEL_FADE_MS = 300

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    tboxViewModel: TboxViewModel,
    canViewModel: CanDataViewModel,
    appDataViewModel: AppDataViewModel,
    settingsViewModel: SettingsViewModel,
    onOpenConsole: () -> Unit,
    onTboxRestart: () -> Unit,
    onTripFinishAndStart: () -> Unit,
    modifier: Modifier = Modifier,
    /** When true, this is the window-mode overlay: show exit corner buttons, hide activity-only chrome extras. */
    windowMode: Boolean = false,
    /** Close window mode without restoring MainActivity (X). */
    onExitWindowMode: (() -> Unit)? = null,
    /** Close window mode and restore MainActivity fullscreen (square). */
    onExitWindowModeToFullscreen: (() -> Unit)? = null,
) {
    val screenSource = currentScreenSource(settingsViewModel)
    val buttons = ScreenButtons.of(screenSource, windowMode)
    val floatingChrome = LocalFloatingScreenChrome.current
    val floatingConfig = (screenSource as? FloatingScreenSource)?.config?.collectAsStateWithLifecycle()?.value
    val backgroundMode = floatingConfig?.backgroundMode ?: ScreenBackgroundMode.WALLPAPER
    val context = LocalContext.current
    val mainPanels by screenSource.mainScreenDashboards.collectAsStateWithLifecycle()
    val pageCount by screenSource.mainScreenPageCount.collectAsStateWithLifecycle()
    val normalCurrentPage by screenSource.mainScreenCurrentPage.collectAsStateWithLifecycle()
    val windowModeCurrentPage by
        screenSource.mainScreenWindowModeCurrentPage.collectAsStateWithLifecycle()
    val freeformSession by FreeformCompanionSession.state.collectAsStateWithLifecycle()
    val pinnedOverlayPage = if (windowMode) {
        freeformSession?.pinnedOverlayPage?.let {
            it.coerceIn(1, pageCount.coerceAtLeast(1))
        }
    } else {
        null
    }
    val currentPage = if (windowMode) {
        pinnedOverlayPage ?: windowModeCurrentPage ?: normalCurrentPage
    } else {
        normalCurrentPage
    }
    val settingsBtnPos by settingsViewModel.mainScreenSettingsButtonPosition.collectAsStateWithLifecycle()
    val addBtnPos by screenSource.mainScreenAddButtonPosition.collectAsStateWithLifecycle()
    val pagePrevBtnPos by screenSource.mainScreenPagePrevButtonPosition.collectAsStateWithLifecycle()
    val pageNextBtnPos by screenSource.mainScreenPageNextButtonPosition.collectAsStateWithLifecycle()
    val exitWindowBtnPos by screenSource.mainScreenWindowModeExitButtonPosition.collectAsStateWithLifecycle()
    val restoreWindowBtnPos by
        settingsViewModel.mainScreenWindowModeRestoreButtonPosition.collectAsStateWithLifecycle()
    val cornerBtnSizeDp by screenSource.mainScreenCornerButtonSizeDp.collectAsStateWithLifecycle()
    val cornerBtnBgLight by screenSource.mainScreenCornerButtonBackgroundLight.collectAsStateWithLifecycle()
    val cornerBtnBgDark by screenSource.mainScreenCornerButtonBackgroundDark.collectAsStateWithLifecycle()
    val cornerBtnIconLight by screenSource.mainScreenCornerButtonIconLight.collectAsStateWithLifecycle()
    val cornerBtnIconDark by screenSource.mainScreenCornerButtonIconDark.collectAsStateWithLifecycle()
    val layoutSnapDp by screenSource.mainScreenPanelsLayoutSnapDp.collectAsStateWithLifecycle()
    val layoutSnapEnabled by screenSource.mainScreenPanelsLayoutSnapEnabled.collectAsStateWithLifecycle()
    val showLayoutGrid by screenSource.mainScreenShowLayoutGrid.collectAsStateWithLifecycle()
    val folderLight by screenSource.mainScreenWallpaperLightFolderUri.collectAsStateWithLifecycle()
    val folderDark by screenSource.mainScreenWallpaperDarkFolderUri.collectAsStateWithLifecycle()
    val currentTheme by tboxViewModel.currentTheme.collectAsStateWithLifecycle()
    val forLightTheme = currentTheme != 2
    val activeFolderUriStr = when {
        backgroundMode != ScreenBackgroundMode.WALLPAPER -> ""
        forLightTheme -> folderLight
        else -> folderDark
    }
    val cornerIconSize = cornerBtnSizeDp.dp
    val cornerBackgroundColor = Color(
        if (currentTheme == 2) cornerBtnBgDark else cornerBtnBgLight
    )
    val cornerIconTint = Color(
        if (currentTheme == 2) cornerBtnIconDark else cornerBtnIconLight
    )
    val density = LocalDensity.current
    val normalizedSnapDp = normalizePanelLayoutSnapDp(layoutSnapDp)
    val layoutSnapStepPx = with(density) { normalizedSnapDp.dp.toPx() }
    val effectiveLayoutSnapStepPx = if (layoutSnapEnabled) layoutSnapStepPx else 0f
    val drawLayoutGrid =
        showLayoutGrid && normalizedSnapDp > MAIN_SCREEN_LAYOUT_GRID_MIN_SNAP_DP_EXCLUSIVE
    val layoutGridColor = MaterialTheme.colorScheme.onSurface
    val newMainPanelDefaultName = stringResource(R.string.floating_dashboard_new_panel_default)
    val wallpaperController = remember { MainScreenWallpaperController() }
    var wallpaperCount by remember { mutableIntStateOf(0) }
    var wallpaperWorkEnabled by remember { mutableStateOf(false) }
    var themeActivationReadyMarked by remember { mutableStateOf(false) }
    val multiPage = pageCount > 1
    val showWallpaperNavButtons =
        ScreenButton.WALLPAPER_ARROWS in buttons && multiPage && wallpaperCount > 1 &&
            backgroundMode == ScreenBackgroundMode.WALLPAPER

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        screenSource.flushMainScreenCurrentPage(windowMode)
        screenSource.flushMainScreenWallpaperSelection()
    }

    DisposableEffect(Unit) {
        onDispose {
            screenSource.flushMainScreenCurrentPage(windowMode)
            screenSource.flushMainScreenWallpaperSelection()
        }
    }

    // The bus keeps the request until the editor is dismissed, so a MainActivity recreated or
    // relaunched by A10 LAUNCH_APP (no edit extras) still reopens it. The window-mode overlay never
    // touches it: editing there is blocked before posting.
    val pendingFloatingTileEdit by FloatingDashboardTileEditRequestBus.pending
        .collectAsStateWithLifecycle()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .mainScreenLayoutGrid(
                enabled = drawLayoutGrid,
                stepPx = layoutSnapStepPx,
                lineColor = layoutGridColor,
            )
            .onGloballyPositioned {
                if (!themeActivationReadyMarked) {
                    themeActivationReadyMarked = true
                    if (floatingChrome == null) settingsViewModel.markMainScreenUiReadyForThemeActivation()
                }
                if (!wallpaperWorkEnabled) {
                    wallpaperWorkEnabled = true
                }
            }
    ) {
        MainScreenWallpaperBackground(
            theme = currentTheme,
            screenSource = screenSource,
            currentMainScreenPage = currentPage,
            userScrollEnabled = !multiPage,
            wallpaperController = wallpaperController,
            onWallpaperCountChanged = { wallpaperCount = it },
            folderUriStr = activeFolderUriStr,
            forLightTheme = forLightTheme,
            wallpaperWorkEnabled = wallpaperWorkEnabled,
            modifier = Modifier.fillMaxSize(),
            transparent = backgroundMode == ScreenBackgroundMode.TRANSPARENT,
            cacheNeighbors = floatingChrome?.cacheNeighborWallpapers?.invoke() ?: true,
        )
        val maxWpx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val maxHpx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        if (multiPage) {
            key(pageCount) {
                val pagerPageCount = mainScreenPagePagerPageCount(pageCount)
                val pagePagerState = rememberPagerState(
                    initialPage = mainScreenPagePagerPageForLogicalPage(currentPage, pageCount),
                    pageCount = { pagerPageCount },
                )
                val currentPageState by rememberUpdatedState(currentPage)
                val pinnedOverlayPageState by rememberUpdatedState(pinnedOverlayPage)
                LaunchedEffect(currentPage, pageCount) {
                    val want = mainScreenPagePagerPageForLogicalPage(currentPage, pageCount)
                    if (pagePagerState.currentPage != want) {
                        pagePagerState.animateScrollToPage(want)
                    }
                }
                LaunchedEffect(pagePagerState, pageCount) {
                    snapshotFlow { pagePagerState.settledPage }
                        .distinctUntilChanged()
                        .collectLatest { settled ->
                            // Wrap edges: jump to the real first/last without animating.
                            if (pageCount > 1) {
                                when (settled) {
                                    0 -> {
                                        pagePagerState.scrollToPage(pageCount)
                                        return@collectLatest
                                    }
                                    pageCount + 1 -> {
                                        pagePagerState.scrollToPage(1)
                                        return@collectLatest
                                    }
                                }
                            }
                            val page = logicalPageFromMainScreenPagePagerPage(settled, pageCount)
                                ?: return@collectLatest
                            if (page != currentPageState) {
                                if (windowMode && pinnedOverlayPageState != null) {
                                    // A user-selected page takes over from the launcher pin.
                                    // Persist it as this theme's normal window-mode page.
                                    FreeformCompanionSession.clearPinnedOverlayPage()
                                }
                                screenSource.scheduleSaveMainScreenCurrentPage(page, windowMode)
                            }
                        }
                }
                HorizontalPager(
                    state = pagePagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                ) { pagerPage ->
                    val logicalPage = logicalPageFromMainScreenPagePagerPage(pagerPage, pageCount)
                        ?: return@HorizontalPager
                    val pageOffset = (
                        (pagePagerState.currentPage - pagerPage) + pagePagerState.currentPageOffsetFraction
                        ).absoluteValue
                    val panelAlpha by animateFloatAsState(
                        targetValue = (1f - pageOffset.coerceIn(0f, 1f) * 0.9f).coerceIn(0.1f, 1f),
                        animationSpec = tween(MAIN_SCREEN_PANEL_FADE_MS),
                        label = "main_screen_page_panels_fade",
                    )
                    MainScreenPagePanels(
                        pageNumber = logicalPage,
                        pageCount = pageCount,
                        mainPanels = mainPanels,
                        maxWpx = maxWpx,
                        maxHpx = maxHpx,
                        tboxViewModel = tboxViewModel,
                        canViewModel = canViewModel,
                        appDataViewModel = appDataViewModel,
                        settingsViewModel = settingsViewModel,
                        onRebootTbox = onTboxRestart,
                        onTripFinishAndStart = onTripFinishAndStart,
                        windowMode = windowMode,
                        modifier = Modifier.graphicsLayer { alpha = panelAlpha },
                    )
                }
            }
        } else {
            MainScreenPagePanels(
                pageNumber = currentPage,
                pageCount = pageCount,
                mainPanels = mainPanels,
                maxWpx = maxWpx,
                maxHpx = maxHpx,
                tboxViewModel = tboxViewModel,
                canViewModel = canViewModel,
                appDataViewModel = appDataViewModel,
                settingsViewModel = settingsViewModel,
                onRebootTbox = onTboxRestart,
                onTripFinishAndStart = onTripFinishAndStart,
                windowMode = windowMode,
            )
        }

        if (ScreenButton.SETTINGS in buttons) {
        MainScreenDraggableCornerButton(
            iconKey = UiIconCatalog.MAIN_SCREEN_SETTINGS,
            drawableRes = R.drawable.ic_main_open_console,
            contentDescription = stringResource(R.string.main_open_console_cd),
            iconSize = cornerIconSize,
            backgroundColor = cornerBackgroundColor,
            iconTint = cornerIconTint,
            maxWidthPx = maxWpx,
            maxHeightPx = maxHpx,
            normalizedX = settingsBtnPos.x,
            normalizedY = settingsBtnPos.y,
            onSaveNormalized = { x, y ->
                settingsViewModel.saveMainScreenSettingsButton(MainScreenSettingsButtonPosition(x, y))
            },
            onClick = onOpenConsole,
            layoutSnapStepPx = effectiveLayoutSnapStepPx,
        )
        }

        if (ScreenButton.ADD in buttons) {
            MainScreenDraggableCornerButton(
                iconKey = UiIconCatalog.MAIN_SCREEN_ADD,
                drawableRes = R.drawable.ic_main_screen_add,
                contentDescription = stringResource(R.string.main_screen_add_panel_cd),
                iconSize = cornerIconSize,
                backgroundColor = cornerBackgroundColor,
                iconTint = cornerIconTint,
                maxWidthPx = maxWpx,
                maxHeightPx = maxHpx,
                normalizedX = addBtnPos.x,
                normalizedY = addBtnPos.y,
                onSaveNormalized = { x, y ->
                    screenSource.saveMainScreenAddButton(MainScreenAddButtonPosition(x, y))
                },
                onClick = {
                    screenSource.addMainScreenDashboard(newMainPanelDefaultName, currentPage)
                },
                layoutSnapStepPx = effectiveLayoutSnapStepPx,
            )
        }

        if (showWallpaperNavButtons) {
            MainScreenDraggableCornerButton(
                iconKey = UiIconCatalog.MAIN_SCREEN_WALLPAPER_PREV,
                drawableRes = R.drawable.ic_main_screen_arrow_left,
                contentDescription = stringResource(R.string.main_screen_wallpaper_prev_cd),
                iconSize = cornerIconSize,
                backgroundColor = cornerBackgroundColor,
                iconTint = cornerIconTint,
                maxWidthPx = maxWpx,
                maxHeightPx = maxHpx,
                normalizedX = pagePrevBtnPos.x,
                normalizedY = pagePrevBtnPos.y,
                onSaveNormalized = { x, y ->
                    screenSource.saveMainScreenPagePrevButton(MainScreenPagePrevButtonPosition(x, y))
                },
                onClick = { wallpaperController.step(-1) },
                onHorizontalSwipe = wallpaperController::step,
                layoutSnapStepPx = effectiveLayoutSnapStepPx,
            )
            MainScreenDraggableCornerButton(
                iconKey = UiIconCatalog.MAIN_SCREEN_WALLPAPER_NEXT,
                drawableRes = R.drawable.ic_main_screen_arrow_right,
                contentDescription = stringResource(R.string.main_screen_wallpaper_next_cd),
                iconSize = cornerIconSize,
                backgroundColor = cornerBackgroundColor,
                iconTint = cornerIconTint,
                maxWidthPx = maxWpx,
                maxHeightPx = maxHpx,
                normalizedX = pageNextBtnPos.x,
                normalizedY = pageNextBtnPos.y,
                onSaveNormalized = { x, y ->
                    screenSource.saveMainScreenPageNextButton(MainScreenPageNextButtonPosition(x, y))
                },
                onClick = { wallpaperController.step(1) },
                onHorizontalSwipe = wallpaperController::step,
                layoutSnapStepPx = effectiveLayoutSnapStepPx,
            )
        }

        val closeVisible = floatingChrome == null || floatingConfig == null || isFloatingScreenCloseVisible(
            showClose = floatingConfig.showClose,
            panelEditing = floatingChrome.panelEditing,
            revealed = floatingChrome.closeRevealed,
        ) && !floatingChrome.frameEditing
        if (ScreenButton.CLOSE in buttons && onExitWindowMode != null && closeVisible) {
            MainScreenDraggableCornerButton(
                iconKey = UiIconCatalog.MAIN_SCREEN_WINDOW_EXIT,
                drawableRes = R.drawable.ic_main_screen_close,
                contentDescription = stringResource(
                    if (floatingChrome != null) R.string.floating_screen_close_cd else R.string.main_screen_window_mode_exit_cd,
                ),
                iconSize = cornerIconSize,
                backgroundColor = cornerBackgroundColor,
                iconTint = cornerIconTint,
                maxWidthPx = maxWpx,
                maxHeightPx = maxHpx,
                normalizedX = exitWindowBtnPos.x,
                normalizedY = exitWindowBtnPos.y,
                onSaveNormalized = { x, y ->
                    screenSource.saveMainScreenWindowModeExitButton(
                        MainScreenWindowModeExitButtonPosition(x, y),
                    )
                },
                onClick = onExitWindowMode,
                layoutSnapStepPx = effectiveLayoutSnapStepPx,
            )
        }

        if (ScreenButton.RESTORE in buttons && onExitWindowModeToFullscreen != null) {
            MainScreenDraggableCornerButton(
                iconKey = UiIconCatalog.MAIN_SCREEN_WINDOW_RESTORE,
                drawableRes = R.drawable.ic_main_screen_window_restore,
                contentDescription = stringResource(R.string.main_screen_window_mode_restore_cd),
                iconSize = cornerIconSize,
                backgroundColor = cornerBackgroundColor,
                iconTint = cornerIconTint,
                maxWidthPx = maxWpx,
                maxHeightPx = maxHpx,
                normalizedX = restoreWindowBtnPos.x,
                normalizedY = restoreWindowBtnPos.y,
                onSaveNormalized = { x, y ->
                    settingsViewModel.saveMainScreenWindowModeRestoreButton(
                        MainScreenWindowModeExitButtonPosition(x, y),
                    )
                },
                onClick = onExitWindowModeToFullscreen,
                layoutSnapStepPx = effectiveLayoutSnapStepPx,
            )
        }

        if (!windowMode && floatingChrome == null) {
            pendingFloatingTileEdit?.let { request ->
                val (panelId, widgetIndex, floatingScreenId) = request
                key(request) {
                    when (request.owner) {
                        TileEditOwner.FLOATING_PANEL -> MainScreenFloatingOverlayEdit(
                            panelId = panelId,
                            widgetIndex = widgetIndex,
                            settingsViewModel = settingsViewModel,
                            currentTheme = currentTheme,
                            onDismiss = { FloatingDashboardTileEditRequestBus.clear() },
                        )
                        TileEditOwner.FLOATING_SCREEN -> MainScreenFloatingScreenEdit(
                            screenId = floatingScreenId.orEmpty(),
                            panelId = panelId,
                            widgetIndex = widgetIndex,
                            settingsViewModel = settingsViewModel,
                            currentTheme = currentTheme,
                            onDismiss = {
                                FloatingDashboardTileEditRequestBus.clear()
                                FloatingScreenController.onEditorClosed()
                            },
                        )
                    }
                }
            }
        }
    }
}
