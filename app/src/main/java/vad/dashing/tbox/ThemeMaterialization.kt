package vad.dashing.tbox

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Per-theme materialized cache under [filesDir]/[THEMES_ROOT_DIR]/{cacheKey}/.
 * Materialization unpacks zip assets once; activation loads JSON and applies asset paths from cache.
 */
object ThemeMaterialization {

    private val themeDiskMutex = Mutex()

    const val THEMES_ROOT_DIR = "themes"
    const val MANIFEST_FILE = "manifest.json"
    const val THEME_JSON_FILE = "theme.json"
    const val WALLPAPER_LIGHT_DIR = "wallpaper/light"
    const val WALLPAPER_DARK_DIR = "wallpaper/dark"
    const val ICONS_DIR = "icons"
    const val HTTP_REQUEST_ICONS_DIR = "http_request_icons"
    const val UI_ICONS_DIR = "ui_icons"
    const val TILE_BACKGROUNDS_DIR = "tile_backgrounds"
    const val PANEL_BACKGROUNDS_DIR = "panel_backgrounds"
    const val SCREENSAVER_BACKGROUNDS_DIR = "screensaver_backgrounds"

    data class ThemeManifest(
        val cacheKey: String,
        val sourceUri: String,
        val sourceDisplayName: String,
        val materializedAtMillis: Long,
        val fingerprint: String,
        val sections: Set<ThemeSection>,
        val applyTargets: Set<ThemeApplyTarget> = emptySet(),
    )

    data class MaterializeResult(
        val manifest: ThemeManifest,
        val iconsWritten: Int,
        val httpRequestIconsWritten: Int,
        val tileBackgroundsWritten: Int,
        val panelBackgroundsWritten: Int = 0,
        val screensaverBackgroundsWritten: Int = 0,
        val uiIconsWritten: Int = 0,
        val lightWallpaperCount: Int,
        val darkWallpaperCount: Int,
    )

    fun themesRootDir(context: Context): File = File(context.filesDir, THEMES_ROOT_DIR)

    fun cacheDir(context: Context, cacheKey: String): File =
        File(themesRootDir(context), ThemeCacheKeys.sanitizeCacheKey(cacheKey))

    fun isMaterialized(context: Context, cacheKey: String): Boolean {
        val dir = cacheDir(context, cacheKey)
        return File(dir, MANIFEST_FILE).isFile && File(dir, THEME_JSON_FILE).isFile
    }

    /**
     * Downscales oversized tile/panel background images already on disk (theme caches + shared dirs).
     * Safe to call on every cold start; no-op when files are already within [UI_IMAGE_DECODE_MAX_EDGE_PX].
     */
    fun shrinkOversizedUiImagesInCaches(context: Context) {
        val roots = buildList {
            add(themesRootDir(context))
            add(File(context.filesDir, TileBackgroundImageStorage.DIR_NAME))
            add(File(context.filesDir, PanelBackgroundImageStorage.DIR_NAME))
            add(File(context.filesDir, ScreensaverBackgroundImageStorage.DIR_NAME))
        }
        roots.forEach { root ->
            if (!root.isDirectory) return@forEach
            if (root.name == THEMES_ROOT_DIR) {
                root.listFiles()?.forEach { cache ->
                    if (!cache.isDirectory) return@forEach
                    shrinkImagesUnder(File(cache, TILE_BACKGROUNDS_DIR))
                    shrinkImagesUnder(File(cache, PANEL_BACKGROUNDS_DIR))
                    shrinkImagesUnder(File(cache, SCREENSAVER_BACKGROUNDS_DIR))
                }
            } else {
                shrinkImagesUnder(root)
            }
        }
    }

    private fun shrinkImagesUnder(dir: File) {
        if (!dir.isDirectory) return
        dir.walkTopDown().filter { it.isFile }.forEach { file ->
            runCatching { shrinkImageFileIfOversized(file) }
        }
    }

    fun readManifest(context: Context, cacheKey: String): ThemeManifest? {
        val file = File(cacheDir(context, cacheKey), MANIFEST_FILE)
        if (!file.isFile) return null
        return runCatching { parseManifest(JSONObject(file.readText())) }.getOrNull()
    }

    fun displayNameForCacheKey(cacheKey: String): String = cacheKey.trim()

    suspend fun materializeFromBytes(
        context: Context,
        bytes: ByteArray,
        cacheKey: String,
        sourceUri: String,
        syncExisting: Boolean,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): Result<MaterializeResult> = withContext(Dispatchers.IO) {
        themeDiskMutex.withLock {
            runCatching {
                materializeFromBytesLocked(
                    context = context,
                    bytes = bytes,
                    cacheKey = cacheKey,
                    sourceUri = sourceUri,
                    syncExisting = syncExisting,
                    applyTargets = applyTargets,
                )
            }
        }
    }

    suspend fun materializeAndActivateFromCache(
        context: Context,
        settingsManager: SettingsManager,
        settingsViewModel: SettingsViewModel?,
        bytes: ByteArray,
        cacheKey: String,
        sourceUri: String,
        syncExisting: Boolean,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): Result<ThemeApply.ApplyResult> = settingsManager.runWithThemeActivation {
        withContext(Dispatchers.IO) {
            themeDiskMutex.withLock {
                runCatching {
                    materializeFromBytesLocked(
                        context = context,
                        bytes = bytes,
                        cacheKey = cacheKey,
                        sourceUri = sourceUri,
                        syncExisting = syncExisting,
                        applyTargets = applyTargets,
                    )
                    activateFromCacheLocked(
                        context = context,
                        settingsManager = settingsManager,
                        settingsViewModel = settingsViewModel,
                        cacheKey = cacheKey,
                        applyTargets = applyTargets,
                    ).getOrThrow()
                }
            }
        }
    }

    suspend fun materializeAndActivateDriveModeFromCache(
        context: Context,
        settingsManager: SettingsManager,
        cacheKey: String,
        sourceUri: String,
    ): Result<ThemeApply.ApplyResult> {
        if (!isMaterialized(context, cacheKey)) {
            return Result.failure(IllegalArgumentException("theme_cache_missing"))
        }
        return activateFromCache(
            context = context,
            settingsManager = settingsManager,
            settingsViewModel = null,
            cacheKey = cacheKey,
        )
    }

    private fun materializeFromBytesLocked(
        context: Context,
        bytes: ByteArray,
        cacheKey: String,
        sourceUri: String,
        syncExisting: Boolean,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): MaterializeResult {
        val dir = cacheDir(context, cacheKey)
        dir.mkdirs()
        val parsed = ThemeBundleExport.parseBundleBytes(bytes).getOrThrow()
        File(dir, THEME_JSON_FILE).writeText(parsed.themeJson)

        val iconsWritten = syncAssetDirectory(
            targetDir = File(dir, ICONS_DIR),
            archiveFiles = parsed.icons,
            syncExisting = syncExisting,
            rasterizeXmlIcons = true,
            xmlMaxEdgePx = 512,
        )
        val tileBackgroundsWritten = syncAssetDirectory(
            targetDir = File(dir, TILE_BACKGROUNDS_DIR),
            archiveFiles = parsed.tileBackgrounds,
            syncExisting = syncExisting,
            shrinkOversizedImages = true,
        )
        val panelBackgroundsWritten = syncAssetDirectory(
            targetDir = File(dir, PANEL_BACKGROUNDS_DIR),
            archiveFiles = parsed.panelBackgrounds,
            syncExisting = syncExisting,
            shrinkOversizedImages = true,
        )
        val screensaverBackgroundsWritten = syncAssetDirectory(
            targetDir = File(dir, SCREENSAVER_BACKGROUNDS_DIR),
            archiveFiles = parsed.screensaverBackgrounds,
            syncExisting = syncExisting,
            shrinkOversizedImages = true,
        )
        val httpRequestIconsWritten = syncAssetDirectory(
            targetDir = File(dir, HTTP_REQUEST_ICONS_DIR),
            archiveFiles = parsed.httpRequestIcons,
            syncExisting = syncExisting,
            rasterizeXmlIcons = true,
            xmlMaxEdgePx = 512,
        )
        val uiIconsWritten = syncAssetDirectory(
            targetDir = File(dir, UI_ICONS_DIR),
            archiveFiles = parsed.uiIcons,
            syncExisting = syncExisting,
            shrinkOversizedImages = true,
            shrinkMaxEdgePx = UiIconPaths.MAX_EDGE_PX,
            rasterizeXmlIcons = true,
            xmlMaxEdgePx = UiIconPaths.MAX_EDGE_PX,
        )
        val lightWallpaperCount = syncAssetDirectory(
            targetDir = File(dir, WALLPAPER_LIGHT_DIR),
            archiveFiles = parsed.lightWallpapers,
            syncExisting = syncExisting,
        )
        val darkWallpaperCount = syncAssetDirectory(
            targetDir = File(dir, WALLPAPER_DARK_DIR),
            archiveFiles = parsed.darkWallpapers,
            syncExisting = syncExisting,
        )
        FloatingScreens.IDS.forEach { id ->
            listOf(true, false).forEach { light ->
                val files = FloatingScreenTheme.wallpaperFiles(parsed.floatingScreenWallpapers, id, light)
                val target = File(dir, FloatingScreenTheme.wallpaperSubDir(id, light))
                if (files.isNotEmpty() || target.isDirectory) {
                    syncAssetDirectory(targetDir = target, archiveFiles = files, syncExisting = syncExisting)
                }
            }
        }

        val sections = ThemeLayoutExport.parseSectionsFromThemeJson(parsed.themeJson)
        val fingerprint = ThemeFingerprint.sha256(parsed.themeJson)
        val resolvedApplyTargets = resolveApplyTargetsForMaterialize(
            parsed = parsed,
            themeSections = sections,
            requestedTargets = applyTargets,
            existingManifest = if (syncExisting) readManifest(context, cacheKey) else null,
        )
        val manifest = ThemeManifest(
            cacheKey = cacheKey,
            sourceUri = sourceUri.trim(),
            sourceDisplayName = ThemeFileResolver.displayName(sourceUri),
            materializedAtMillis = System.currentTimeMillis(),
            fingerprint = fingerprint,
            sections = sections,
            applyTargets = resolvedApplyTargets,
        )
        writeManifest(dir, manifest)
        ThemeRuntimeState.seedFromThemeJsonIfMissing(dir, parsed.themeJson)
        return MaterializeResult(
            manifest = manifest,
            iconsWritten = iconsWritten,
            httpRequestIconsWritten = httpRequestIconsWritten,
            tileBackgroundsWritten = tileBackgroundsWritten,
            panelBackgroundsWritten = panelBackgroundsWritten,
            screensaverBackgroundsWritten = screensaverBackgroundsWritten,
            uiIconsWritten = uiIconsWritten,
            lightWallpaperCount = lightWallpaperCount,
            darkWallpaperCount = darkWallpaperCount,
        )
    }

    suspend fun activateFromCache(
        context: Context,
        settingsManager: SettingsManager,
        settingsViewModel: SettingsViewModel?,
        cacheKey: String,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): Result<ThemeApply.ApplyResult> = settingsManager.runWithThemeActivation {
        withContext(Dispatchers.IO) {
            themeDiskMutex.withLock {
                activateFromCacheLocked(
                    context = context,
                    settingsManager = settingsManager,
                    settingsViewModel = settingsViewModel,
                    cacheKey = cacheKey,
                    applyTargets = applyTargets,
                )
            }
        }
    }

    private suspend fun activateFromCacheLocked(
        context: Context,
        settingsManager: SettingsManager,
        settingsViewModel: SettingsViewModel?,
        cacheKey: String,
        applyTargets: Set<ThemeApplyTarget>? = null,
    ): Result<ThemeApply.ApplyResult> {
        return runCatching {
            val dir = cacheDir(context, cacheKey)
            val manifest = readManifest(context, cacheKey)
                ?: throw IllegalArgumentException("theme_cache_missing")
            val themeJson = File(dir, THEME_JSON_FILE).readText()
            ThemeRuntimeState.seedFromThemeJsonIfMissing(dir, themeJson)
            val themeSections = ThemeSection.parseJsonArray(
                runCatching { JSONObject(themeJson) }.getOrNull()?.optJSONArray("sections"),
            ).ifEmpty { manifest.sections }
            val availableTargets = ThemeApplyTargetAvailability.detectAvailable(
                buildParsedBundleFromCache(dir, themeJson),
            )
            val resolvedTargets = resolveApplyTargetsForActivation(
                manifest = manifest,
                themeSections = themeSections,
                availableTargets = availableTargets,
                requestedTargets = applyTargets,
            )
            if (resolvedTargets.isEmpty()) {
                throw IllegalArgumentException("theme_apply_targets_empty")
            }
            val previousCacheKey = settingsManager.activeThemeUriFlow.first().trim()
            val previousTargets = settingsManager.activeThemeApplyTargetsFlow.first()
            val normalizedCacheKey = ThemeCacheKeys.sanitizeCacheKey(cacheKey)

            val importResult = ThemeLayoutExport.importJson(
                context = context,
                settingsManager = settingsManager,
                json = themeJson,
                applyTargets = resolvedTargets,
                cacheKey = normalizedCacheKey,
            )
            if (importResult.isFailure) {
                throw importResult.exceptionOrNull() ?: IllegalArgumentException("theme_import_failed")
            }

            ThemeRuntimeState.applyActivationOverrides(
                settingsManager = settingsManager,
                cacheDir = dir,
                themeJson = themeJson,
                applyTargets = resolvedTargets,
            )

            applyWallpaperDirsFromCache(settingsManager, dir, resolvedTargets)
            if (ThemeApplyTarget.FLOATING_SCREENS in resolvedTargets) {
                FloatingScreenTheme.applyWallpaperDirs(settingsManager, dir)
            }

            val exportSections = ThemeApplyTarget.exportSectionsFromTargets(resolvedTargets)
            settingsManager.saveActiveTheme(
                uri = normalizedCacheKey,
                fingerprint = manifest.fingerprint,
                sections = exportSections,
                applyTargets = resolvedTargets,
            )

            fun targetSourceChanged(target: ThemeApplyTarget): Boolean {
                val previousSource = previousCacheKey.takeIf { target in previousTargets }.orEmpty()
                val nextSource = normalizedCacheKey.takeIf { target in resolvedTargets }.orEmpty()
                return previousSource != nextSource
            }
            if (ThemeApplyTarget.MAIN_SCREEN_WALLPAPERS in resolvedTargets ||
                ThemeApplyTarget.FLOATING_SCREENS in resolvedTargets ||
                targetSourceChanged(ThemeApplyTarget.MAIN_SCREEN_WALLPAPERS)
            ) {
                settingsManager.bumpMainScreenWallpaperRevision()
            }
            if (ThemeApplyTarget.APP_ICONS in resolvedTargets ||
                targetSourceChanged(ThemeApplyTarget.APP_ICONS)
            ) {
                settingsManager.bumpLauncherAppIconRevision()
                settingsManager.bumpHttpRequestIconRevision()
            }
            if (ThemeApplyTarget.UI_ICONS in resolvedTargets ||
                targetSourceChanged(ThemeApplyTarget.UI_ICONS)
            ) {
                if (ThemeApplyTarget.UI_ICONS in resolvedTargets) {
                    applyUiIconPreserveColorsFromThemeJson(settingsManager, themeJson)
                }
                settingsManager.bumpUiIconRevision()
            }
            if (ThemeApplyTarget.TILE_BACKGROUNDS in resolvedTargets ||
                targetSourceChanged(ThemeApplyTarget.TILE_BACKGROUNDS)
            ) {
                settingsManager.bumpTileBackgroundImageRevision()
            }
            val panelTargets = setOf(
                ThemeApplyTarget.MAIN_SCREEN_PANELS,
                ThemeApplyTarget.FLOATING_PANELS,
                ThemeApplyTarget.FLOATING_SCREENS,
            )
            if (resolvedTargets.any { it in panelTargets } ||
                panelTargets.any { targetSourceChanged(it) }
            ) {
                settingsManager.bumpPanelBackgroundImageRevision()
            }

            val iconsInTheme = if (ThemeApplyTarget.APP_ICONS in resolvedTargets) {
                LauncherAppIconPaths.countThemeCacheIcons(context.filesDir, cacheKey)
            } else {
                0
            }
            val httpRequestIconsInTheme = if (ThemeApplyTarget.APP_ICONS in resolvedTargets) {
                HttpRequestIconPaths.countThemeCacheIcons(context.filesDir, cacheKey)
            } else {
                0
            }
            val tileBackgroundsInTheme = if (ThemeApplyTarget.TILE_BACKGROUNDS in resolvedTargets) {
                TileBackgroundImageStorage.countThemeCacheFiles(context.filesDir, cacheKey)
            } else {
                0
            }
            val uiIconsInTheme = if (ThemeApplyTarget.UI_ICONS in resolvedTargets) {
                UiIconPaths.countThemeCacheIcons(context.filesDir, cacheKey)
            } else {
                0
            }

            ThemeApply.ApplyResult(
                sections = exportSections,
                applyTargets = resolvedTargets,
                iconsImported = iconsInTheme,
                httpRequestIconsImported = httpRequestIconsInTheme,
                tileBackgroundsImported = tileBackgroundsInTheme,
                uiIconsImported = uiIconsInTheme,
            )
        }
    }

    private fun buildParsedBundleFromCache(dir: File, themeJson: String): ThemeBundleExport.ParsedThemeBundle {
        fun readAssetDir(subdir: String): Map<String, ByteArray> {
            val root = File(dir, subdir)
            if (!root.isDirectory) return emptyMap()
            val out = linkedMapOf<String, ByteArray>()
            root.walkTopDown().filter { it.isFile }.forEach { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                out[rel] = file.readBytes()
            }
            return out
        }
        return ThemeBundleExport.ParsedThemeBundle(
            themeJson = themeJson,
            icons = readAssetDir(ICONS_DIR).mapKeys { it.key.substringAfterLast('/') },
            httpRequestIcons = readAssetDir(HTTP_REQUEST_ICONS_DIR).mapKeys { it.key.substringAfterLast('/') },
            uiIcons = readAssetDir(UI_ICONS_DIR).mapKeys { it.key.substringAfterLast('/') },
            tileBackgrounds = readAssetDir(TILE_BACKGROUNDS_DIR),
            panelBackgrounds = readAssetDir(PANEL_BACKGROUNDS_DIR),
            screensaverBackgrounds = readAssetDir(SCREENSAVER_BACKGROUNDS_DIR),
            lightWallpapers = readAssetDir(WALLPAPER_LIGHT_DIR).mapKeys { it.key.substringAfterLast('/') },
            darkWallpapers = readAssetDir(WALLPAPER_DARK_DIR).mapKeys { it.key.substringAfterLast('/') },
        )
    }

    internal fun resolveApplyTargetsForMaterialize(
        parsed: ThemeBundleExport.ParsedThemeBundle,
        themeSections: Set<ThemeSection>,
        requestedTargets: Set<ThemeApplyTarget>?,
        existingManifest: ThemeManifest?,
    ): Set<ThemeApplyTarget> {
        val available = ThemeApplyTargetAvailability.detectAvailable(parsed)
        if (requestedTargets != null) {
            return requestedTargets.intersect(available)
        }
        if (existingManifest != null && existingManifest.applyTargets.isNotEmpty()) {
            return existingManifest.applyTargets.intersect(available)
        }
        return ThemeApplyTargetAvailability.defaultEnabled(available)
    }

    internal fun resolveApplyTargetsForActivation(
        manifest: ThemeManifest,
        themeSections: Set<ThemeSection>,
        availableTargets: Set<ThemeApplyTarget>,
        requestedTargets: Set<ThemeApplyTarget>?,
    ): Set<ThemeApplyTarget> {
        if (requestedTargets != null) {
            return requestedTargets.intersect(availableTargets)
        }
        if (manifest.applyTargets.isNotEmpty()) {
            return manifest.applyTargets.intersect(availableTargets)
        }
        return ThemeApplyTarget.fromLegacySections(themeSections).intersect(availableTargets)
            .ifEmpty { ThemeApplyTargetAvailability.defaultEnabled(availableTargets) }
    }

    suspend fun clearThemeCachesExcept(
        context: Context,
        settingsManager: SettingsManager,
        keepCacheKey: String?,
    ) = withContext(Dispatchers.IO) {
        settingsManager.runWithThemeActivation {
            themeDiskMutex.withLock {
                clearThemeCachesExceptLocked(context, keepCacheKey)
            }
        }
    }

    private fun clearThemeCachesExceptLocked(context: Context, keepCacheKey: String?) {
        val keep = keepCacheKey?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { ThemeCacheKeys.sanitizeCacheKey(it) }
        val root = themesRootDir(context)
        if (!root.isDirectory) return
        root.listFiles()?.forEach { child ->
            if (!child.isDirectory) return@forEach
            if (keep != null && child.name == keep) return@forEach
            child.deleteRecursively()
        }
    }

    internal fun wallpaperFolderUriFromCacheDir(dir: File): String? {
        return if (dir.isDirectory && dir.listFiles()?.any { it.isFile } == true) {
            Uri.fromFile(dir).toString()
        } else {
            null
        }
    }

    /**
     * Copies [pickedUri] into the materialized theme wallpaper folder (light or dark) and returns
     * the stored file name. When the pick already points at a file inside that folder, reuses it.
     */
    suspend fun importPickedWallpaperIntoCache(
        context: Context,
        cacheKey: String,
        forLightTheme: Boolean,
        pickedUri: Uri,
        preferredFileName: String,
        subDirOverride: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        themeDiskMutex.withLock {
            if (!isMaterialized(context, cacheKey)) return@withLock null
            val subDir = subDirOverride ?: if (forLightTheme) WALLPAPER_LIGHT_DIR else WALLPAPER_DARK_DIR
            val targetDir = File(cacheDir(context, cacheKey), subDir)
            targetDir.mkdirs()
            val existingInFolder = localFileFromEmbeddedStoragePath(pickedUri)
                ?: pickedUri.takeIf { it.scheme.equals("file", ignoreCase = true) }
                    ?.path?.let { File(it) }
            if (existingInFolder != null &&
                existingInFolder.isFile &&
                existingInFolder.parentFile?.canonicalFile == targetDir.canonicalFile
            ) {
                return@withLock existingInFolder.name
            }
            if (isWallpaperFileOverSizeLimit(context, pickedUri)) return@withLock null
            val fileName = uniqueWallpaperFileName(targetDir, preferredFileName)
            val dest = File(targetDir, fileName)
            val copiedOk = runCatching {
                context.contentResolver.openInputStream(pickedUri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                dest.isFile && dest.length() > 0L && dest.length() <= MAIN_SCREEN_WALLPAPER_MAX_FILE_BYTES
            }.getOrElse {
                if (dest.exists()) dest.delete()
                false
            }
            if (!copiedOk) {
                if (dest.exists()) dest.delete()
                return@withLock null
            }
            fileName
        }
    }

    fun wallpaperFolderFile(context: Context, cacheKey: String, forLightTheme: Boolean): File =
        File(cacheDir(context, cacheKey), if (forLightTheme) WALLPAPER_LIGHT_DIR else WALLPAPER_DARK_DIR)

    /**
     * Writes current DataStore layout/settings covered by the theme's apply targets into
     * [THEME_JSON_FILE] and refreshes the manifest fingerprint so a later activate restores
     * live edits (e.g. after drive-mode theme switch).
     */
    suspend fun snapshotLiveLayoutToThemeCache(
        context: Context,
        settingsManager: SettingsManager,
        cacheKey: String,
    ): Boolean = withContext(Dispatchers.IO) {
        themeDiskMutex.withLock {
            snapshotLiveLayoutToThemeCacheLocked(context, settingsManager, cacheKey)
        }
    }

    private suspend fun snapshotLiveLayoutToThemeCacheLocked(
        context: Context,
        settingsManager: SettingsManager,
        cacheKey: String,
    ): Boolean {
        val normalizedKey = cacheKey.trim()
        if (!ThemeCacheKeys.isLikelyCacheKey(normalizedKey)) return false
        if (!isMaterialized(context, normalizedKey)) return false
        val manifest = readManifest(context, normalizedKey) ?: return false
        val targets = ThemeApplyTarget.resolveActive(manifest.applyTargets, manifest.sections)
        if (targets.isEmpty()) return false
        val themeJson = ThemeLayoutExport.exportJson(
            context = context,
            settingsManager = settingsManager,
            applyTargets = targets,
        )
        val dir = cacheDir(context, normalizedKey)
        File(dir, THEME_JSON_FILE).writeText(themeJson)
        val fingerprint = ThemeFingerprint.sha256(themeJson)
        writeManifest(dir, manifest.copy(fingerprint = fingerprint))
        if (ThemeApplyTarget.FLOATING_SCREENS in targets) {
            ThemeRuntimeState.patchFloatingScreens(dir, settingsManager.floatingScreensRuntimeFlow.first())
        }
        val activeKey = settingsManager.activeThemeUriFlow.first().trim()
        if (activeKey == ThemeCacheKeys.sanitizeCacheKey(normalizedKey) || activeKey == normalizedKey) {
            settingsManager.saveActiveTheme(
                uri = ThemeCacheKeys.sanitizeCacheKey(normalizedKey),
                fingerprint = fingerprint,
                sections = ThemeApplyTarget.exportSectionsFromTargets(targets),
                applyTargets = targets,
            )
        }
        return true
    }

    internal fun uniqueWallpaperFileName(targetDir: File, preferredFileName: String): String {
        val raw = preferredFileName.trim().replace('\\', '/').substringAfterLast('/')
        val sanitized = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_', '.')
            .ifBlank { "wallpaper.jpg" }
        val dot = sanitized.lastIndexOf('.')
        val (base, ext) = if (dot > 0 && dot < sanitized.length - 1) {
            sanitized.substring(0, dot) to sanitized.substring(dot)
        } else {
            sanitized to ".jpg"
        }
        var candidate = "$base$ext"
        var suffix = 2
        while (File(targetDir, candidate).exists()) {
            candidate = "${base}_$suffix$ext"
            suffix++
        }
        return candidate
    }

    fun formatRuntimeJsonDebugText(
        context: Context,
        cacheKeyRaw: String,
        dataStoreSelections: MainScreenWallpaperSelectionsByPage,
    ): String {
        val cacheKey = cacheKeyRaw.trim()
        if (cacheKey.isEmpty()) {
            return context.getString(R.string.themes_runtime_debug_no_active_theme)
        }
        if (!ThemeCacheKeys.isLikelyCacheKey(cacheKey)) {
            return context.getString(R.string.themes_runtime_debug_not_cache_key, cacheKey)
        }
        if (!isMaterialized(context, cacheKey)) {
            return context.getString(R.string.themes_runtime_debug_cache_missing, cacheKey)
        }
        val dir = cacheDir(context, cacheKey)
        val runtimeFile = File(dir, ThemeRuntimeState.RUNTIME_JSON_FILE)
        val raw = ThemeRuntimeState.readRawText(dir)
        return buildString {
            append(context.getString(R.string.themes_runtime_debug_cache_key_label))
            append(": ")
            appendLine(cacheKey)
            append(context.getString(R.string.themes_runtime_debug_file_path_label))
            append(": ")
            appendLine(runtimeFile.absolutePath)
            appendLine()
            append(context.getString(R.string.themes_runtime_debug_datastore_label))
            appendLine()
            appendLine(dataStoreSelections.toJson().toString(2))
            appendLine()
            append(context.getString(R.string.themes_runtime_debug_runtime_label))
            appendLine()
            if (raw == null) {
                append(context.getString(R.string.themes_runtime_debug_file_missing))
            } else {
                append(raw)
            }
        }
    }

    suspend fun syncWallpaperSelectionToActiveThemeCache(
        context: Context,
        settingsManager: SettingsManager,
        wallpaperSelections: MainScreenWallpaperSelectionsByPage? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        if (wallpaperSelections == null) return@withContext false
        syncRuntimeStateToThemeCache(
            context = context,
            cacheKey = settingsManager.activeThemeUriFlow.first().trim(),
            wallpaperSelections = wallpaperSelections,
        )
    }

    suspend fun syncCurrentPageToActiveThemeCache(
        context: Context,
        settingsManager: SettingsManager,
        currentPage: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        syncRuntimeStateToThemeCache(
            context = context,
            cacheKey = settingsManager.activeThemeUriFlow.first().trim(),
            currentPage = currentPage,
        )
    }

    suspend fun syncRuntimeStateToThemeCache(
        context: Context,
        cacheKey: String,
        wallpaperSelections: MainScreenWallpaperSelectionsByPage? = null,
        currentPage: Int? = null,
        currentPageWindowMode: Int? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val normalizedKey = cacheKey.trim()
        if (!ThemeCacheKeys.isLikelyCacheKey(normalizedKey)) return@withContext false
        if (!isMaterialized(context, normalizedKey)) return@withContext false
        val dir = cacheDir(context, normalizedKey)
        ThemeRuntimeState.patch(
            cacheDir = dir,
            wallpaperSelections = wallpaperSelections,
            currentPage = currentPage,
            currentPageWindowMode = currentPageWindowMode,
        )
        true
    }

    private suspend fun applyWallpaperDirsFromCache(
        settingsManager: SettingsManager,
        cacheDir: File,
        applyTargets: Set<ThemeApplyTarget>,
    ) {
        if (ThemeApplyTarget.MAIN_SCREEN_WALLPAPERS !in applyTargets) {
            return
        }

        val lightUri = wallpaperFolderUriFromCacheDir(File(cacheDir, WALLPAPER_LIGHT_DIR))
        settingsManager.saveMainScreenWallpaperLightFolderUri(lightUri)

        val darkUri = wallpaperFolderUriFromCacheDir(File(cacheDir, WALLPAPER_DARK_DIR))
        settingsManager.saveMainScreenWallpaperDarkFolderUri(darkUri)

    }

    /**
     * Writes [archiveFiles]; when [syncExisting] is true, keeps existing same-name files and
     * deletes cache files that are not present in the archive.
     *
     * When [shrinkOversizedImages] is true (tile/panel backgrounds), newly written files and
     * already-cached same-name files are downscaled on disk if either edge exceeds
     * [UI_IMAGE_DECODE_MAX_EDGE_PX] — so a phone photo in a `.tboxtheme` cannot stay at
     * full resolution for a small overlay.
     */
    private fun syncAssetDirectory(
        targetDir: File,
        archiveFiles: Map<String, ByteArray>,
        syncExisting: Boolean,
        shrinkOversizedImages: Boolean = false,
        shrinkMaxEdgePx: Int = UI_IMAGE_DECODE_MAX_EDGE_PX,
        rasterizeXmlIcons: Boolean = false,
        xmlMaxEdgePx: Int = 512,
    ): Int {
        targetDir.mkdirs()
        var written = 0
        archiveFiles.forEach { (name, bytes) ->
            val dest = File(targetDir, name)
            if (syncExisting && dest.isFile) {
                if (rasterizeXmlIcons) {
                    CustomIconImport.rasterizeStoredXmlIfNeeded(dest, xmlMaxEdgePx)
                }
                if (shrinkOversizedImages) {
                    shrinkImageFileIfOversized(dest, shrinkMaxEdgePx)
                }
                return@forEach
            }
            dest.parentFile?.mkdirs()
            dest.writeBytes(bytes)
            if (rasterizeXmlIcons) {
                CustomIconImport.rasterizeStoredXmlIfNeeded(dest, xmlMaxEdgePx)
            }
            if (shrinkOversizedImages) {
                shrinkImageFileIfOversized(dest, shrinkMaxEdgePx)
            }
            written++
        }
        if (syncExisting) {
            val archiveNames = archiveFiles.keys.toSet()
            if (targetDir.isDirectory) {
                targetDir.walkTopDown().filter { it.isFile }.forEach { existing ->
                    val rel = existing.relativeTo(targetDir).path.replace('\\', '/')
                    if (rel !in archiveNames) {
                        existing.delete()
                    }
                }
            }
        }
        return written
    }

    private fun writeManifest(dir: File, manifest: ThemeManifest) {
        val json = JSONObject()
        json.put("cacheKey", manifest.cacheKey)
        json.put("sourceUri", manifest.sourceUri)
        json.put("sourceDisplayName", manifest.sourceDisplayName)
        json.put("materializedAtMillis", manifest.materializedAtMillis)
        json.put("fingerprint", manifest.fingerprint)
        json.put("sections", ThemeSection.toJsonArray(manifest.sections))
        if (manifest.applyTargets.isNotEmpty()) {
            json.put("applyTargets", ThemeApplyTarget.toJsonArray(manifest.applyTargets))
        }
        File(dir, MANIFEST_FILE).writeText(json.toString(2))
    }

    private suspend fun applyUiIconPreserveColorsFromThemeJson(
        settingsManager: SettingsManager,
        themeJson: String,
    ) {
        val root = runCatching { JSONObject(themeJson) }.getOrNull() ?: return
        val section = root.optJSONObject(ThemeSection.UI_ICONS.jsonKey) ?: return
        val keysArr = section.optJSONArray("keys") ?: JSONArray()
        val preserveArr = section.optJSONArray("preserveColors") ?: JSONArray()
        val keys = buildList {
            for (i in 0 until keysArr.length()) {
                val key = keysArr.optString(i).trim()
                if (UiIconPaths.isValidKey(key)) add(key)
            }
        }
        val preserve = buildList {
            for (i in 0 until preserveArr.length()) {
                val key = preserveArr.optString(i).trim()
                if (UiIconPaths.isValidKey(key)) add(key)
            }
        }
        settingsManager.mergeUiIconPreserveColorsFromTheme(
            themeKeys = keys,
            preserveColorsKeys = preserve,
            bumpRevision = false,
        )
    }

    private fun parseManifest(obj: JSONObject): ThemeManifest {
        return ThemeManifest(
            cacheKey = obj.optString("cacheKey"),
            sourceUri = obj.optString("sourceUri"),
            sourceDisplayName = obj.optString("sourceDisplayName"),
            materializedAtMillis = obj.optLong("materializedAtMillis"),
            fingerprint = obj.optString("fingerprint"),
            sections = ThemeSection.parseJsonArray(obj.optJSONArray("sections")),
            applyTargets = ThemeApplyTarget.parseJsonArray(obj.optJSONArray("applyTargets")),
        )
    }
}
