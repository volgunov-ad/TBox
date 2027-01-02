package vad.dashing.tbox

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/** Serial write queue that outlives overlay windows, so a write made just before hiding lands. */
internal object FloatingScreenWrites {
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
            Log.e("FloatingScreens", "write failed", e)
        },
    )
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (block in queue) {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("FloatingScreens", "write failed", e)
                }
            }
        }
    }

    fun enqueue(block: suspend () -> Unit) {
        queue.trySend(block)
    }
    /** Returns once every write queued so far has landed. */
    suspend fun awaitIdle() {
        val done = CompletableDeferred<Unit>()
        enqueue { done.complete(Unit) }
        done.await()
    }
}

/** [StateFlow] view whose [value] is current even without collectors. */
private class DerivedStateFlow<T>(
    private val read: () -> T,
    private val changes: Flow<Any?>,
) : StateFlow<T> {
    override val value: T get() = read()
    override val replayCache: List<T> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        changes.map { read() }.distinctUntilChanged().collect(collector)
        error("unreachable")
    }
}

internal fun <S, T> StateFlow<S>.derive(transform: (S) -> T): StateFlow<T> =
    DerivedStateFlow({ transform(value) }, this)

private fun <A, B, T> derive(a: StateFlow<A>, b: StateFlow<B>, transform: (A, B) -> T): StateFlow<T> =
    DerivedStateFlow({ transform(a.value, b.value) }, merge(a, b))

/** Live state of all floating screens for one owner (activity or overlay window). */
class FloatingScreensStore(
    internal val settingsManager: SettingsManager,
    scope: CoroutineScope,
    initialScreens: List<FloatingScreenConfig> = FloatingScreens.defaults(),
    initialRuntime: Map<String, FloatingScreenRuntime> = emptyMap(),
) {
    private class Patch(val id: String, val transform: (FloatingScreenRuntime) -> FloatingScreenRuntime)

    val screens: StateFlow<List<FloatingScreenConfig>> =
        settingsManager.floatingScreensFlow.stateIn(scope, SharingStarted.Eagerly, initialScreens)

    private val stored = settingsManager.floatingScreensRuntimeFlow
        .stateIn(scope, SharingStarted.Eagerly, initialRuntime)

    /** Writes not yet confirmed by DataStore, so a page change shows at once. */
    private val pending = MutableStateFlow<List<Patch>>(emptyList())

    internal val runtime: StateFlow<Map<String, FloatingScreenRuntime>> =
        derive(stored, pending) { base, patches ->
            if (patches.isEmpty()) {
                base
            } else {
                val out = base.toMutableMap()
                patches.forEach { out[it.id] = it.transform(out[it.id] ?: FloatingScreenRuntime()) }
                out
            }
        }

    internal val collapseStates: StateFlow<Map<String, Boolean>> =
        settingsManager.panelCollapseStatesFlow.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    internal val activeThemeUri: StateFlow<String> =
        settingsManager.activeThemeUriFlow.stateIn(scope, SharingStarted.Eagerly, "")

    private val sources = FloatingScreens.IDS.associateWith { FloatingScreenSource(it, this) }

    fun source(id: String): FloatingScreenSource =
        sources[id] ?: sources.getValue(FloatingScreens.IDS.first())

    fun update(id: String, transform: (FloatingScreenConfig) -> FloatingScreenConfig) {
        FloatingScreenWrites.enqueue { settingsManager.updateFloatingScreen(id, transform) }
    }

    fun reset(context: Context, id: String) {
        val appContext = context.applicationContext
        FloatingScreenController.apply(id, FloatingScreenOp.HIDE)
        FloatingScreenWrites.enqueue {
            val removed = settingsManager.resetFloatingScreen(id) ?: return@enqueue
            FloatingScreenAssets.release(appContext, settingsManager, removed)
            settingsManager.bumpMainScreenWallpaperRevision()
        }
    }

    internal fun updateRuntime(id: String, transform: (FloatingScreenRuntime) -> FloatingScreenRuntime) {
        if (settingsManager.themeActivationInProgressFlow.value) return
        val patch = Patch(id, transform)
        pending.update { it + patch }
        FloatingScreenWrites.enqueue {
            try {
                if (!settingsManager.themeActivationInProgressFlow.value) {
                    settingsManager.updateFloatingScreenRuntime(id, transform)
                    val written = settingsManager.floatingScreensRuntimeFlow.first()
                    // Dropping the patch earlier would flash the old page.
                    withTimeoutOrNull(500) { stored.first { it == written } }
                }
            } finally {
                pending.update { list -> list.filter { it !== patch } }
            }
        }
    }
}

/** [ScreenSource] of one floating screen. */
class FloatingScreenSource internal constructor(
    val id: String,
    private val store: FloatingScreensStore,
) : ScreenSource {
    override val floatingScreenId: String get() = id

    val config: StateFlow<FloatingScreenConfig> =
        store.screens.derive { screens -> screens.firstOrNull { it.id == id } ?: FloatingScreenConfig(id) }

    private val runtime = store.runtime.derive { it[id] ?: FloatingScreenRuntime() }

    private fun <T> select(transform: (FloatingScreenConfig) -> T): StateFlow<T> = config.derive(transform)

    private fun edit(transform: (FloatingScreenConfig) -> FloatingScreenConfig) = store.update(id, transform)

    fun saveFrame(edit: FloatingScreenFrameEdit) = edit(edit::applyTo)

    fun saveFrameEditEnabled(enabled: Boolean) = editSettings { it.copy(frameEditEnabled = enabled) }

    private fun editSettings(transform: (ScreenSettings) -> ScreenSettings) =
        edit { it.copy(settings = transform(it.settings)) }

    private val selectedPanelId = MutableStateFlow("")
    private val deleteInProgressId = MutableStateFlow<String?>(null)

    private fun resolveSelected(panels: List<MainScreenPanelConfig>, selected: String): String =
        panels.firstOrNull { it.id == selected }?.id ?: panels.firstOrNull()?.id.orEmpty()

    private fun selectedPanel(panels: List<MainScreenPanelConfig>, selected: String): MainScreenPanelConfig {
        val resolved = resolveSelected(panels, selected)
        return panels.firstOrNull { it.id == resolved } ?: fallbackPanel(resolved)
    }

    private fun fallbackPanel(panelId: String) = FloatingScreens.newPanel(panelId, panelId, 1)

    private fun <T> selectPanel(transform: (MainScreenPanelConfig) -> T): StateFlow<T> =
        derive(config, selectedPanelId) { c, s -> transform(selectedPanel(c.panels, s)) }

    override val isMainScreenOpenOnBootEnabled = select { it.settings.openOnStart }
    override val mainScreenOpenOnBootDelaySeconds = select { it.settings.openOnStartDelaySeconds }
    override val mainScreenPageCount = select { it.settings.pageCount }
    override val mainScreenWallpaperLightFolderUri = select { it.settings.wallpaperLightFolderUri }
    override val mainScreenWallpaperDarkFolderUri = select { it.settings.wallpaperDarkFolderUri }
    override val isMainScreenWallpaperCrop = select { it.settings.wallpaperCrop }
    override val mainScreenCanvasBackgroundLight = select { it.settings.canvasBackgroundLight }
    override val mainScreenCanvasBackgroundDark = select { it.settings.canvasBackgroundDark }
    override val mainScreenPanelsLayoutSnapDp = select { it.settings.layoutSnapDp }
    override val mainScreenPanelsLayoutSnapEnabled = select { it.settings.layoutSnapEnabled }
    override val mainScreenShowLayoutGrid = select { it.settings.showLayoutGrid }
    override val mainScreenPanelsLiveEditEnabled = select { it.settings.liveEditEnabled }
    override val mainScreenCornerButtonSizeDp = select { it.settings.cornerButtonSizeDp }
    override val mainScreenCornerButtonBackgroundLight = select { it.settings.cornerButtonBackgroundLight }
    override val mainScreenCornerButtonBackgroundDark = select { it.settings.cornerButtonBackgroundDark }
    override val mainScreenCornerButtonIconLight = select { it.settings.cornerButtonIconLight }
    override val mainScreenCornerButtonIconDark = select { it.settings.cornerButtonIconDark }
    override val mainScreenAddButtonPosition = select { it.settings.addButton }
    override val mainScreenPagePrevButtonPosition = select { it.settings.prevButton }
    override val mainScreenPageNextButtonPosition = select { it.settings.nextButton }
    override val mainScreenWindowModeExitButtonPosition = select { it.settings.closeButton }

    override fun saveMainScreenOpenOnBoot(enabled: Boolean) = editSettings { it.copy(openOnStart = enabled) }
    override fun saveMainScreenOpenOnBootDelaySeconds(delaySeconds: Int) = editSettings { it.copy(openOnStartDelaySeconds = delaySeconds) }
    override fun saveMainScreenWallpaperCrop(crop: Boolean) = editSettings { it.copy(wallpaperCrop = crop) }
    override fun saveMainScreenCanvasBackgroundLight(color: Int) = editSettings { it.copy(canvasBackgroundLight = color) }
    override fun saveMainScreenCanvasBackgroundDark(color: Int) = editSettings { it.copy(canvasBackgroundDark = color) }
    override fun saveMainScreenPanelsLayoutSnapDp(snapDp: Int) = editSettings { it.copy(layoutSnapDp = snapDp) }
    override fun saveMainScreenPanelsLayoutSnapEnabled(enabled: Boolean) = editSettings { it.copy(layoutSnapEnabled = enabled) }
    override fun saveMainScreenShowLayoutGrid(enabled: Boolean) = editSettings { it.copy(showLayoutGrid = enabled) }
    override fun saveMainScreenPanelsLiveEditEnabled(enabled: Boolean) = editSettings { it.copy(liveEditEnabled = enabled) }
    override fun saveMainScreenCornerButtonSizeDp(sizeDp: Int) = editSettings { it.copy(cornerButtonSizeDp = sizeDp) }
    override fun saveMainScreenCornerButtonBackgroundLight(color: Int) = editSettings { it.copy(cornerButtonBackgroundLight = color) }
    override fun saveMainScreenCornerButtonBackgroundDark(color: Int) = editSettings { it.copy(cornerButtonBackgroundDark = color) }
    override fun saveMainScreenCornerButtonIconLight(color: Int) = editSettings { it.copy(cornerButtonIconLight = color) }
    override fun saveMainScreenCornerButtonIconDark(color: Int) = editSettings { it.copy(cornerButtonIconDark = color) }
    override fun saveMainScreenAddButton(position: MainScreenAddButtonPosition) = editSettings { it.copy(addButton = position) }
    override fun saveMainScreenPagePrevButton(position: MainScreenPagePrevButtonPosition) = editSettings { it.copy(prevButton = position) }
    override fun saveMainScreenPageNextButton(position: MainScreenPageNextButtonPosition) = editSettings { it.copy(nextButton = position) }
    override fun saveMainScreenWindowModeExitButton(position: MainScreenWindowModeExitButtonPosition) = editSettings { it.copy(closeButton = position) }

    override val isMainScreenPanelEnabled = selectPanel { it.enabled }
    override val isMainScreenPanelClickAction = selectPanel { it.clickAction }
    override val isMainScreenPanelShowTboxDisconnectIndicator = selectPanel { it.showTboxDisconnectIndicator }
    override val mainScreenPanelRows = selectPanel { it.rows }
    override val mainScreenPanelCols = selectPanel { it.cols }
    override val mainScreenPanelGridSpacingDp = selectPanel { normalizePanelGridSpacingDp(it.gridSpacingDp) }
    override val mainScreenPanelPageNumber = selectPanel { it.pageNumber }
    override val mainScreenPanelRelXPercent = selectPanel { (it.relX * 100f).toInt().coerceIn(0, 100) }
    override val mainScreenPanelRelYPercent = selectPanel { (it.relY * 100f).toInt().coerceIn(0, 100) }
    override val mainScreenPanelRelWidthPercent = selectPanel { (it.relWidth * 100f).toInt().coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) }
    override val mainScreenPanelRelHeightPercent = selectPanel { (it.relHeight * 100f).toInt().coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) }

    override val mainScreenDashboards = select { it.panels }
    override val activeMainScreenPanelId: StateFlow<String> =
        derive(config, selectedPanelId) { c, s -> resolveSelected(c.panels, s) }
    override val mainScreenPanelDeleteInProgressId = deleteInProgressId.asStateFlow()
    override val mainScreenCurrentPage: StateFlow<Int> = derive(config, runtime) { c, r ->
        PagingStateNormalizer.normalizeCurrentPage(r.currentPage, c.settings.pageCount)
    }
    override val mainScreenWindowModeCurrentPage: StateFlow<Int?> = MutableStateFlow(null)
    override val mainScreenWallpaperSelectionsByPage = runtime.derive { it.wallpaperSelections }
    override val mainScreenWallpaperEpoch = store.settingsManager.mainScreenWallpaperRevisionFlow
    override val themeActivationInProgress = store.settingsManager.themeActivationInProgressFlow
    override val activeThemeUri = store.activeThemeUri
    override val panelCollapseStates = store.collapseStates

    override fun setPanelCollapsed(panelId: String, collapsed: Boolean) {
        FloatingScreenWrites.enqueue { store.settingsManager.setPanelCollapsed(panelId, collapsed) }
    }

    override fun saveMainScreenPageCount(pageCount: Int) = edit { it.withPageCount(pageCount) }

    override fun scheduleSaveMainScreenCurrentPage(page: Int, windowMode: Boolean) {
        val normalized = PagingStateNormalizer.normalizeCurrentPage(page, config.value.settings.pageCount)
        store.updateRuntime(id) { it.copy(currentPage = normalized) }
    }

    override fun scheduleSaveMainScreenWallpaperSelection(forLightTheme: Boolean, fileName: String, page: Int) {
        if (runtime.value.wallpaperSelections.fileNameFor(page, forLightTheme) == fileName) return
        store.updateRuntime(id) {
            it.copy(wallpaperSelections = it.wallpaperSelections.withFileName(page, forLightTheme, fileName))
        }
    }

    // Runtime writes are queued at once.
    override fun flushMainScreenCurrentPage(windowMode: Boolean) = Unit

    override fun flushMainScreenWallpaperSelection() = Unit

    private fun saveFolder(
        forLightTheme: Boolean,
        uri: String?,
        selection: Pair<Int, String>? = null,
    ) {
        FloatingScreenWrites.enqueue {
            store.settingsManager.editFloatingScreens { screens, runtime ->
                val next = screens.map {
                    if (it.id == id) it.copy(settings = it.settings.withWallpaperFolderUri(forLightTheme, uri)) else it
                }
                val state = runtime[id] ?: FloatingScreenRuntime()
                val selections = when {
                    uri.isNullOrBlank() -> state.wallpaperSelections.clearedForTheme(forLightTheme)
                    selection != null ->
                        state.wallpaperSelections.withFileName(selection.first, forLightTheme, selection.second)
                    else -> state.wallpaperSelections
                }
                next to (runtime + (id to state.copy(wallpaperSelections = selections)))
            }
            store.settingsManager.bumpMainScreenWallpaperRevision()
        }
    }

    override fun saveMainScreenWallpaperLightFolderUri(uriString: String?) = saveFolder(true, uriString)

    override fun saveMainScreenWallpaperDarkFolderUri(uriString: String?) = saveFolder(false, uriString)

    override fun applyMainScreenWallpaperFilesystemFolderPath(rawPath: String, forLightTheme: Boolean) {
        val normalized = normalizeFilesystemWallpaperFolderPath(rawPath) ?: return
        saveFolder(forLightTheme, normalized)
    }

    override fun applyMainScreenWallpaperFromPickedImage(context: Context, pickedUri: Uri, forLightTheme: Boolean) {
        val appContext = context.applicationContext
        FloatingScreenWrites.scope.launch {
            val resolved = resolveWallpaperSourceFromPickedImageUri(appContext, pickedUri)
            var folder = resolved?.folderUriString
            var fileName = resolved?.selectedFileName
            if (resolved != null) {
                val cacheKey = store.settingsManager.activeThemeUriFlow.first().trim()
                if (ThemeCacheKeys.isLikelyCacheKey(cacheKey) &&
                    ThemeApplyTarget.FLOATING_SCREENS in store.settingsManager.activeThemeApplyTargetsFlow.first() &&
                    ThemeMaterialization.isMaterialized(appContext, cacheKey)
                ) {
                    val subDir = FloatingScreenTheme.wallpaperSubDir(id, forLightTheme)
                    fileName = ThemeMaterialization.importPickedWallpaperIntoCache(
                        context = appContext,
                        cacheKey = cacheKey,
                        forLightTheme = forLightTheme,
                        pickedUri = pickedUri,
                        preferredFileName = resolved.selectedFileName,
                        subDirOverride = subDir,
                    )
                    folder = Uri.fromFile(File(ThemeMaterialization.cacheDir(appContext, cacheKey), subDir))
                        .toString()
                }
            }
            if (folder == null || fileName == null) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.settings_main_screen_wallpaper_file_too_large),
                        Toast.LENGTH_LONG,
                    ).show()
                }
                return@launch
            }
            saveFolder(forLightTheme, folder, mainScreenCurrentPage.value to fileName)
        }
    }

    private val panelStates = HashMap<String, StateFlow<MainScreenPanelConfig>>()

    override fun mainScreenPanelConfig(panelId: String): StateFlow<MainScreenPanelConfig> =
        synchronized(panelStates) {
            panelStates.getOrPut(panelId) {
                select { c -> c.panels.firstOrNull { it.id == panelId } ?: fallbackPanel(panelId) }
            }
        }

    private fun editPanels(transform: (List<MainScreenPanelConfig>) -> List<MainScreenPanelConfig>) =
        edit { it.copy(panels = transform(it.panels)) }

    private fun editPanel(panelId: String?, transform: (MainScreenPanelConfig) -> MainScreenPanelConfig) {
        val selected = selectedPanelId.value
        editPanels { panels ->
            val target = panelId ?: resolveSelected(panels, selected)
            panels.map { if (it.id == target) transform(it) else it }
        }
    }

    override fun saveSelectedMainScreenPanelId(panelId: String) {
        selectedPanelId.value = panelId
    }

    override fun addMainScreenDashboard(defaultName: String, pageNumber: Int?) {
        val newId = FloatingScreens.newPanelId(id)
        val page = pageNumber ?: mainScreenCurrentPage.value
        selectedPanelId.value = newId
        editPanels { it + FloatingScreens.newPanel(newId, defaultName, page) }
    }

    override fun deleteMainScreenDashboard(panelId: String) = editPanels { panels -> panels.filter { it.id != panelId } }

    override fun deleteMainScreenPanelFromSettings(panelId: String) {
        if (deleteInProgressId.value != null) return
        val panel = config.value.panels.firstOrNull { it.id == panelId } ?: return
        deleteInProgressId.value = panelId
        if (panel.enabled) editPanel(panelId) { it.copy(enabled = false) }
        FloatingScreenWrites.scope.launch {
            try {
                delay(if (panel.enabled) 2000 else 1000)
                deleteMainScreenDashboard(panelId)
            } finally {
                deleteInProgressId.value = null
            }
        }
    }

    /** Reorders panels; content comes from storage so a concurrent edit is kept. */
    override fun saveMainScreenDashboards(configs: List<MainScreenPanelConfig>) {
        val order = configs.withIndex().associate { it.value.id to it.index }
        editPanels { panels -> panels.sortedBy { order[it.id] ?: Int.MAX_VALUE } }
    }

    override fun saveMainScreenDashboardWidgets(
        panelId: String,
        config: List<FloatingDashboardWidgetConfig>,
        wholePanelFromWidgetDialog: MainScreenWholePanelFieldsForWidgetDialogSave?,
    ) = editPanel(panelId) { mergeMainScreenPanelForWidgetDialogSave(it, config, wholePanelFromWidgetDialog) }

    override fun saveMainScreenPanelLayout(panelId: String, relX: Float, relY: Float, relWidth: Float, relHeight: Float) =
        editPanel(panelId) {
            it.copy(
                relX = relX.coerceIn(0f, 1f),
                relY = relY.coerceIn(0f, 1f),
                relWidth = relWidth.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_FRACTION, 1f),
                relHeight = relHeight.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_FRACTION, 1f),
            )
        }

    override fun saveSelectedMainScreenPanelRelLayoutPercent(
        xPercent: Int,
        yPercent: Int,
        widthPercent: Int,
        heightPercent: Int,
    ) = editPanel(null) {
        it.copy(
            relX = xPercent.coerceIn(0, 100) / 100f,
            relY = yPercent.coerceIn(0, 100) / 100f,
            relWidth = widthPercent.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) / 100f,
            relHeight = heightPercent.coerceIn(MIN_MAIN_SCREEN_PANEL_REL_PERCENT, 100) / 100f,
        )
    }

    override fun saveMainScreenPanelSetting(enabled: Boolean) = editPanel(null) { it.copy(enabled = enabled) }

    override fun saveMainScreenPanelClickAction(enabled: Boolean, panelId: String?) =
        editPanel(panelId) { it.copy(clickAction = enabled) }

    override fun saveMainScreenPanelShowTboxDisconnectIndicator(enabled: Boolean, panelId: String?) =
        editPanel(panelId) { it.copy(showTboxDisconnectIndicator = enabled) }

    override fun saveMainScreenPanelName(panelId: String, name: String) = editPanel(panelId) { it.copy(name = name) }

    override fun saveMainScreenPanelRows(rows: Int, panelId: String?) {
        if (rows in 1..SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION) editPanel(panelId) { it.copy(rows = rows) }
    }

    override fun saveMainScreenPanelCols(cols: Int, panelId: String?) {
        if (cols in 1..SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION) editPanel(panelId) { it.copy(cols = cols) }
    }

    override fun saveMainScreenPanelGridSpacingDp(spacingDp: Int, panelId: String?) =
        editPanel(panelId) { it.copy(gridSpacingDp = normalizePanelGridSpacingDp(spacingDp)) }

    override fun saveMainScreenPanelPageNumber(pageNumber: Int, panelId: String?) {
        val selected = selectedPanelId.value
        edit { screen ->
            val target = panelId ?: resolveSelected(screen.panels, selected)
            val page = PagingStateNormalizer.normalizePanelPageNumber(pageNumber, screen.settings.pageCount)
            screen.copy(panels = screen.panels.map { if (it.id == target) it.copy(pageNumber = page) else it })
        }
    }

    override fun saveMainScreenPanelBackgroundStyle(
        backgroundColorLight: Int?,
        backgroundColorDark: Int?,
        backgroundImageRelPathLight: String?,
        backgroundImageRelPathDark: String?,
        panelShape: Int,
        panelId: String?,
    ) = editPanel(panelId) {
        it.copy(
            panelBackgroundColorLight = backgroundColorLight,
            panelBackgroundColorDark = backgroundColorDark,
            panelBackgroundImageRelPathLight = backgroundImageRelPathLight
                ?.takeIf { path -> PanelBackgroundImageStorage.isAllowedStoredRelPath(path) },
            panelBackgroundImageRelPathDark = backgroundImageRelPathDark
                ?.takeIf { path -> PanelBackgroundImageStorage.isAllowedStoredRelPath(path) },
            panelShape = normalizePanelShape(panelShape),
        )
    }
}
