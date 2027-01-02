package vad.dashing.tbox

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** What is drawn behind the panels of a screen. */
enum class ScreenBackgroundMode(val storageKey: String) {
    WALLPAPER("wallpaper"),
    COLOR("color"),
    TRANSPARENT("transparent");

    companion object {
        fun fromStorageKey(raw: String?): ScreenBackgroundMode =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() } ?: WALLPAPER
    }
}

/**
 * Per-screen copy of the main-screen settings. Missing values fall back to the defaults here
 * and are never read from the `main_screen_*` keys.
 */
data class ScreenSettings(
    val liveEditEnabled: Boolean = true,
    /** Hold on an empty spot starts editing the screen frame. */
    val frameEditEnabled: Boolean = true,
    val openOnStart: Boolean = true,
    val openOnStartDelaySeconds: Int = SettingsManager.DEFAULT_MAIN_SCREEN_OPEN_ON_BOOT_DELAY_SECONDS,
    val pageCount: Int = SettingsManager.DEFAULT_MAIN_SCREEN_PAGE_COUNT,
    val wallpaperLightFolderUri: String = "",
    val wallpaperDarkFolderUri: String = "",
    val wallpaperCrop: Boolean = false,
    val canvasBackgroundLight: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CANVAS_BG_LIGHT,
    val canvasBackgroundDark: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CANVAS_BG_DARK,
    val layoutSnapDp: Int = DEFAULT_PANEL_LAYOUT_SNAP_DP,
    val layoutSnapEnabled: Boolean = false,
    val showLayoutGrid: Boolean = false,
    val cornerButtonSizeDp: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CORNER_BUTTON_SIZE_DP,
    val cornerButtonBackgroundLight: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CORNER_BTN_BG_LIGHT,
    val cornerButtonBackgroundDark: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CORNER_BTN_BG_DARK,
    val cornerButtonIconLight: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CORNER_BTN_ICON_LIGHT,
    val cornerButtonIconDark: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CORNER_BTN_ICON_DARK,
    val addButton: MainScreenAddButtonPosition = MainScreenAddButtonPosition.Default,
    val prevButton: MainScreenPagePrevButtonPosition = MainScreenPagePrevButtonPosition.Default,
    val nextButton: MainScreenPageNextButtonPosition = MainScreenPageNextButtonPosition.Default,
    val closeButton: MainScreenWindowModeExitButtonPosition = MainScreenWindowModeExitButtonPosition.Default,
) {
    fun wallpaperFolderUri(forLightTheme: Boolean): String =
        if (forLightTheme) wallpaperLightFolderUri else wallpaperDarkFolderUri

    fun withWallpaperFolderUri(forLightTheme: Boolean, uri: String?): ScreenSettings =
        if (forLightTheme) {
            copy(wallpaperLightFolderUri = uri.orEmpty())
        } else {
            copy(wallpaperDarkFolderUri = uri.orEmpty())
        }

    /** Takes over the values a theme never carries. */
    fun withThemeIndependentFrom(other: ScreenSettings): ScreenSettings = copy(
        liveEditEnabled = other.liveEditEnabled,
        frameEditEnabled = other.frameEditEnabled,
        openOnStart = other.openOnStart,
        openOnStartDelaySeconds = other.openOnStartDelaySeconds,
        layoutSnapDp = other.layoutSnapDp,
        layoutSnapEnabled = other.layoutSnapEnabled,
        showLayoutGrid = other.showLayoutGrid,
    )

    fun normalized(): ScreenSettings = copy(
        openOnStartDelaySeconds = openOnStartDelaySeconds.coerceIn(
            SettingsManager.MIN_MAIN_SCREEN_OPEN_ON_BOOT_DELAY_SECONDS,
            SettingsManager.MAX_MAIN_SCREEN_OPEN_ON_BOOT_DELAY_SECONDS,
        ),
        pageCount = PagingStateNormalizer.normalizePageCount(pageCount),
        layoutSnapDp = normalizePanelLayoutSnapDp(layoutSnapDp),
        cornerButtonSizeDp = cornerButtonSizeDp.coerceIn(
            SettingsManager.MIN_MAIN_SCREEN_CORNER_BUTTON_SIZE_DP,
            100,
        ),
        addButton = MainScreenAddButtonPosition(unit(addButton.x), unit(addButton.y)),
        prevButton = MainScreenPagePrevButtonPosition(unit(prevButton.x), unit(prevButton.y)),
        nextButton = MainScreenPageNextButtonPosition(unit(nextButton.x), unit(nextButton.y)),
        closeButton = MainScreenWindowModeExitButtonPosition(unit(closeButton.x), unit(closeButton.y)),
    )

    private fun unit(value: Float): Float = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
}

/** One of the five fixed floating screens. [width] / [height] of 0 mean "not chosen yet". */
data class FloatingScreenConfig(
    val id: String,
    val name: String = "",
    val enabled: Boolean = false,
    val fullscreen: Boolean = true,
    val x: Int = 0,
    val y: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val backgroundMode: ScreenBackgroundMode = ScreenBackgroundMode.WALLPAPER,
    val showClose: Boolean = true,
    val settings: ScreenSettings = ScreenSettings(),
    val panels: List<MainScreenPanelConfig> = emptyList(),
) {
    val number: Int get() = FloatingScreens.numberOf(id)

    val displayName: String get() = name.trim().ifEmpty { FloatingScreens.defaultName(number) }

    fun withPageCount(pageCount: Int): FloatingScreenConfig {
        val normalized = PagingStateNormalizer.normalizePageCount(pageCount)
        return copy(
            settings = settings.copy(pageCount = normalized),
            panels = PagingStateNormalizer.adjustPanelsForPageCountChange(
                panels = panels,
                oldPageCount = settings.pageCount,
                newPageCount = normalized,
            ),
        )
    }

    fun withBounds(bounds: PanelPxBounds): FloatingScreenConfig =
        copy(x = bounds.x, y = bounds.y, width = bounds.width, height = bounds.height)

    fun normalized(): FloatingScreenConfig {
        val normalizedSettings = settings.normalized()
        val hasSize = width > 0 && height > 0
        return copy(
            name = name.take(FloatingScreens.MAX_NAME_LENGTH),
            x = x.coerceIn(0, FloatingScreenGeometry.MAX_PX),
            y = y.coerceIn(0, FloatingScreenGeometry.MAX_PX),
            width = if (hasSize) {
                width.coerceIn(FloatingScreenGeometry.MIN_WIDTH, FloatingScreenGeometry.MAX_PX)
            } else {
                0
            },
            height = if (hasSize) {
                height.coerceIn(FloatingScreenGeometry.MIN_HEIGHT, FloatingScreenGeometry.MAX_PX)
            } else {
                0
            },
            settings = normalizedSettings,
            panels = PagingStateNormalizer.clampPanelsToPageCount(panels, normalizedSettings.pageCount),
        )
    }
}

/** Page and wallpaper choices of one screen; stored apart from [FloatingScreenConfig]. */
data class FloatingScreenRuntime(
    val currentPage: Int = SettingsManager.DEFAULT_MAIN_SCREEN_CURRENT_PAGE,
    val wallpaperSelections: MainScreenWallpaperSelectionsByPage = MainScreenWallpaperSelectionsByPage.empty(),
)

object FloatingScreens {
    const val COUNT = 5
    const val MAX_NAME_LENGTH = 40
    private const val ID_PREFIX = "floating-screen-"

    val IDS: List<String> = (1..COUNT).map { "$ID_PREFIX$it" }

    fun idOf(number: Int): String = "$ID_PREFIX$number"

    fun isKnownId(id: String?): Boolean = id in IDS

    /** 1-based number, or 0 for an unknown id. */
    fun numberOf(id: String): Int = IDS.indexOf(id) + 1

    fun defaultName(number: Int): String = ruEn("Экран $number", "Screen $number")

    fun defaults(): List<FloatingScreenConfig> = IDS.map { FloatingScreenConfig(id = it) }

    fun newPanelId(screenId: String): String =
        "$screenId-panel-${UUID.randomUUID().toString().take(8)}"

    fun newPanel(id: String, name: String, pageNumber: Int): MainScreenPanelConfig =
        MainScreenPanelConfig(
            id = id,
            name = name,
            enabled = true,
            widgetsConfig = emptyList(),
            rows = 1,
            cols = 1,
            relX = 0.05f,
            relY = 0.1f,
            relWidth = 0.4f,
            relHeight = 0.3f,
            background = false,
            clickAction = false,
            showTboxDisconnectIndicator = false,
            pageNumber = pageNumber.coerceAtLeast(1),
        )

    /** Panels of every screen, hidden screens included. */
    fun allPanels(screens: List<FloatingScreenConfig>): List<MainScreenPanelConfig> =
        screens.flatMap { it.panels }

    fun mapPanels(
        screens: List<FloatingScreenConfig>,
        transform: (List<MainScreenPanelConfig>) -> List<MainScreenPanelConfig>,
    ): List<FloatingScreenConfig> = screens.map { it.copy(panels = transform(it.panels)) }

    fun ownerOfPanel(screens: List<FloatingScreenConfig>, panelId: String): FloatingScreenConfig? =
        screens.firstOrNull { screen -> screen.panels.any { it.id == panelId } }

    /**
     * Exactly five screens in id order. A panel id already used by [reservedPanelIds] or by an
     * earlier screen is replaced, because tiles and their files are looked up by panel id.
     */
    fun normalize(
        screens: List<FloatingScreenConfig>,
        reservedPanelIds: Set<String> = emptySet(),
        onPanelRenamed: (oldId: String, panel: MainScreenPanelConfig) -> MainScreenPanelConfig =
            { _, panel -> panel },
    ): List<FloatingScreenConfig> {
        val byId = screens.associateBy { it.id }
        val used = reservedPanelIds.toMutableSet()
        return IDS.map { id ->
            val screen = (byId[id] ?: FloatingScreenConfig(id = id)).normalized()
            screen.copy(
                panels = screen.panels.filter { it.id.isNotBlank() }.map { panel ->
                    if (used.add(panel.id)) {
                        panel
                    } else {
                        // Stable, so reactivating the same theme reuses the same files.
                        var attempt = 0
                        var newId: String
                        do {
                            newId = "$id-panel-" + Integer.toHexString("${panel.id}#${attempt++}".hashCode())
                        } while (newId in used)
                        val renamed = panel.copy(id = newId)
                        used.add(renamed.id)
                        onPanelRenamed(panel.id, renamed)
                    }
                },
            )
        }
    }
}

object FloatingScreenGeometry {
    const val MIN_WIDTH = 320
    const val MIN_HEIGHT = 240
    const val MAX_PX = 10_000

    /** Window bounds on a display of the given size; stored values stay untouched. */
    fun resolve(config: FloatingScreenConfig, displayWidth: Int, displayHeight: Int): PanelPxBounds {
        if (config.fullscreen) {
            return PanelPxBounds(0, 0, displayWidth.coerceAtLeast(1), displayHeight.coerceAtLeast(1))
        }
        return resolveWindow(config, displayWidth, displayHeight)
    }

    /** Bounds used once fullscreen is off; half the display when no size was chosen. */
    fun resolveWindow(config: FloatingScreenConfig, displayWidth: Int, displayHeight: Int): PanelPxBounds {
        val hasSize = config.width > 0 && config.height > 0
        val raw = if (hasSize) {
            PanelPxBounds(config.x, config.y, config.width, config.height)
        } else {
            PanelPxBounds(config.x, config.y, displayWidth / 2, displayHeight / 2)
        }
        return clamp(raw, displayWidth, displayHeight)
    }

    fun clamp(bounds: PanelPxBounds, displayWidth: Int, displayHeight: Int): PanelPxBounds {
        val maxW = displayWidth.coerceAtLeast(1)
        val maxH = displayHeight.coerceAtLeast(1)
        val w = bounds.width.coerceIn(minOf(MIN_WIDTH, maxW), maxW)
        val h = bounds.height.coerceIn(minOf(MIN_HEIGHT, maxH), maxH)
        return PanelPxBounds(
            x = bounds.x.coerceIn(0, maxW - w),
            y = bounds.y.coerceIn(0, maxH - h),
            width = w,
            height = h,
        )
    }
}

/** Panel JSON differs between DataStore and theme bundles. */
interface FloatingScreenPanelCodec {
    fun encode(panels: List<MainScreenPanelConfig>): JSONArray
    fun decode(array: JSONArray, pageCount: Int): List<MainScreenPanelConfig>
}

object FloatingScreenCodec {
    const val SCREENS_KEY = "screens"

    fun encode(screens: List<FloatingScreenConfig>, panelCodec: FloatingScreenPanelCodec): String =
        JSONObject().put(SCREENS_KEY, encodeArray(screens, panelCodec, forTheme = false)).toString()

    fun decode(raw: String?, panelCodec: FloatingScreenPanelCodec): List<FloatingScreenConfig> {
        if (raw.isNullOrBlank()) return FloatingScreens.defaults()
        val array = runCatching { JSONObject(raw).optJSONArray(SCREENS_KEY) }.getOrNull()
        return FloatingScreens.normalize(decodeArray(array, panelCodec, forTheme = false))
    }

    fun encodeArray(
        screens: List<FloatingScreenConfig>,
        panelCodec: FloatingScreenPanelCodec,
        forTheme: Boolean,
    ): JSONArray {
        val array = JSONArray()
        screens.forEach { array.put(encodeScreen(it.normalized(), panelCodec, forTheme)) }
        return array
    }

    /** Known, readable screens only; the first entry of a repeated id wins. */
    fun decodeArray(
        array: JSONArray?,
        panelCodec: FloatingScreenPanelCodec,
        forTheme: Boolean,
        onUnknownId: (String) -> Unit = {},
    ): List<FloatingScreenConfig> {
        if (array == null) return emptyList()
        val out = linkedMapOf<String, FloatingScreenConfig>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            if (!FloatingScreens.isKnownId(id)) {
                onUnknownId(id)
                continue
            }
            if (id in out) continue
            runCatching { decodeScreen(id, obj, panelCodec, forTheme) }.getOrNull()?.let { out[id] = it }
        }
        return out.values.toList()
    }

    private fun encodeScreen(
        screen: FloatingScreenConfig,
        panelCodec: FloatingScreenPanelCodec,
        forTheme: Boolean,
    ): JSONObject = JSONObject()
        .put("id", screen.id)
        .put("name", screen.name)
        .put("enabled", screen.enabled)
        .put("fullscreen", screen.fullscreen)
        .put("x", screen.x)
        .put("y", screen.y)
        .put("width", screen.width)
        .put("height", screen.height)
        .put("backgroundMode", screen.backgroundMode.storageKey)
        .put("showClose", screen.showClose)
        .put("settings", encodeSettings(screen.settings, forTheme))
        .put("panels", panelCodec.encode(screen.panels))

    private fun decodeScreen(
        id: String,
        obj: JSONObject,
        panelCodec: FloatingScreenPanelCodec,
        forTheme: Boolean,
    ): FloatingScreenConfig {
        val defaults = FloatingScreenConfig(id = id)
        val settings = decodeSettings(obj.optJSONObject("settings") ?: JSONObject(), forTheme).normalized()
        return FloatingScreenConfig(
            id = id,
            name = obj.optString("name", defaults.name),
            enabled = obj.optBoolean("enabled", defaults.enabled),
            fullscreen = obj.optBoolean("fullscreen", defaults.fullscreen),
            x = obj.optInt("x", 0),
            y = obj.optInt("y", 0),
            width = obj.optInt("width", 0),
            height = obj.optInt("height", 0),
            backgroundMode = ScreenBackgroundMode.fromStorageKey(obj.optString("backgroundMode", "")),
            showClose = obj.optBoolean("showClose", defaults.showClose),
            settings = settings,
            panels = obj.optJSONArray("panels")?.let { panelCodec.decode(it, settings.pageCount) }.orEmpty(),
        ).normalized()
    }

    private fun encodeSettings(s: ScreenSettings, forTheme: Boolean): JSONObject {
        val o = JSONObject()
        if (!forTheme) {
            o.put("liveEditEnabled", s.liveEditEnabled)
            o.put("frameEditEnabled", s.frameEditEnabled)
            o.put("openOnStart", s.openOnStart)
            o.put("openOnStartDelaySeconds", s.openOnStartDelaySeconds)
            o.put("layoutSnapDp", s.layoutSnapDp)
            o.put("layoutSnapEnabled", s.layoutSnapEnabled)
            o.put("showLayoutGrid", s.showLayoutGrid)
            // Theme bundles carry the images themselves.
            o.put("wallpaperLightFolderUri", s.wallpaperLightFolderUri)
            o.put("wallpaperDarkFolderUri", s.wallpaperDarkFolderUri)
        }
        return o
            .put("pageCount", s.pageCount)
            .put("wallpaperCrop", s.wallpaperCrop)
            .put("canvasBackgroundLight", s.canvasBackgroundLight)
            .put("canvasBackgroundDark", s.canvasBackgroundDark)
            .put("cornerButtonSizeDp", s.cornerButtonSizeDp)
            .put("cornerButtonBackgroundLight", s.cornerButtonBackgroundLight)
            .put("cornerButtonBackgroundDark", s.cornerButtonBackgroundDark)
            .put("cornerButtonIconLight", s.cornerButtonIconLight)
            .put("cornerButtonIconDark", s.cornerButtonIconDark)
            .put("addButton", point(s.addButton.x, s.addButton.y))
            .put("prevButton", point(s.prevButton.x, s.prevButton.y))
            .put("nextButton", point(s.nextButton.x, s.nextButton.y))
            .put("closeButton", point(s.closeButton.x, s.closeButton.y))
    }

    private fun decodeSettings(o: JSONObject, forTheme: Boolean): ScreenSettings {
        val d = ScreenSettings()
        val local = if (forTheme) {
            d
        } else {
            d.copy(
                liveEditEnabled = o.optBoolean("liveEditEnabled", d.liveEditEnabled),
                frameEditEnabled = o.optBoolean("frameEditEnabled", d.frameEditEnabled),
                openOnStart = o.optBoolean("openOnStart", d.openOnStart),
                openOnStartDelaySeconds = o.optInt("openOnStartDelaySeconds", d.openOnStartDelaySeconds),
                layoutSnapDp = o.optInt("layoutSnapDp", d.layoutSnapDp),
                layoutSnapEnabled = o.optBoolean("layoutSnapEnabled", d.layoutSnapEnabled),
                showLayoutGrid = o.optBoolean("showLayoutGrid", d.showLayoutGrid),
                wallpaperLightFolderUri = o.optString("wallpaperLightFolderUri", ""),
                wallpaperDarkFolderUri = o.optString("wallpaperDarkFolderUri", ""),
            )
        }
        return local.copy(
            pageCount = o.optInt("pageCount", d.pageCount),
            wallpaperCrop = o.optBoolean("wallpaperCrop", d.wallpaperCrop),
            canvasBackgroundLight = o.optInt("canvasBackgroundLight", d.canvasBackgroundLight),
            canvasBackgroundDark = o.optInt("canvasBackgroundDark", d.canvasBackgroundDark),
            cornerButtonSizeDp = o.optInt("cornerButtonSizeDp", d.cornerButtonSizeDp),
            cornerButtonBackgroundLight = o.optInt("cornerButtonBackgroundLight", d.cornerButtonBackgroundLight),
            cornerButtonBackgroundDark = o.optInt("cornerButtonBackgroundDark", d.cornerButtonBackgroundDark),
            cornerButtonIconLight = o.optInt("cornerButtonIconLight", d.cornerButtonIconLight),
            cornerButtonIconDark = o.optInt("cornerButtonIconDark", d.cornerButtonIconDark),
            addButton = readPoint(o, "addButton", d.addButton.x, d.addButton.y, ::MainScreenAddButtonPosition),
            prevButton = readPoint(o, "prevButton", d.prevButton.x, d.prevButton.y, ::MainScreenPagePrevButtonPosition),
            nextButton = readPoint(o, "nextButton", d.nextButton.x, d.nextButton.y, ::MainScreenPageNextButtonPosition),
            closeButton = readPoint(
                o, "closeButton", d.closeButton.x, d.closeButton.y, ::MainScreenWindowModeExitButtonPosition,
            ),
        )
    }

    private fun point(x: Float, y: Float): JSONObject =
        JSONObject().put("x", x.toDouble()).put("y", y.toDouble())

    private fun <T> readPoint(o: JSONObject, key: String, x: Float, y: Float, make: (Float, Float) -> T): T {
        val p = o.optJSONObject(key) ?: return make(x, y)
        return make(
            p.optDouble("x", x.toDouble()).toFloat(),
            p.optDouble("y", y.toDouble()).toFloat(),
        )
    }

    fun encodeRuntime(runtime: Map<String, FloatingScreenRuntime>): JSONObject {
        val root = JSONObject()
        FloatingScreens.IDS.forEach { id ->
            val state = runtime[id] ?: return@forEach
            if (state == FloatingScreenRuntime()) return@forEach
            val o = JSONObject().put("currentPage", state.currentPage)
            if (!state.wallpaperSelections.isEmpty()) {
                o.put(MainScreenWallpaperSelectionsByPage.JSON_KEY, state.wallpaperSelections.toJson())
            }
            root.put(id, o)
        }
        return root
    }

    fun decodeRuntime(root: JSONObject?): Map<String, FloatingScreenRuntime> {
        if (root == null) return emptyMap()
        val out = linkedMapOf<String, FloatingScreenRuntime>()
        FloatingScreens.IDS.forEach { id ->
            val o = root.optJSONObject(id) ?: return@forEach
            out[id] = FloatingScreenRuntime(
                currentPage = PagingStateNormalizer.normalizeCurrentPage(
                    o.optInt("currentPage", SettingsManager.DEFAULT_MAIN_SCREEN_CURRENT_PAGE),
                    SettingsManager.MAX_MAIN_SCREEN_PAGE_COUNT,
                ),
                wallpaperSelections = MainScreenWallpaperSelectionsByPage.fromJson(
                    o.optJSONObject(MainScreenWallpaperSelectionsByPage.JSON_KEY),
                ),
            )
        }
        return out
    }

    fun decodeRuntime(raw: String?): Map<String, FloatingScreenRuntime> =
        if (raw.isNullOrBlank()) emptyMap() else decodeRuntime(runCatching { JSONObject(raw) }.getOrNull())
}
