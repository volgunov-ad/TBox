package vad.dashing.tbox

import android.content.Context
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** `floatingScreens` section of a theme and the per-screen wallpaper folders that go with it. */
object FloatingScreenTheme {
    const val WALLPAPER_DIR = "floating_screen_wallpaper"
    const val ASSETS_WALLPAPER_DIR = "assets/$WALLPAPER_DIR/"
    const val RUNTIME_KEY = "runtime"

    fun wallpaperSubDir(screenId: String, forLightTheme: Boolean): String {
        require(FloatingScreens.isKnownId(screenId)) { "unknown floating screen $screenId" }
        return "$WALLPAPER_DIR/$screenId/${if (forLightTheme) "light" else "dark"}"
    }

    /** Accepts only `<known screen id>/<light|dark>/<file name>`. */
    fun parseWallpaperAssetPath(suffix: String): String? {
        val parts = suffix.split('/')
        if (parts.size != 3) return null
        val (id, variant, name) = parts
        if (!FloatingScreens.isKnownId(id)) return null
        if (variant != "light" && variant != "dark") return null
        if (name.isBlank() || name == "." || name.contains("..") || name.contains('\\')) return null
        return suffix
    }

    fun wallpaperFiles(all: Map<String, ByteArray>, screenId: String, forLightTheme: Boolean): Map<String, ByteArray> {
        val prefix = wallpaperSubDir(screenId, forLightTheme).removePrefix("$WALLPAPER_DIR/") + "/"
        return all.filterKeys { it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) }
    }

    fun section(root: JSONObject): JSONObject? {
        if (ThemeSection.FLOATING_SCREENS !in ThemeSection.parseJsonArray(root.optJSONArray("sections"))) return null
        return root.optJSONObject(ThemeSection.FLOATING_SCREENS.jsonKey)
            ?.takeIf { it.optJSONArray(FloatingScreenCodec.SCREENS_KEY) != null }
    }

    fun section(themeJson: String): JSONObject? =
        runCatching { JSONObject(themeJson) }.getOrNull()?.let { section(it) }

    fun panelArrays(root: JSONObject): List<JSONArray> {
        val screens = section(root)?.optJSONArray(FloatingScreenCodec.SCREENS_KEY) ?: return emptyList()
        return (0 until screens.length()).mapNotNull { screens.optJSONObject(it)?.optJSONArray("panels") }
    }

    suspend fun panels(settingsManager: SettingsManager, sections: Set<ThemeSection>): List<MainScreenPanelConfig> =
        if (ThemeSection.FLOATING_SCREENS in sections) {
            FloatingScreens.allPanels(settingsManager.floatingScreensFlow.first())
        } else {
            emptyList()
        }

    suspend fun buildSection(settingsManager: SettingsManager): JSONObject = JSONObject()
        .put(
            FloatingScreenCodec.SCREENS_KEY,
            FloatingScreenCodec.encodeArray(
                settingsManager.floatingScreensFlow.first(),
                ThemeLayoutExport.floatingScreenPanelCodec(forceUseMbCan = false),
                forTheme = true,
            ),
        )
        .put(RUNTIME_KEY, FloatingScreenCodec.encodeRuntime(settingsManager.floatingScreensRuntimeFlow.first()))

    fun runtimeOf(section: JSONObject): Map<String, FloatingScreenRuntime> =
        FloatingScreenCodec.decodeRuntime(section.optJSONObject(RUNTIME_KEY))

    /** Replaces all five screens; screens missing from [section] return to defaults. */
    suspend fun importSection(
        context: Context,
        settingsManager: SettingsManager,
        section: JSONObject,
        applyTargets: Set<ThemeApplyTarget>,
        cacheKey: String?,
    ) {
        val imported = FloatingScreenCodec.decodeArray(
            section.optJSONArray(FloatingScreenCodec.SCREENS_KEY),
            ThemeLayoutExport.floatingScreenPanelCodec(settingsManager.noTboxConnectFlow.first()),
            forTheme = true,
            onUnknownId = { id ->
                TboxRepository.addLog("WARN", "Themes", "Unknown floating screen id '$id' dropped")
            },
        )
        val reserved = settingsManager.mainScreenDashboardsFlow.first().map { it.id }.toSet() +
            settingsManager.floatingDashboardsFlow.first().map { it.id }
        val lookup = if (cacheKey != null) {
            LauncherAppIconPaths.Lookup(cacheKey, applyTargets)
        } else {
            settingsManager.launcherAppIconLookup()
        }
        val normalized = FloatingScreens.normalize(imported, reserved) { oldId, panel ->
            FloatingScreenAssets.copyForRenamedPanel(context.filesDir, oldId, panel, lookup)
        }
        settingsManager.editFloatingScreens { current, _ ->
            val merged = normalized.map { screen ->
                val local = current.firstOrNull { it.id == screen.id }?.settings ?: ScreenSettings()
                screen.copy(settings = screen.settings.withThemeIndependentFrom(local))
            }
            merged to runtimeOf(section)
        }
    }

    suspend fun applyWallpaperDirs(settingsManager: SettingsManager, cacheDir: File) {
        settingsManager.updateFloatingScreens { screens ->
            screens.map { screen ->
                fun uri(light: Boolean) = ThemeMaterialization.wallpaperFolderUriFromCacheDir(
                    File(cacheDir, wallpaperSubDir(screen.id, light)),
                )
                screen.copy(
                    settings = screen.settings.withWallpaperFolderUri(true, uri(true))
                        .withWallpaperFolderUri(false, uri(false)),
                )
            }
        }
    }
}

/** Files and external widgets bound to the panels of a floating screen. */
object FloatingScreenAssets {

    private fun backgroundPaths(panel: MainScreenPanelConfig): Set<String> =
        ThemeLayoutExport.collectPanelBackgroundPathsFromMain(panel) +
            ThemeLayoutExport.collectTileBackgroundPaths(panel.widgetsConfig) +
            ThemeLayoutExport.collectScreensaverBackgroundPaths(panel.widgetsConfig)

    /** Releases what [removed] used and no remaining panel uses. */
    suspend fun release(context: Context, settingsManager: SettingsManager, removed: FloatingScreenConfig) {
        if (removed.panels.isEmpty()) return
        val screenPanels = settingsManager.allScreenPanelsFlow.first()
        val floatingPanels = settingsManager.floatingDashboardsFlow.first()
        val widgets = screenPanels.flatMap { it.widgetsConfig } +
            floatingPanels.flatMap { it.widgetsConfig } +
            settingsManager.dashboardWidgetsFlow.first()
        val used = ThemeLayoutExport.collectTileBackgroundPaths(widgets) +
            ThemeLayoutExport.collectScreensaverBackgroundPaths(widgets) +
            screenPanels.flatMap { ThemeLayoutExport.collectPanelBackgroundPathsFromMain(it) } +
            floatingPanels.flatMap { ThemeLayoutExport.collectPanelBackgroundPathsFromFloating(it) }
        val usedWidgets = widgets.mapNotNull { it.appWidgetId }.toSet()
        val usedPanels = screenPanels.map { it.id }.toSet() + floatingPanels.map { it.id }

        val filesDir = context.filesDir
        val lookup = settingsManager.launcherAppIconLookup()
        val cacheKey = lookup.activeThemeCacheKey
        val ownCache = ThemeApplyTarget.FLOATING_SCREENS in lookup.activeThemeApplyTargets &&
            ThemeCacheKeys.isLikelyCacheKey(cacheKey)

        removed.panels.forEach { panel ->
            panel.widgetsConfig.mapNotNull { it.appWidgetId }
                .filter { it >= 0 && it !in usedWidgets }
                .forEach { ExternalWidgetHostManager.deleteAppWidgetId(context, it) }
            (backgroundPaths(panel) - used).forEach { path ->
                when {
                    PanelBackgroundImageStorage.isAllowedStoredRelPath(path) -> {
                        PanelBackgroundImageStorage.deleteSharedFile(filesDir, path)
                        if (ownCache) PanelBackgroundImageStorage.deleteThemeCacheFile(filesDir, path, cacheKey)
                    }
                    ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(path) -> {
                        ScreensaverBackgroundImageStorage.deleteSharedFile(filesDir, path)
                        if (ownCache) ScreensaverBackgroundImageStorage.deleteThemeCacheFile(filesDir, path, cacheKey)
                    }
                    else -> {
                        TileBackgroundImageStorage.deleteSharedFile(filesDir, path)
                        if (ownCache) TileBackgroundImageStorage.deleteThemeCacheFile(filesDir, path, cacheKey)
                    }
                }
            }
            if (panel.id !in usedPanels) {
                ThemeLayoutExport.collectHttpRequestIconKeys(panel.id, panel.widgetsConfig).forEach { key ->
                    HttpRequestIconPaths.deleteSharedIcon(filesDir, key)
                    if (ownCache) HttpRequestIconPaths.deleteThemeCacheIcon(filesDir, key, lookup)
                }
            }
        }
    }

    /** Gives a renamed panel its own copies of the files stored under [oldId]. */
    fun copyForRenamedPanel(
        filesDir: File,
        oldId: String,
        panel: MainScreenPanelConfig,
        lookup: LauncherAppIconPaths.Lookup,
    ): MainScreenPanelConfig {
        fun moved(path: String?, target: String, resolve: (String) -> File?, dest: (String) -> File?): String? {
            if (path.isNullOrBlank()) return path
            val source = resolve(path) ?: return path
            val out = dest(target) ?: return path
            return if (copy(source, out)) target else path
        }
        fun panelBg(path: String?, dark: Boolean) = moved(
            path,
            PanelBackgroundImageStorage.relativePathFor(panel.id, dark),
            { PanelBackgroundImageStorage.resolveFile(filesDir, it, lookup) },
            { PanelBackgroundImageStorage.destinationFile(filesDir, it, lookup) },
        )
        fun tileBg(path: String?, index: Int, dark: Boolean) = moved(
            path,
            TileBackgroundImageStorage.relativePathFor(panel.id, index, dark),
            { TileBackgroundImageStorage.resolveFile(filesDir, it, lookup) },
            { TileBackgroundImageStorage.destinationFile(filesDir, it, lookup) },
        )
        panel.widgetsConfig.forEachIndexed { index, widget ->
            if (widget.dataKey != HTTP_REQUEST_WIDGET_DATA_KEY) return@forEachIndexed
            val source = HttpRequestIconPaths.resolveIconFile(
                filesDir, HttpRequestIconPaths.iconKey(oldId, index), lookup,
            ) ?: return@forEachIndexed
            val out = HttpRequestIconPaths.destinationIconFile(
                filesDir, HttpRequestIconPaths.iconKey(panel.id, index), lookup,
            ) ?: return@forEachIndexed
            copy(source, out)
        }
        return panel.copy(
            panelBackgroundImageRelPathLight = panelBg(panel.panelBackgroundImageRelPathLight, false),
            panelBackgroundImageRelPathDark = panelBg(panel.panelBackgroundImageRelPathDark, true),
            widgetsConfig = panel.widgetsConfig.mapIndexed { index, widget ->
                widget.copy(
                    tileBackgroundImageRelPathLight = tileBg(widget.tileBackgroundImageRelPathLight, index, false),
                    tileBackgroundImageRelPathDark = tileBg(widget.tileBackgroundImageRelPathDark, index, true),
                    screensaverBgImageRelPath = moved(
                        widget.screensaverBgImageRelPath,
                        ScreensaverBackgroundImageStorage.relativePathFor(panel.id, index),
                        { ScreensaverBackgroundImageStorage.resolveFile(filesDir, it, lookup) },
                        { ScreensaverBackgroundImageStorage.destinationFile(filesDir, it, lookup) },
                    ),
                )
            },
        )
    }

    private fun copy(source: File, out: File): Boolean = runCatching {
        if (source.canonicalFile != out.canonicalFile) {
            out.parentFile?.mkdirs()
            source.copyTo(out, overwrite = true)
        }
    }.isSuccess
}
