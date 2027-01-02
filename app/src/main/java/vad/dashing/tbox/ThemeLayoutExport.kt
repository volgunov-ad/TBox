package vad.dashing.tbox

import android.content.Context
import androidx.core.net.toUri
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Export/import of theme JSON sections for [.tboxtheme] archives.
 */
object ThemeLayoutExport {

    private const val FORMAT_VERSION = 1
    private const val TYPE = "tbox_theme"

    @JvmName("exportJsonFromSections")
    suspend fun exportJson(
        context: Context,
        settingsManager: SettingsManager,
        sections: Set<ThemeSection>,
    ): String = exportJson(
        context = context,
        settingsManager = settingsManager,
        applyTargets = ThemeApplyTarget.fromLegacySections(sections),
    )

    @JvmName("exportJsonFromApplyTargets")
    suspend fun exportJson(
        context: Context,
        settingsManager: SettingsManager,
        applyTargets: Set<ThemeApplyTarget>,
    ): String {
        val sections = ThemeApplyTarget.exportSectionsFromTargets(applyTargets)
        val root = JSONObject()
        root.put("formatVersion", FORMAT_VERSION)
        root.put("type", TYPE)
        root.put("exportedAtMillis", System.currentTimeMillis())
        root.put("sections", ThemeSection.toJsonArray(sections))
        if (ThemeSection.MAIN_SCREEN in sections) {
            root.put(
                ThemeSection.MAIN_SCREEN.jsonKey,
                buildMainScreenSection(context, settingsManager, applyTargets),
            )
        }
        if (ThemeSection.FLOATING_PANELS in sections) {
            root.put(ThemeSection.FLOATING_PANELS.jsonKey, buildFloatingPanelsSection(context, settingsManager))
        }
        if (ThemeSection.FLOATING_SCREENS in sections) {
            root.put(ThemeSection.FLOATING_SCREENS.jsonKey, FloatingScreenTheme.buildSection(settingsManager))
        }
        if (ThemeSection.APP_ICONS in sections) {
            root.put(ThemeSection.APP_ICONS.jsonKey, buildAppIconsSection(context, settingsManager, sections))
        }
        if (ThemeSection.UI_ICONS in sections) {
            root.put(ThemeSection.UI_ICONS.jsonKey, buildUiIconsSection(context, settingsManager))
        }
        return root.toString(2)
    }

    @JvmName("importJsonFromSections")
    suspend fun importJson(
        context: Context,
        settingsManager: SettingsManager,
        json: String,
    ): Result<Set<ThemeSection>> {
        val sections = parseSectionsFromThemeJson(json)
        return importJson(
            context = context,
            settingsManager = settingsManager,
            json = json,
            applyTargets = ThemeApplyTarget.fromLegacySections(sections),
        ).map { sections }
    }

    @JvmName("importJsonWithApplyTargets")
    suspend fun importJson(
        context: Context,
        settingsManager: SettingsManager,
        json: String,
        applyTargets: Set<ThemeApplyTarget>,
        cacheKey: String? = null,
    ): Result<Unit> {
        val root = runCatching { JSONObject(json) }.getOrElse {
            return Result.failure(IllegalArgumentException("invalid_json"))
        }
        if (root.optString("type") != TYPE) {
            return Result.failure(IllegalArgumentException("unsupported_type"))
        }
        if (root.optInt("formatVersion", -1) < 1) {
            return Result.failure(IllegalArgumentException("unsupported_format_version"))
        }
        val sections = ThemeSection.parseJsonArray(root.optJSONArray("sections"))
        return runCatching {
            if (ThemeSection.MAIN_SCREEN in sections && root.has(ThemeSection.MAIN_SCREEN.jsonKey)) {
                importMainScreenSection(
                    section = root.optJSONObject(ThemeSection.MAIN_SCREEN.jsonKey),
                    sm = settingsManager,
                    applyTargets = applyTargets,
                )
            }
            if (
                ThemeApplyTarget.FLOATING_PANELS in applyTargets &&
                ThemeSection.FLOATING_PANELS in sections &&
                root.has(ThemeSection.FLOATING_PANELS.jsonKey)
            ) {
                importFloatingPanelsSection(
                    root.optJSONObject(ThemeSection.FLOATING_PANELS.jsonKey),
                    settingsManager,
                )
            }
            if (ThemeApplyTarget.FLOATING_SCREENS in applyTargets) {
                FloatingScreenTheme.section(root)?.let { section ->
                    FloatingScreenTheme.importSection(context, settingsManager, section, applyTargets, cacheKey)
                }
            }
        }
    }

    fun parseSectionsFromThemeJson(json: String): Set<ThemeSection> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptySet()
        return ThemeSection.parseJsonArray(root.optJSONArray("sections"))
    }

    fun collectLauncherPackages(widgets: List<FloatingDashboardWidgetConfig>): Set<String> =
        widgets.mapNotNull { widget ->
            widget.launcherAppPackage.trim().takeIf { pkg ->
                pkg.isNotEmpty() &&
                    widgetStoresAppLauncherLaunchSettings(
                        widget.dataKey,
                        widget.httpLaunchAppBeforeRequest && !widget.httpOpenBrowser,
                    )
            }
        }.toSet()

    /** Custom icon packages from music / music-buttons tiles ([mediaPlayers]). */
    fun collectMediaPlayerPackages(widgets: List<FloatingDashboardWidgetConfig>): Set<String> =
        buildSet {
            widgets.forEach { widget ->
                if (!isMusicWidgetDataKey(widget.dataKey)) return@forEach
                addAll(orderedMediaPlayerPackages(widget.mediaPlayers))
                widget.mediaSelectedPlayer.trim().takeIf { it.isNotEmpty() }?.let { selected ->
                    addAll(orderedMediaPlayerPackages(listOf(selected)))
                }
            }
        }

    fun collectTileBackgroundPaths(widgets: List<FloatingDashboardWidgetConfig>): Set<String> =
        buildSet {
            widgets.forEach { widget ->
                widget.tileBackgroundImageRelPathLight?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                widget.tileBackgroundImageRelPathDark?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }

    fun collectScreensaverBackgroundPaths(widgets: List<FloatingDashboardWidgetConfig>): Set<String> =
        buildSet {
            widgets.forEach { widget ->
                widget.screensaverBgImageRelPath
                    ?.trim()
                    ?.takeIf { ScreensaverBackgroundImageStorage.isAllowedStoredRelPath(it) }
                    ?.let { add(it) }
            }
        }

    fun collectPanelBackgroundPathsFromMain(panel: MainScreenPanelConfig): Set<String> =
        panel.collectPanelBackgroundPaths()

    fun collectPanelBackgroundPathsFromFloating(panel: FloatingDashboardConfig): Set<String> =
        panel.collectPanelBackgroundPaths()

    fun collectHttpRequestIconKeys(
        panelStorageId: String,
        widgets: List<FloatingDashboardWidgetConfig>,
    ): Set<String> =
        buildSet {
            widgets.forEachIndexed { index, widget ->
                if (widget.dataKey == HTTP_REQUEST_WIDGET_DATA_KEY) {
                    add(HttpRequestIconPaths.iconKey(panelStorageId, index))
                }
            }
        }

    suspend fun collectPackagesForSections(
        context: Context,
        settingsManager: SettingsManager,
        sections: Set<ThemeSection>,
        lookup: LauncherAppIconPaths.Lookup,
    ): Set<String> {
        if (ThemeSection.APP_ICONS !in sections) return emptySet()
        if (sections == setOf(ThemeSection.APP_ICONS)) {
            return LauncherAppIconPaths.listAllResolvablePackageNames(context.filesDir, lookup)
        }
        val packages = linkedSetOf<String>()
        if (ThemeSection.MAIN_SCREEN in sections) {
            settingsManager.mainScreenDashboardsFlow.first().forEach { panel ->
                packages.addAll(collectLauncherPackages(panel.widgetsConfig))
                packages.addAll(collectMediaPlayerPackages(panel.widgetsConfig))
            }
        }
        FloatingScreenTheme.panels(settingsManager, sections).forEach { panel ->
            packages.addAll(collectLauncherPackages(panel.widgetsConfig))
            packages.addAll(collectMediaPlayerPackages(panel.widgetsConfig))
        }
        if (ThemeSection.FLOATING_PANELS in sections) {
            settingsManager.floatingDashboardsFlow.first().forEach { panel ->
                packages.addAll(collectLauncherPackages(panel.widgetsConfig))
                packages.addAll(collectMediaPlayerPackages(panel.widgetsConfig))
            }
        }
        return packages
    }

    private suspend fun buildAppIconsSection(
        context: Context,
        settingsManager: SettingsManager,
        sections: Set<ThemeSection>,
    ): JSONObject {
        val lookup = settingsManager.launcherAppIconLookup()
        val packages = collectPackagesForSections(context, settingsManager, sections, lookup)
        val httpIconKeys = collectHttpRequestIconKeysForSections(settingsManager, sections)
        val arr = JSONArray()
        packages.sorted().forEach { arr.put(it) }
        val httpArr = JSONArray()
        httpIconKeys.sorted().forEach { httpArr.put(it) }
        return JSONObject()
            .put("packages", arr)
            .put("httpRequestIconKeys", httpArr)
    }

    private suspend fun buildUiIconsSection(
        context: Context,
        settingsManager: SettingsManager,
    ): JSONObject {
        val keys = UiIconPaths.listResolvableKeys(
            filesDir = context.filesDir,
            lookup = settingsManager.launcherAppIconLookup(),
        )
        val arr = JSONArray()
        keys.sorted().forEach { arr.put(it) }
        val preserve = settingsManager.uiIconPreserveColorsFlow.first()
            .filter { it in keys }
            .sorted()
        val preserveArr = JSONArray()
        preserve.forEach { preserveArr.put(it) }
        return JSONObject()
            .put("keys", arr)
            .put("preserveColors", preserveArr)
    }

    private suspend fun collectHttpRequestIconKeysForSections(
        settingsManager: SettingsManager,
        sections: Set<ThemeSection>,
    ): Set<String> {
        if (ThemeSection.APP_ICONS !in sections) return emptySet()
        val keys = linkedSetOf<String>()
        if (ThemeSection.MAIN_SCREEN in sections) {
            settingsManager.mainScreenDashboardsFlow.first().forEach { panel ->
                keys.addAll(collectHttpRequestIconKeys(panel.id, panel.widgetsConfig))
            }
        }
        FloatingScreenTheme.panels(settingsManager, sections).forEach { panel ->
            keys.addAll(collectHttpRequestIconKeys(panel.id, panel.widgetsConfig))
        }
        if (ThemeSection.FLOATING_PANELS in sections) {
            settingsManager.floatingDashboardsFlow.first().forEach { panel ->
                keys.addAll(collectHttpRequestIconKeys(panel.id, panel.widgetsConfig))
            }
        }
        return keys
    }

    private suspend fun buildMainScreenSection(
        context: Context,
        sm: SettingsManager,
        applyTargets: Set<ThemeApplyTarget>,
    ): JSONObject {
        val includePanels = ThemeApplyTarget.MAIN_SCREEN_PANELS in applyTargets
        val includeWallpapers = ThemeApplyTarget.MAIN_SCREEN_WALLPAPERS in applyTargets
        val o = JSONObject()
        if (includePanels) {
            o.put("pageCount", sm.mainScreenPageCountFlow.first())
            o.put("currentPage", sm.mainScreenCurrentPageFlow.first())
            o.put("theme", buildVisualTheme(sm))
            o.put("settingsButton", buildNormalizedPosition(sm.mainScreenSettingsButtonFlow.first()))
            o.put("addButton", buildNormalizedPosition(sm.mainScreenAddButtonFlow.first()))
            o.put("pagePrevButton", buildNormalizedPosition(sm.mainScreenPagePrevButtonFlow.first()))
            o.put("pageNextButton", buildNormalizedPosition(sm.mainScreenPageNextButtonFlow.first()))
            o.put("exitWindowModeButton", buildNormalizedPosition(sm.mainScreenWindowModeExitButtonFlow.first()))
            o.put(
                "restoreWindowModeButton",
                buildNormalizedPosition(sm.mainScreenWindowModeRestoreButtonFlow.first()),
            )
            o.put("panels", buildMainScreenPanels(context, sm))
        }
        if (includeWallpapers) {
            if (!includePanels) {
                o.put("currentPage", sm.mainScreenCurrentPageFlow.first())
            }
            o.put(
                MainScreenWallpaperSelectionsByPage.JSON_KEY,
                sm.mainScreenWallpaperSelectionByPageFlow.first().toJson(),
            )
            val lightFolderStr = sm.mainScreenWallpaperLightFolderUriFlow.first()
            if (lightFolderStr.isNotBlank()) {
                val lightImages = listSortedWallpaperImagesInFolder(context, lightFolderStr.toUri())
                if (lightImages.isNotEmpty()) {
                    o.put("wallpaperLightFolderBundledPath", ThemeBundleExport.ASSETS_WALLPAPER_LIGHT_DIR)
                }
            }
            val darkFolderStr = sm.mainScreenWallpaperDarkFolderUriFlow.first()
            if (darkFolderStr.isNotBlank()) {
                val darkImages = listSortedWallpaperImagesInFolder(context, darkFolderStr.toUri())
                if (darkImages.isNotEmpty()) {
                    o.put("wallpaperDarkFolderBundledPath", ThemeBundleExport.ASSETS_WALLPAPER_DARK_DIR)
                }
            }
        }
        return o
    }

    private suspend fun buildFloatingPanelsSection(context: Context, sm: SettingsManager): JSONObject {
        val o = JSONObject()
        o.put("panels", buildFloatingPanels(context, sm))
        return o
    }

    private suspend fun buildVisualTheme(sm: SettingsManager): JSONObject {
        val o = JSONObject()
        val canvas = JSONObject()
        canvas.put("light", colorIntToHex(sm.mainScreenCanvasBackgroundLightFlow.first()))
        canvas.put("dark", colorIntToHex(sm.mainScreenCanvasBackgroundDarkFlow.first()))
        o.put("canvasBackground", canvas)
        val cornerBg = JSONObject()
        cornerBg.put("light", colorIntToHex(sm.mainScreenCornerButtonBackgroundLightFlow.first()))
        cornerBg.put("dark", colorIntToHex(sm.mainScreenCornerButtonBackgroundDarkFlow.first()))
        val cornerIcon = JSONObject()
        cornerIcon.put("light", colorIntToHex(sm.mainScreenCornerButtonIconLightFlow.first()))
        cornerIcon.put("dark", colorIntToHex(sm.mainScreenCornerButtonIconDarkFlow.first()))
        val cornerButtons = JSONObject()
        cornerButtons.put("sizeDp", sm.mainScreenCornerButtonSizeDpFlow.first())
        cornerButtons.put("background", cornerBg)
        cornerButtons.put("icon", cornerIcon)
        o.put("cornerButtons", cornerButtons)
        o.put("wallpaperCrop", sm.mainScreenWallpaperCropFlow.first())
        val presetsArr = JSONArray()
        sm.widgetColorPresetSlotsFlow.first().forEach { presetsArr.put(colorIntToHex(it)) }
        o.put("colorPresets", presetsArr)
        val typography = JSONObject()
        typography.put("fontFamily", TboxFontFamily.fromId(sm.appFontFamilyIdFlow.first()).slug)
        o.put("typography", typography)
        return o
    }

    private fun buildNormalizedPosition(pos: MainScreenSettingsButtonPosition): JSONObject =
        JSONObject().apply {
            put("x", pos.x.toDouble())
            put("y", pos.y.toDouble())
        }

    private fun buildNormalizedPosition(pos: MainScreenAddButtonPosition): JSONObject =
        JSONObject().apply {
            put("x", pos.x.toDouble())
            put("y", pos.y.toDouble())
        }

    private fun buildNormalizedPosition(pos: MainScreenPagePrevButtonPosition): JSONObject =
        JSONObject().apply {
            put("x", pos.x.toDouble())
            put("y", pos.y.toDouble())
        }

    private fun buildNormalizedPosition(pos: MainScreenPageNextButtonPosition): JSONObject =
        JSONObject().apply {
            put("x", pos.x.toDouble())
            put("y", pos.y.toDouble())
        }

    private fun buildNormalizedPosition(pos: MainScreenWindowModeExitButtonPosition): JSONObject =
        JSONObject().apply {
            put("x", pos.x.toDouble())
            put("y", pos.y.toDouble())
        }

    internal fun floatingScreenPanelCodec(forceUseMbCan: Boolean): FloatingScreenPanelCodec =
        object : FloatingScreenPanelCodec {
            override fun encode(panels: List<MainScreenPanelConfig>): JSONArray = encodeMainScreenPanels(panels)

            override fun decode(array: JSONArray, pageCount: Int): List<MainScreenPanelConfig> =
                decodeMainScreenPanels(array, pageCount, forceUseMbCan)
        }

    private suspend fun buildMainScreenPanels(context: Context, sm: SettingsManager): JSONArray =
        encodeMainScreenPanels(sm.mainScreenDashboardsFlow.first())

    private fun encodeMainScreenPanels(panels: List<MainScreenPanelConfig>): JSONArray {
        val arr = JSONArray()
        panels.forEach { panel ->
            val o = JSONObject()
            o.put("id", panel.id)
            o.put("name", panel.name)
            o.put("enabled", panel.enabled)
            o.put("positionMode", "remaining")
            o.put(
                "grid",
                JSONObject().apply {
                    put("rows", panel.rows)
                    put("cols", panel.cols)
                    if (panel.gridSpacingDp != DEFAULT_PANEL_GRID_SPACING_DP) {
                        put("spacingDp", panel.gridSpacingDp)
                    }
                },
            )
            o.put(
                "position",
                JSONObject().apply {
                    put("x", panel.relX.toDouble())
                    put("y", panel.relY.toDouble())
                },
            )
            o.put(
                "size",
                JSONObject().apply {
                    put("width", panel.relWidth.toDouble())
                    put("height", panel.relHeight.toDouble())
                },
            )
            o.put("background", panel.background)
            o.put("clickAction", panel.clickAction)
            o.put("showTboxDisconnectIndicator", panel.showTboxDisconnectIndicator)
            o.put("pageNumber", panel.pageNumber)
            putPanelCollapseFields(o, panel)
            putPanelBackgroundStyleFieldsTheme(
                o = o,
                backgroundColorLight = panel.panelBackgroundColorLight,
                backgroundColorDark = panel.panelBackgroundColorDark,
                backgroundImageRelPathLight = panel.panelBackgroundImageRelPathLight,
                backgroundImageRelPathDark = panel.panelBackgroundImageRelPathDark,
                panelShape = panel.panelShape,
            )
            o.put("widgets", serializeWidgetConfigsToJsonArray(panel.widgetsConfig))
            arr.put(o)
        }
        return arr
    }

    private suspend fun buildFloatingPanels(context: Context, sm: SettingsManager): JSONArray {
        val arr = JSONArray()
        sm.floatingDashboardsFlow.first().forEach { panel ->
            val o = JSONObject()
            o.put("id", panel.id)
            o.put("name", panel.name)
            o.put("enabled", panel.enabled)
            o.put(
                "grid",
                JSONObject().apply {
                    put("rows", panel.rows)
                    put("cols", panel.cols)
                    if (panel.gridSpacingDp != DEFAULT_PANEL_GRID_SPACING_DP) {
                        put("spacingDp", panel.gridSpacingDp)
                    }
                },
            )
            o.put("width", panel.width)
            o.put("height", panel.height)
            o.put("startX", panel.startX)
            o.put("startY", panel.startY)
            o.put("background", panel.background)
            o.put("clickAction", panel.clickAction)
            o.put("showTboxDisconnectIndicator", panel.showTboxDisconnectIndicator)
            putPanelCollapseFields(o, panel)
            putPanelBackgroundStyleFieldsTheme(
                o = o,
                backgroundColorLight = panel.panelBackgroundColorLight,
                backgroundColorDark = panel.panelBackgroundColorDark,
                backgroundImageRelPathLight = panel.panelBackgroundImageRelPathLight,
                backgroundImageRelPathDark = panel.panelBackgroundImageRelPathDark,
                panelShape = panel.panelShape,
            )
            o.put("widgets", serializeWidgetConfigsToJsonArray(panel.widgetsConfig))
            arr.put(o)
        }
        return arr
    }

    private suspend fun importMainScreenSection(
        section: JSONObject?,
        sm: SettingsManager,
        applyTargets: Set<ThemeApplyTarget>,
    ) {
        if (section == null) return
        if (ThemeApplyTarget.MAIN_SCREEN_PANELS in applyTargets) {
            if (section.has("pageCount")) {
                sm.saveMainScreenPageCount(section.optInt("pageCount", SettingsManager.DEFAULT_MAIN_SCREEN_PAGE_COUNT))
            }
            if (section.has("currentPage")) {
                sm.saveMainScreenCurrentPage(
                    section.optInt("currentPage", SettingsManager.DEFAULT_MAIN_SCREEN_CURRENT_PAGE),
                )
            }
            importVisualTheme(section.optJSONObject("theme"), sm)
            importMainScreenButtons(section, sm)
            importMainScreenPanels(section.optJSONArray("panels"), sm)
        }
    }

    private suspend fun importVisualTheme(theme: JSONObject?, sm: SettingsManager) {
        if (theme == null) return
        theme.optJSONObject("canvasBackground")?.let { canvas ->
            colorHexToIntOrNull(canvas.optString("light"))?.let { sm.saveMainScreenCanvasBackgroundLight(it) }
            colorHexToIntOrNull(canvas.optString("dark"))?.let { sm.saveMainScreenCanvasBackgroundDark(it) }
        }
        theme.optJSONObject("cornerButtons")?.let { cornerButtons ->
            val sizeDp = cornerButtons.optInt("sizeDp", -1)
            if (sizeDp > 0) sm.saveMainScreenCornerButtonSizeDp(sizeDp)
            cornerButtons.optJSONObject("background")?.let { bg ->
                colorHexToIntOrNull(bg.optString("light"))?.let { sm.saveMainScreenCornerButtonBackgroundLight(it) }
                colorHexToIntOrNull(bg.optString("dark"))?.let { sm.saveMainScreenCornerButtonBackgroundDark(it) }
            }
            cornerButtons.optJSONObject("icon")?.let { icon ->
                colorHexToIntOrNull(icon.optString("light"))?.let { sm.saveMainScreenCornerButtonIconLight(it) }
                colorHexToIntOrNull(icon.optString("dark"))?.let { sm.saveMainScreenCornerButtonIconDark(it) }
            }
        }
        if (theme.has("wallpaperCrop")) {
            sm.saveMainScreenWallpaperCrop(theme.optBoolean("wallpaperCrop"))
        }
        theme.optJSONObject("typography")?.optString("fontFamily")?.let { slug ->
            TboxFontFamily.fromSlug(slug)?.let { sm.saveAppFontFamilyId(it.id) }
        }
        theme.optJSONArray("colorPresets")?.let { presets ->
            for (i in 0 until presets.length()) {
                colorHexToIntOrNull(presets.optString(i))?.let { color ->
                    if (i < SettingsManager.WIDGET_COLOR_PRESET_SLOT_COUNT) {
                        sm.saveWidgetColorPresetSlot(i, color)
                    }
                }
            }
        }
    }

    private suspend fun importMainScreenButtons(section: JSONObject, sm: SettingsManager) {
        section.optJSONObject("settingsButton")?.let { btn ->
            sm.saveMainScreenSettingsButton(
                MainScreenSettingsButtonPosition(
                    x = btn.optDouble("x", MainScreenSettingsButtonPosition.Default.x.toDouble()).toFloat(),
                    y = btn.optDouble("y", MainScreenSettingsButtonPosition.Default.y.toDouble()).toFloat(),
                ),
            )
        }
        section.optJSONObject("addButton")?.let { btn ->
            sm.saveMainScreenAddButton(
                MainScreenAddButtonPosition(
                    x = btn.optDouble("x", MainScreenAddButtonPosition.Default.x.toDouble()).toFloat(),
                    y = btn.optDouble("y", MainScreenAddButtonPosition.Default.y.toDouble()).toFloat(),
                ),
            )
        }
        section.optJSONObject("pagePrevButton")?.let { btn ->
            sm.saveMainScreenPagePrevButton(
                MainScreenPagePrevButtonPosition(
                    x = btn.optDouble("x", MainScreenPagePrevButtonPosition.Default.x.toDouble()).toFloat(),
                    y = btn.optDouble("y", MainScreenPagePrevButtonPosition.Default.y.toDouble()).toFloat(),
                ),
            )
        }
        section.optJSONObject("pageNextButton")?.let { btn ->
            sm.saveMainScreenPageNextButton(
                MainScreenPageNextButtonPosition(
                    x = btn.optDouble("x", MainScreenPageNextButtonPosition.Default.x.toDouble()).toFloat(),
                    y = btn.optDouble("y", MainScreenPageNextButtonPosition.Default.y.toDouble()).toFloat(),
                ),
            )
        }
        section.optJSONObject("exitWindowModeButton")?.let { btn ->
            sm.saveMainScreenWindowModeExitButton(
                MainScreenWindowModeExitButtonPosition(
                    x = btn.optDouble(
                        "x",
                        MainScreenWindowModeExitButtonPosition.Default.x.toDouble(),
                    ).toFloat(),
                    y = btn.optDouble(
                        "y",
                        MainScreenWindowModeExitButtonPosition.Default.y.toDouble(),
                    ).toFloat(),
                ),
            )
        }
        section.optJSONObject("restoreWindowModeButton")?.let { btn ->
            sm.saveMainScreenWindowModeRestoreButton(
                MainScreenWindowModeExitButtonPosition(
                    x = btn.optDouble(
                        "x",
                        MainScreenWindowModeExitButtonPosition.RestoreFullscreenDefault.x.toDouble(),
                    ).toFloat(),
                    y = btn.optDouble(
                        "y",
                        MainScreenWindowModeExitButtonPosition.RestoreFullscreenDefault.y.toDouble(),
                    ).toFloat(),
                ),
            )
        }
    }

    private suspend fun importMainScreenPanels(panels: JSONArray?, sm: SettingsManager) {
        if (panels == null || panels.length() == 0) return
        val pageCount = sm.mainScreenPageCountFlow.first()
        val configs = decodeMainScreenPanels(panels, pageCount, sm.noTboxConnectFlow.first())
        if (configs.isNotEmpty()) {
            sm.saveMainScreenDashboards(configs)
        }
    }

    private fun decodeMainScreenPanels(
        panels: JSONArray,
        pageCount: Int,
        forceUseMbCan: Boolean,
    ): List<MainScreenPanelConfig> {
        val configs = mutableListOf<MainScreenPanelConfig>()
        for (i in 0 until panels.length()) {
            val o = panels.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            if (id.isEmpty()) continue
            val grid = o.optJSONObject("grid")
            val position = o.optJSONObject("position")
            val size = o.optJSONObject("size")
            val relWidth = (size?.optDouble("width", 0.4)?.toFloat() ?: 0.4f)
                .coerceIn(MIN_MAIN_SCREEN_PANEL_REL_FRACTION, 1f)
            val relHeight = (size?.optDouble("height", 0.3)?.toFloat() ?: 0.3f)
                .coerceIn(MIN_MAIN_SCREEN_PANEL_REL_FRACTION, 1f)
            val mode = o.optString("positionMode", "absolute").trim().lowercase()
            val rawX = (position?.optDouble("x", 0.05)?.toFloat() ?: 0.05f).coerceIn(0f, 1f)
            val rawY = (position?.optDouble("y", 0.1)?.toFloat() ?: 0.1f).coerceIn(0f, 1f)
            val relX = if (mode == "remaining") {
                rawX
            } else {
                val maxAbsX = (1f - relWidth).coerceAtLeast(0f)
                val absX = rawX.coerceIn(0f, maxAbsX)
                if (maxAbsX <= 0f) 0f else (absX / maxAbsX).coerceIn(0f, 1f)
            }
            val relY = if (mode == "remaining") {
                rawY
            } else {
                val maxAbsY = (1f - relHeight).coerceAtLeast(0f)
                val absY = rawY.coerceIn(0f, maxAbsY)
                if (maxAbsY <= 0f) 0f else (absY / maxAbsY).coerceIn(0f, 1f)
            }
            val style = parsePanelBackgroundStyleFieldsTheme(o)
            val stripThickness = normalizePanelCollapseStripThicknessDp(
                o.optInt("collapseStripThicknessDp", DEFAULT_PANEL_COLLAPSE_STRIP_THICKNESS_DP),
            )
            configs.add(
                MainScreenPanelConfig(
                    id = id,
                    name = o.optString("name").ifBlank { id },
                    enabled = o.optBoolean("enabled", true),
                    widgetsConfig = WidgetsRepository.preferUseMbCanVhalOnConfigs(
                        parseWidgetConfigsFromAny(o.opt("widgets")),
                        forceUseMbCan,
                    ),
                    rows = (grid?.optInt("rows", 1) ?: 1)
                        .coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
                    cols = (grid?.optInt("cols", 1) ?: 1)
                        .coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
                    relX = relX,
                    relY = relY,
                    relWidth = relWidth,
                    relHeight = relHeight,
                    background = o.optBoolean("background", false),
                    clickAction = o.optBoolean("clickAction", false),
                    showTboxDisconnectIndicator = o.optBoolean("showTboxDisconnectIndicator", false),
                    pageNumber = PagingStateNormalizer.normalizePanelPageNumber(
                        o.optInt("pageNumber", SettingsManager.DEFAULT_MAIN_SCREEN_PANEL_PAGE_NUMBER),
                        pageCount,
                    ),
                    gridSpacingDp = normalizePanelGridSpacingDp(
                        grid?.optInt("spacingDp", DEFAULT_PANEL_GRID_SPACING_DP)
                            ?: DEFAULT_PANEL_GRID_SPACING_DP
                    ),
                    collapseEdge = PanelCollapseEdge.fromStorage(o.optString("collapseEdge")).storageValue,
                    collapseStripThicknessDp = stripThickness,
                    collapseTouchZoneThicknessDp = normalizePanelCollapseTouchZoneThicknessDp(
                        o.optInt("collapseTouchZoneThicknessDp", stripThickness),
                        stripThickness,
                    ),
                    collapseStripLengthPercentCollapsed = normalizePanelCollapseStripLengthPercent(
                        o.optInt(
                            "collapseStripLengthPercentCollapsed",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseStripLengthPercentExpanded = normalizePanelCollapseStripLengthPercent(
                        o.optInt(
                            "collapseStripLengthPercentExpanded",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseStripPositionPercentCollapsed = normalizePanelCollapseStripPositionPercent(
                        o.optInt(
                            "collapseStripPositionPercentCollapsed",
                            DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
                        ),
                        o.optInt(
                            "collapseStripLengthPercentCollapsed",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseStripPositionPercentExpanded = normalizePanelCollapseStripPositionPercent(
                        o.optInt(
                            "collapseStripPositionPercentExpanded",
                            DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
                        ),
                        o.optInt(
                            "collapseStripLengthPercentExpanded",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseTouchZoneMatchStrip = o.optBoolean(
                        "collapseTouchZoneMatchStrip",
                        DEFAULT_PANEL_COLLAPSE_TOUCH_ZONE_MATCH_STRIP,
                    ),
                    collapseStripColorLight = colorHexToIntOrNull(
                        o.optString("collapseStripColorLight"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_COLOR_LIGHT,
                    collapseStripColorDark = colorHexToIntOrNull(
                        o.optString("collapseStripColorDark"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_COLOR_DARK,
                    collapseStripExpandedColorLight = colorHexToIntOrNull(
                        o.optString("collapseStripExpandedColorLight"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_EXPANDED_COLOR_LIGHT,
                    collapseStripExpandedColorDark = colorHexToIntOrNull(
                        o.optString("collapseStripExpandedColorDark"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_EXPANDED_COLOR_DARK,
                    collapseOnStripTap = o.optBoolean(
                        "collapseOnStripTap",
                        DEFAULT_PANEL_COLLAPSE_ON_STRIP_TAP,
                    ),
                    collapseOnStripDoubleTap = o.optBoolean(
                        "collapseOnStripDoubleTap",
                        DEFAULT_PANEL_COLLAPSE_ON_STRIP_DOUBLE_TAP,
                    ),
                    collapseOnTileTap = o.optBoolean(
                        "collapseOnTileTap",
                        DEFAULT_PANEL_COLLAPSE_ON_TILE_TAP,
                    ),
                    collapseOnTileTapDelaySec = normalizePanelCollapseOnTileTapDelaySec(
                        o.optInt(
                            "collapseOnTileTapDelaySec",
                            DEFAULT_PANEL_COLLAPSE_ON_TILE_TAP_DELAY_SEC,
                        ),
                    ),
                    panelBackgroundColorLight = style.backgroundColorLight,
                    panelBackgroundColorDark = style.backgroundColorDark,
                    panelBackgroundImageRelPathLight = style.backgroundImageRelPathLight,
                    panelBackgroundImageRelPathDark = style.backgroundImageRelPathDark,
                    panelShape = style.panelShape,
                ),
            )
        }
        return configs
    }

    private suspend fun importFloatingPanelsSection(section: JSONObject?, sm: SettingsManager) {
        importFloatingPanels(section?.optJSONArray("panels"), sm)
    }

    private suspend fun importFloatingPanels(panels: JSONArray?, sm: SettingsManager) {
        if (panels == null || panels.length() == 0) return
        val forceUseMbCan = sm.noTboxConnectFlow.first()
        val configs = mutableListOf<FloatingDashboardConfig>()
        for (i in 0 until panels.length()) {
            val o = panels.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            if (id.isEmpty()) continue
            val grid = o.optJSONObject("grid")
            val style = parsePanelBackgroundStyleFieldsTheme(o)
            val stripThickness = normalizePanelCollapseStripThicknessDp(
                o.optInt("collapseStripThicknessDp", DEFAULT_PANEL_COLLAPSE_STRIP_THICKNESS_DP),
            )
            configs.add(
                FloatingDashboardConfig(
                    id = id,
                    name = o.optString("name").ifBlank { id },
                    enabled = o.optBoolean("enabled", false),
                    widgetsConfig = WidgetsRepository.preferUseMbCanVhalOnConfigs(
                        parseWidgetConfigsFromAny(o.opt("widgets")),
                        forceUseMbCan,
                    ),
                    rows = (grid?.optInt("rows", 1) ?: 1)
                        .coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
                    cols = (grid?.optInt("cols", 1) ?: 1)
                        .coerceIn(1, SettingsManager.DASHBOARD_PANEL_MAX_GRID_DIMENSION),
                    width = o.optInt("width", 100),
                    height = o.optInt("height", 100),
                    startX = o.optInt("startX", 50),
                    startY = o.optInt("startY", 50),
                    background = o.optBoolean("background", false),
                    clickAction = o.optBoolean("clickAction", true),
                    showTboxDisconnectIndicator = o.optBoolean("showTboxDisconnectIndicator", true),
                    gridSpacingDp = normalizePanelGridSpacingDp(
                        grid?.optInt("spacingDp", DEFAULT_PANEL_GRID_SPACING_DP)
                            ?: DEFAULT_PANEL_GRID_SPACING_DP
                    ),
                    collapseEdge = PanelCollapseEdge.fromStorage(o.optString("collapseEdge")).storageValue,
                    collapseStripThicknessDp = stripThickness,
                    collapseTouchZoneThicknessDp = normalizePanelCollapseTouchZoneThicknessDp(
                        o.optInt("collapseTouchZoneThicknessDp", stripThickness),
                        stripThickness,
                    ),
                    collapseStripLengthPercentCollapsed = normalizePanelCollapseStripLengthPercent(
                        o.optInt(
                            "collapseStripLengthPercentCollapsed",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseStripLengthPercentExpanded = normalizePanelCollapseStripLengthPercent(
                        o.optInt(
                            "collapseStripLengthPercentExpanded",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseStripPositionPercentCollapsed = normalizePanelCollapseStripPositionPercent(
                        o.optInt(
                            "collapseStripPositionPercentCollapsed",
                            DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
                        ),
                        o.optInt(
                            "collapseStripLengthPercentCollapsed",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseStripPositionPercentExpanded = normalizePanelCollapseStripPositionPercent(
                        o.optInt(
                            "collapseStripPositionPercentExpanded",
                            DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT,
                        ),
                        o.optInt(
                            "collapseStripLengthPercentExpanded",
                            DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT,
                        ),
                    ),
                    collapseTouchZoneMatchStrip = o.optBoolean(
                        "collapseTouchZoneMatchStrip",
                        DEFAULT_PANEL_COLLAPSE_TOUCH_ZONE_MATCH_STRIP,
                    ),
                    collapseStripColorLight = colorHexToIntOrNull(
                        o.optString("collapseStripColorLight"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_COLOR_LIGHT,
                    collapseStripColorDark = colorHexToIntOrNull(
                        o.optString("collapseStripColorDark"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_COLOR_DARK,
                    collapseStripExpandedColorLight = colorHexToIntOrNull(
                        o.optString("collapseStripExpandedColorLight"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_EXPANDED_COLOR_LIGHT,
                    collapseStripExpandedColorDark = colorHexToIntOrNull(
                        o.optString("collapseStripExpandedColorDark"),
                    ) ?: DEFAULT_PANEL_COLLAPSE_STRIP_EXPANDED_COLOR_DARK,
                    collapseOnStripTap = o.optBoolean(
                        "collapseOnStripTap",
                        DEFAULT_PANEL_COLLAPSE_ON_STRIP_TAP,
                    ),
                    collapseOnStripDoubleTap = o.optBoolean(
                        "collapseOnStripDoubleTap",
                        DEFAULT_PANEL_COLLAPSE_ON_STRIP_DOUBLE_TAP,
                    ),
                    collapseOnTileTap = o.optBoolean(
                        "collapseOnTileTap",
                        DEFAULT_PANEL_COLLAPSE_ON_TILE_TAP,
                    ),
                    collapseOnTileTapDelaySec = normalizePanelCollapseOnTileTapDelaySec(
                        o.optInt(
                            "collapseOnTileTapDelaySec",
                            DEFAULT_PANEL_COLLAPSE_ON_TILE_TAP_DELAY_SEC,
                        ),
                    ),
                    panelBackgroundColorLight = style.backgroundColorLight,
                    panelBackgroundColorDark = style.backgroundColorDark,
                    panelBackgroundImageRelPathLight = style.backgroundImageRelPathLight,
                    panelBackgroundImageRelPathDark = style.backgroundImageRelPathDark,
                    panelShape = style.panelShape,
                ),
            )
        }
        if (configs.isNotEmpty()) {
            sm.saveFloatingDashboards(configs)
        }
    }

    private fun putPanelCollapseFields(o: JSONObject, panel: MainScreenPanelConfig) {
        putPanelCollapseFields(
            o = o,
            collapseEdge = panel.collapseEdge,
            collapseStripThicknessDp = panel.collapseStripThicknessDp,
            collapseTouchZoneThicknessDp = panel.collapseTouchZoneThicknessDp,
            collapseStripLengthPercentCollapsed = panel.collapseStripLengthPercentCollapsed,
            collapseStripLengthPercentExpanded = panel.collapseStripLengthPercentExpanded,
            collapseStripPositionPercentCollapsed = panel.collapseStripPositionPercentCollapsed,
            collapseStripPositionPercentExpanded = panel.collapseStripPositionPercentExpanded,
            collapseTouchZoneMatchStrip = panel.collapseTouchZoneMatchStrip,
            collapseStripColorLight = panel.collapseStripColorLight,
            collapseStripColorDark = panel.collapseStripColorDark,
            collapseStripExpandedColorLight = panel.collapseStripExpandedColorLight,
            collapseStripExpandedColorDark = panel.collapseStripExpandedColorDark,
            collapseOnStripTap = panel.collapseOnStripTap,
            collapseOnStripDoubleTap = panel.collapseOnStripDoubleTap,
            collapseOnTileTap = panel.collapseOnTileTap,
            collapseOnTileTapDelaySec = panel.collapseOnTileTapDelaySec,
        )
    }

    private fun putPanelCollapseFields(o: JSONObject, panel: FloatingDashboardConfig) {
        putPanelCollapseFields(
            o = o,
            collapseEdge = panel.collapseEdge,
            collapseStripThicknessDp = panel.collapseStripThicknessDp,
            collapseTouchZoneThicknessDp = panel.collapseTouchZoneThicknessDp,
            collapseStripLengthPercentCollapsed = panel.collapseStripLengthPercentCollapsed,
            collapseStripLengthPercentExpanded = panel.collapseStripLengthPercentExpanded,
            collapseStripPositionPercentCollapsed = panel.collapseStripPositionPercentCollapsed,
            collapseStripPositionPercentExpanded = panel.collapseStripPositionPercentExpanded,
            collapseTouchZoneMatchStrip = panel.collapseTouchZoneMatchStrip,
            collapseStripColorLight = panel.collapseStripColorLight,
            collapseStripColorDark = panel.collapseStripColorDark,
            collapseStripExpandedColorLight = panel.collapseStripExpandedColorLight,
            collapseStripExpandedColorDark = panel.collapseStripExpandedColorDark,
            collapseOnStripTap = panel.collapseOnStripTap,
            collapseOnStripDoubleTap = panel.collapseOnStripDoubleTap,
            collapseOnTileTap = panel.collapseOnTileTap,
            collapseOnTileTapDelaySec = panel.collapseOnTileTapDelaySec,
        )
    }

    private fun putPanelCollapseFields(
        o: JSONObject,
        collapseEdge: String,
        collapseStripThicknessDp: Int,
        collapseTouchZoneThicknessDp: Int,
        collapseStripLengthPercentCollapsed: Int,
        collapseStripLengthPercentExpanded: Int,
        collapseStripPositionPercentCollapsed: Int,
        collapseStripPositionPercentExpanded: Int,
        collapseTouchZoneMatchStrip: Boolean,
        collapseStripColorLight: Int,
        collapseStripColorDark: Int,
        collapseStripExpandedColorLight: Int,
        collapseStripExpandedColorDark: Int,
        collapseOnStripTap: Boolean,
        collapseOnStripDoubleTap: Boolean,
        collapseOnTileTap: Boolean,
        collapseOnTileTapDelaySec: Int,
    ) {
        val edge = PanelCollapseEdge.fromStorage(collapseEdge)
        if (edge != PanelCollapseEdge.NONE) {
            o.put("collapseEdge", edge.storageValue)
        }
        if (collapseStripThicknessDp != DEFAULT_PANEL_COLLAPSE_STRIP_THICKNESS_DP) {
            o.put("collapseStripThicknessDp", collapseStripThicknessDp)
        }
        if (collapseTouchZoneThicknessDp != collapseStripThicknessDp) {
            o.put("collapseTouchZoneThicknessDp", collapseTouchZoneThicknessDp)
        }
        val lengthCollapsed = normalizePanelCollapseStripLengthPercent(
            collapseStripLengthPercentCollapsed,
        )
        val lengthExpanded = normalizePanelCollapseStripLengthPercent(
            collapseStripLengthPercentExpanded,
        )
        val positionCollapsed = normalizePanelCollapseStripPositionPercent(
            collapseStripPositionPercentCollapsed,
            lengthCollapsed,
        )
        val positionExpanded = normalizePanelCollapseStripPositionPercent(
            collapseStripPositionPercentExpanded,
            lengthExpanded,
        )
        if (lengthCollapsed != DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT) {
            o.put("collapseStripLengthPercentCollapsed", lengthCollapsed)
        }
        if (lengthExpanded != DEFAULT_PANEL_COLLAPSE_STRIP_LENGTH_PERCENT) {
            o.put("collapseStripLengthPercentExpanded", lengthExpanded)
        }
        if (positionCollapsed != DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT) {
            o.put("collapseStripPositionPercentCollapsed", positionCollapsed)
        }
        if (positionExpanded != DEFAULT_PANEL_COLLAPSE_STRIP_POSITION_PERCENT) {
            o.put("collapseStripPositionPercentExpanded", positionExpanded)
        }
        if (collapseTouchZoneMatchStrip != DEFAULT_PANEL_COLLAPSE_TOUCH_ZONE_MATCH_STRIP) {
            o.put("collapseTouchZoneMatchStrip", collapseTouchZoneMatchStrip)
        }
        if (collapseStripColorLight != DEFAULT_PANEL_COLLAPSE_STRIP_COLOR_LIGHT) {
            o.put("collapseStripColorLight", colorIntToHex(collapseStripColorLight))
        }
        if (collapseStripColorDark != DEFAULT_PANEL_COLLAPSE_STRIP_COLOR_DARK) {
            o.put("collapseStripColorDark", colorIntToHex(collapseStripColorDark))
        }
        if (collapseStripExpandedColorLight != DEFAULT_PANEL_COLLAPSE_STRIP_EXPANDED_COLOR_LIGHT) {
            o.put("collapseStripExpandedColorLight", colorIntToHex(collapseStripExpandedColorLight))
        }
        if (collapseStripExpandedColorDark != DEFAULT_PANEL_COLLAPSE_STRIP_EXPANDED_COLOR_DARK) {
            o.put("collapseStripExpandedColorDark", colorIntToHex(collapseStripExpandedColorDark))
        }
        if (collapseOnStripTap) {
            o.put("collapseOnStripTap", true)
        }
        if (collapseOnStripDoubleTap) {
            o.put("collapseOnStripDoubleTap", true)
        }
        if (collapseOnTileTap) {
            o.put("collapseOnTileTap", true)
        }
        if (collapseOnTileTapDelaySec != DEFAULT_PANEL_COLLAPSE_ON_TILE_TAP_DELAY_SEC) {
            o.put(
                "collapseOnTileTapDelaySec",
                normalizePanelCollapseOnTileTapDelaySec(collapseOnTileTapDelaySec),
            )
        }
    }
}
