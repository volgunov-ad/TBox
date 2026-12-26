package vad.dashing.store

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import vad.dashing.store.catalog.StoreCatalog
import vad.dashing.store.catalog.StoreCatalogEntry
import vad.dashing.store.catalog.StorePublicShareUrl
import vad.dashing.store.catalog.StoreSection
import vad.dashing.store.catalog.YandexDiskPath
import vad.dashing.store.dcl.StoreDclAppLauncher
import vad.dashing.store.disk.ApkLanguage
import vad.dashing.store.disk.AppChangelogState
import vad.dashing.store.disk.AppReleaseInfo
import vad.dashing.store.disk.AppReleaseManifest
import vad.dashing.store.disk.CloudSource
import vad.dashing.store.disk.StoreCloudFacade
import vad.dashing.store.disk.UpdateChannel
import vad.dashing.store.disk.isReleaseNewer
import vad.dashing.store.dexopt.StoreAdbAvailability
import vad.dashing.store.install.ApkInstaller
import vad.dashing.store.install.StoreAdbPmInstaller
import vad.dashing.store.install.ApkSigner
import vad.dashing.store.install.ApkUninstaller
import vad.dashing.store.install.ApkVerifier
import vad.dashing.store.install.CardFilesDownloader
import vad.dashing.store.install.CardFilesResult
import vad.dashing.store.install.DownloadsSaver
import vad.dashing.store.install.InstallPermissionHelper

data class InstalledAppInfo(
    val versionName: String,
    val versionCode: Long,
)

data class StoreAppRow(
    val entry: StoreCatalogEntry,
    val remotes: List<AppReleaseInfo> = emptyList(),
    /** Channel that actually provided [remotes] (may fall back to release). */
    val remotesChannel: UpdateChannel = UpdateChannel.RELEASE,
    val selectedFlavor: String? = null,
    val installed: InstalledAppInfo? = null,
    val unsupportedOnHu: Boolean = false,
    val manifestError: String? = null,
) {
    val remote: AppReleaseInfo?
        get() {
            if (remotes.isEmpty()) return null
            val preferred = selectedFlavor
            return AppReleaseManifest(1, remotes).preferredRelease(preferred)
        }

    val languageFlavors: List<String>
        get() = remotes
            .map { it.flavor.lowercase() }
            .filter { it == "ru" || it == "en" }
            .distinct()

    val hasLanguageChoice: Boolean get() = languageFlavors.size >= 2

    /**
     * Language for catalog title/summary: per-app APK flavor picker first,
     * then [fallback] (global APK language preference), else `ru`.
     */
    fun catalogLang(fallback: String = "ru"): String {
        val selected = selectedFlavor?.lowercase()
        if (selected == "ru" || selected == "en") return selected
        val preferred = fallback.lowercase()
        if (preferred == "ru" || preferred == "en") return preferred
        return "ru"
    }

    fun displayTitle(fallbackLang: String = "ru"): String =
        entry.displayTitle(catalogLang(fallbackLang))

    fun displaySummary(fallbackLang: String = "ru"): String =
        entry.displaySummary(catalogLang(fallbackLang))

    val updateAvailable: Boolean
        get() {
            val remoteCode = remote?.versionCode ?: return false
            val installedCode = installed?.versionCode ?: return true
            return isReleaseNewer(remoteCode, installedCode)
        }
}

sealed interface StoreListState {
    data object Idle : StoreListState
    data object Loading : StoreListState
    data class Ready(
        val rows: List<StoreAppRow>,
        val publishedAt: String = "",
        val sections: List<StoreSection> = emptyList(),
    ) : StoreListState
    data class Error(val message: String) : StoreListState
}

/** Where a downloaded APK goes: the system installer on this device, or public Downloads. */
enum class DownloadTarget {
    INSTALL,
    DOWNLOADS,
}

sealed interface StoreActionState {
    data object Idle : StoreActionState
    data class Downloading(
        val appId: String,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long? = null,
        val target: DownloadTarget = DownloadTarget.INSTALL,
    ) : StoreActionState {
        val percent: Int?
            get() = if (totalBytes != null && totalBytes > 0L) {
                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            } else {
                null
            }
    }

    data class Verifying(
        val appId: String,
        val target: DownloadTarget = DownloadTarget.INSTALL,
    ) : StoreActionState
    data class ReadyToInstall(
        val appId: String,
        val apkFile: File,
        val release: AppReleaseInfo,
        val entry: StoreCatalogEntry,
        /** Signer of [apkFile] read while verifying; null when it was not needed or unreadable. */
        val apkSigner: ApkSigner? = null,
    ) : StoreActionState

    /** Checking the existing localhost ADB session after Install. */
    data class CheckingAdb(val appId: String) : StoreActionState

    /** ADB is available: wait for compile-after-install yes / no. */
    data class AskCompileAfterInstall(
        val appId: String,
        val apkFile: File,
        val release: AppReleaseInfo,
        val entry: StoreCatalogEntry,
        val apkSigner: ApkSigner? = null,
    ) : StoreActionState

    data class QuietInstalling(val appId: String) : StoreActionState

    /** Quiet `pm install` failed; APK is still prepared for the system installer. */
    data class QuietInstallFailed(
        val appId: String,
        val apkFile: File,
        val release: AppReleaseInfo,
        val entry: StoreCatalogEntry,
        val apkSigner: ApkSigner? = null,
        val reason: String,
    ) : StoreActionState

    data class CompilingAfterInstall(
        val appId: String,
        val packageName: String,
    ) : StoreActionState

    /** Quiet install finished; Store shows its own Open / Done. */
    data class InstalledAfterCompile(
        val appId: String,
        val packageName: String,
        val compiled: Boolean,
        val compileError: String? = null,
    ) : StoreActionState

    /** APK saved to public Downloads (phone apps, or any app to install elsewhere). */
    data class SavedToDownloads(
        val appId: String,
        val downloadsPath: String,
        val release: AppReleaseInfo,
        val entry: StoreCatalogEntry,
    ) : StoreActionState

    data class Error(val appId: String?, val message: String) : StoreActionState

    val activeAppId: String?
        get() = when (this) {
            is Downloading -> appId
            is Verifying -> appId
            is CheckingAdb -> appId
            is QuietInstalling -> appId
            is CompilingAfterInstall -> appId
            else -> null
        }

    val blocksOpen: Boolean
        get() = this is QuietInstalling || this is CompilingAfterInstall
}

/** Manual card-file (`downloads`) download; separate from the APK install flow. */
sealed interface CardFileActionState {
    data object Idle : CardFileActionState
    data class Downloading(
        val appId: String,
        val fileName: String,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long? = null,
    ) : CardFileActionState {
        val percent: Int?
            get() = if (totalBytes != null && totalBytes > 0L) {
                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            } else {
                null
            }
    }

    data class Saved(
        val appId: String,
        val fileName: String,
        val files: CardFilesResult,
    ) : CardFileActionState

    data class Error(
        val appId: String,
        val fileName: String?,
        val message: String,
    ) : CardFileActionState

    val activeAppId: String?
        get() = when (this) {
            is Downloading -> appId
            else -> null
        }
}

/** Machine-readable error keys the UI maps to localized strings. */
object StoreErrors {
    const val NETWORK_UNAVAILABLE = "network_unavailable"
    const val PHONE_APK_NOT_FOR_HU = "phone_apk_not_for_hu"
    const val DOWNLOADS_PERMISSION = "downloads_permission_denied"
    const val NO_ACTIVITY = "no_activity"
    const val CHECKSUM_MISMATCH = "checksum_mismatch"
    const val PACKAGE_MISMATCH = "package_mismatch"
    const val CERT_MISMATCH = "cert_mismatch"
    const val CERT_UNREADABLE = "cert_unreadable"
    const val CERT_CONFLICTS_INSTALLED = "cert_conflicts_installed"
    const val APK_MISSING = "apk_missing"
    const val DOWNLOADS_WRITE_FAILED = "downloads_write_failed"
    const val FILE_CHECKSUM_MISMATCH = "file_checksum_mismatch"
    const val FILE_WRITE_FAILED = "file_write_failed"
    /** Catalog JSON/list could not be downloaded from Yandex/Mail.ru. */
    const val CATALOG_UNAVAILABLE = "catalog_unavailable"
    /** Catalog JSON was downloaded but could not be read. */
    const val CATALOG_PARSE = "catalog_parse"
    /** APK or card file download from the cloud failed. */
    const val DOWNLOAD_FAILED = "download_failed"
    /** Cloud request timed out. */
    const val DOWNLOAD_TIMEOUT = "download_timeout"
    /** Per-app version.json / release info could not be downloaded. */
    const val APP_INFO_UNAVAILABLE = "app_info_unavailable"
    /** Per-app version.json was downloaded but could not be read. */
    const val APP_INFO_PARSE = "app_info_parse"
    /** Per-app version.json has no usable releases. */
    const val APP_INFO_EMPTY = "app_info_empty"
    /** Fallback when no more specific key fits — never show raw exception text. */
    const val GENERIC = "generic_failure"
    const val QUIET_INSTALL_FAILED = "quiet_install_failed"
}

class StoreRepository(
    private val context: Context,
    private val preferences: StorePreferences = StorePreferences(context),
) {
    private val cloud = StoreCloudFacade(
        yandexPublicKey = BuildConfig.STORE_PUBLIC_KEY,
        mailRuWeblink = BuildConfig.STORE_MAILRU_WEBLINK,
        sourceProvider = { preferences.cloudSource },
    )

    private val _listState = MutableStateFlow<StoreListState>(StoreListState.Idle)
    val listState: StateFlow<StoreListState> = _listState.asStateFlow()

    private val _actionState = MutableStateFlow<StoreActionState>(StoreActionState.Idle)
    val actionState: StateFlow<StoreActionState> = _actionState.asStateFlow()

    private val _cardFileActionState = MutableStateFlow<CardFileActionState>(CardFileActionState.Idle)
    val cardFileActionState: StateFlow<CardFileActionState> = _cardFileActionState.asStateFlow()

    private val _channel = MutableStateFlow(preferences.channel)
    val channel: StateFlow<UpdateChannel> = _channel.asStateFlow()

    private val _cloudSource = MutableStateFlow(preferences.cloudSource)
    val cloudSource: StateFlow<CloudSource> = _cloudSource.asStateFlow()

    private val _apkLanguage = MutableStateFlow(preferences.apkLanguage)
    val apkLanguage: StateFlow<ApkLanguage> = _apkLanguage.asStateFlow()

    private val _appChangelogs = MutableStateFlow<Map<String, AppChangelogState>>(emptyMap())
    val appChangelogs: StateFlow<Map<String, AppChangelogState>> = _appChangelogs.asStateFlow()

    private val huKind: HuKind = HuProfile.detect(context.packageManager)
    val hu: HuKind get() = huKind

    @Volatile private var lastRows: List<StoreAppRow> = emptyList()
    @Volatile private var lastPrepared: StoreActionState.ReadyToInstall? = null
    @Volatile private var downloadInProgress = false
    @Volatile private var cardFileDownloadInProgress = false

    init {
        StoreAdbPmInstaller.clearStaging(context)
    }

    /** UI language of this Store APK (`ru` / `en` product flavor). */
    fun storeUiLang(): String =
        if (BuildConfig.FLAVOR.equals("en", ignoreCase = true)) "en" else "ru"

    fun setChannel(channel: UpdateChannel) {
        preferences.channel = channel
        _channel.value = channel
        _actionState.value = StoreActionState.Idle
        _cardFileActionState.value = CardFileActionState.Idle
        _appChangelogs.value = emptyMap()
    }

    fun setCloudSource(source: CloudSource) {
        preferences.cloudSource = source
        _cloudSource.value = source
        _actionState.value = StoreActionState.Idle
        _cardFileActionState.value = CardFileActionState.Idle
        _appChangelogs.value = emptyMap()
    }

    fun setApkLanguage(language: ApkLanguage) {
        preferences.apkLanguage = language
        _apkLanguage.value = language
        if (_actionState.value.activeAppId == null) {
            _actionState.value = StoreActionState.Idle
        }
        reselectFlavors(language.flavor)
    }

    /** Per-app override when the catalog entry publishes both `ru` and `en`. */
    fun setAppApkFlavor(appId: String, flavor: String) {
        val ready = _listState.value as? StoreListState.Ready ?: return
        val updated = ready.rows.map { row ->
            if (row.entry.id != appId) return@map row
            if (row.remotes.none { it.flavor.equals(flavor, ignoreCase = true) }) return@map row
            row.copy(selectedFlavor = flavor.lowercase())
        }
        lastRows = updated
        _listState.value = ready.copy(rows = updated)
        val action = _actionState.value
        if (action.activeAppId == null) {
            _actionState.value = StoreActionState.Idle
        }
    }

    fun cloud(): StoreCloudFacade = cloud

    private fun reselectFlavors(preferred: String) {
        val ready = _listState.value as? StoreListState.Ready ?: return
        val updated = ready.rows.map { row ->
            val selected = AppReleaseManifest(1, row.remotes).preferredRelease(preferred)?.flavor
                ?: row.selectedFlavor
            row.copy(selectedFlavor = selected)
        }
        lastRows = updated
        _listState.value = ready.copy(rows = updated)
    }

    /**
     * Reloads catalog and per-app manifests. The caller cancels a previous refresh
     * before starting a new one (channel / source switch while loading).
     *
     * Card list / icon / downloads always come from the **release** catalog.
     * Per-app version.json / APK / changelog prefer the selected channel and
     * fall back to release when missing.
     */
    suspend fun refreshCatalog() {
        if (!isNetworkAvailable()) {
            _listState.value = StoreListState.Error(StoreErrors.NETWORK_UNAVAILABLE)
            return
        }
        _listState.value = StoreListState.Loading
        _appChangelogs.value = emptyMap()
        try {
            val channel = _channel.value
            val catalogJson = withContext(Dispatchers.IO) {
                // Cards (description, sections, icon, downloads) are release-only.
                cloud.fetchText(YandexDiskPath.catalogPath(UpdateChannel.RELEASE))
            }
            val catalog = StoreCatalog.parse(catalogJson)
            val storeVersion = BuildConfig.VERSION_CODE.toLong()
            val entries = catalog.apps.filter { it.minStoreVersionCode <= storeVersion }
            val rows = coroutineScope {
                entries.map { entry ->
                    async(Dispatchers.IO) { buildRow(channel, entry) }
                }.awaitAll()
            }
            lastRows = rows
            _listState.value = StoreListState.Ready(
                rows = rows,
                publishedAt = catalog.publishedAt,
                sections = catalog.sections,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _listState.value = StoreListState.Error(
                errorText(error, StoreErrorContext.CATALOG),
            )
        }
    }

    private fun buildRow(channel: UpdateChannel, entry: StoreCatalogEntry): StoreAppRow {
        val unsupported = !entry.supportsHu(huKind.catalogTag)
        // Phone APKs are not installed on the HU — skip PackageManager lookup.
        val installed = if (entry.isPhoneDistribution) null else installedInfo(entry.packageName)
        // Releases are loaded for unsupported apps too: they can still be saved to Downloads.
        return try {
            val (releases, remotesChannel) = loadReleasesWithFallback(channel, entry)
            val preferred = _apkLanguage.value.flavor
            val selected = AppReleaseManifest(1, releases).preferredRelease(preferred)?.flavor
            StoreAppRow(
                entry = entry,
                remotes = releases,
                remotesChannel = remotesChannel,
                selectedFlavor = selected,
                installed = installed,
                unsupportedOnHu = unsupported,
            )
        } catch (error: Exception) {
            StoreAppRow(
                entry = entry,
                installed = installed,
                unsupportedOnHu = unsupported,
                manifestError = if (unsupported) {
                    null
                } else {
                    errorText(error, StoreErrorContext.MANIFEST)
                },
            )
        }
    }

    /**
     * Downloads and verifies the selected release of [appId].
     * Phone-distribution apps always go to Downloads; others go to [target].
     * Card extras (`downloads`) are not fetched here — use [downloadCardFile].
     */
    suspend fun downloadAndVerify(appId: String, target: DownloadTarget = DownloadTarget.INSTALL) {
        if (downloadInProgress || cardFileDownloadInProgress) return
        if (quietInstallInProgress()) return
        val row = lastRows.firstOrNull { it.entry.id == appId } ?: return
        val release = row.remote ?: return
        val effectiveTarget = if (row.entry.isPhoneDistribution) DownloadTarget.DOWNLOADS else target
        if (effectiveTarget == DownloadTarget.INSTALL && row.unsupportedOnHu) return
        if (!isNetworkAvailable()) {
            _actionState.value = StoreActionState.Error(appId, StoreErrors.NETWORK_UNAVAILABLE)
            return
        }
        if (effectiveTarget == DownloadTarget.DOWNLOADS) {
            if (!DownloadsSaver.hasWritePermission(context)) {
                _actionState.value = StoreActionState.Error(appId, StoreErrors.DOWNLOADS_PERMISSION)
                return
            }
        }
        downloadInProgress = true
        _cardFileActionState.value = CardFileActionState.Idle
        _actionState.value = StoreActionState.Downloading(appId, target = effectiveTarget)
        val channel = row.remotesChannel
        val destination = apkDestinationFile(row.entry.id, release)
        try {
            withContext(Dispatchers.IO) {
                pruneApkCache()
                val progress = ProgressThrottle()
                cloud.downloadToFile(
                    diskPath = YandexDiskPath.appApkPath(channel, row.entry.id, release.apkFileName),
                    destination = destination,
                    onProgress = { downloaded, total ->
                        val totalBytes = total ?: release.apkSizeBytes
                        if (isActive && progress.shouldEmit(downloaded, totalBytes)) {
                            _actionState.value = StoreActionState.Downloading(
                                appId = appId,
                                downloadedBytes = downloaded,
                                totalBytes = totalBytes,
                                target = effectiveTarget,
                            )
                        }
                    },
                )
            }
            _actionState.value = StoreActionState.Verifying(appId, effectiveTarget)
            val apkSigner = withContext(Dispatchers.IO) {
                verifyDownloadedApk(
                    destination,
                    row.entry,
                    release,
                    checkInstalledSigner = effectiveTarget == DownloadTarget.INSTALL,
                )
            }
            val withSize = release.copy(
                apkSizeBytes = release.apkSizeBytes
                    ?: destination.length().takeIf { it > 0L },
            )
            if (effectiveTarget == DownloadTarget.DOWNLOADS) {
                val saved = withContext(Dispatchers.IO) {
                    try {
                        saveApkToDownloads(row.entry, withSize, destination)
                    } finally {
                        destination.delete()
                    }
                }
                _actionState.value = StoreActionState.SavedToDownloads(
                    appId = appId,
                    downloadsPath = saved.absolutePath,
                    release = withSize,
                    entry = row.entry,
                )
            } else {
                val ready = StoreActionState.ReadyToInstall(
                    appId = appId,
                    apkFile = destination,
                    release = withSize,
                    entry = row.entry,
                    apkSigner = apkSigner,
                )
                lastPrepared = ready
                _actionState.value = ready
            }
        } catch (error: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) {
                clearPartialDownloads(row.entry.id, release)
            }
            _actionState.value = StoreActionState.Idle
            throw error
        } catch (error: Exception) {
            withContext(NonCancellable + Dispatchers.IO) {
                clearPartialDownloads(row.entry.id, release)
            }
            _actionState.value = StoreActionState.Error(
                appId,
                errorText(error, StoreErrorContext.DOWNLOAD),
            )
        } finally {
            downloadInProgress = false
        }
    }

    /**
     * Downloads one catalog card file into public Downloads.
     * Does not touch a prepared [StoreActionState.ReadyToInstall] APK.
     */
    suspend fun downloadCardFile(appId: String, fileName: String) {
        if (downloadInProgress || cardFileDownloadInProgress) return
        val row = lastRows.firstOrNull { it.entry.id == appId } ?: return
        if (!row.entry.hasDownloadFiles) return
        val known = row.entry.downloads?.files?.any { it.name == fileName } == true
        if (!known) return
        if (!isNetworkAvailable()) {
            _cardFileActionState.value = CardFileActionState.Error(
                appId = appId,
                fileName = fileName,
                message = StoreErrors.NETWORK_UNAVAILABLE,
            )
            return
        }
        if (!DownloadsSaver.hasWritePermission(context)) {
            _cardFileActionState.value = CardFileActionState.Error(
                appId = appId,
                fileName = fileName,
                message = StoreErrors.DOWNLOADS_PERMISSION,
            )
            return
        }
        cardFileDownloadInProgress = true
        _cardFileActionState.value = CardFileActionState.Downloading(appId, fileName)
        try {
            val result = withContext(Dispatchers.IO) {
                downloadOneCardFile(row.entry, appId, fileName)
            }
            val failure = result.failed.firstOrNull()
            _cardFileActionState.value = if (failure != null && result.readyCount == 0) {
                CardFileActionState.Error(
                    appId = appId,
                    fileName = failure.name,
                    message = failure.error,
                )
            } else {
                CardFileActionState.Saved(appId = appId, fileName = fileName, files = result)
            }
        } catch (error: CancellationException) {
            _cardFileActionState.value = CardFileActionState.Idle
            throw error
        } catch (error: Exception) {
            _cardFileActionState.value = CardFileActionState.Error(
                appId = appId,
                fileName = fileName,
                message = errorText(error, StoreErrorContext.DOWNLOAD),
            )
        } finally {
            cardFileDownloadInProgress = false
        }
    }

    fun cancelDownload() {
        if (_actionState.value is StoreActionState.Downloading) {
            _actionState.value = StoreActionState.Idle
        }
        if (_cardFileActionState.value is CardFileActionState.Downloading) {
            _cardFileActionState.value = CardFileActionState.Idle
        }
    }

    fun reportActionError(appId: String?, message: String) {
        _actionState.value = StoreActionState.Error(appId, message)
    }

    fun reportCardFileError(appId: String, fileName: String?, message: String) {
        _cardFileActionState.value = CardFileActionState.Error(appId, fileName, message)
    }

    /** Clears one-shot results (errors, "saved to Downloads"); keeps a prepared install. */
    fun dismissActionResult() {
        val state = _actionState.value
        if (state is StoreActionState.Error ||
            state is StoreActionState.SavedToDownloads ||
            state is StoreActionState.InstalledAfterCompile
        ) {
            _actionState.value = StoreActionState.Idle
        }
        if (state is StoreActionState.QuietInstallFailed) {
            _actionState.value = StoreActionState.ReadyToInstall(
                appId = state.appId,
                apkFile = state.apkFile,
                release = state.release,
                entry = state.entry,
                apkSigner = state.apkSigner,
            )
        }
        val card = _cardFileActionState.value
        if (card is CardFileActionState.Error || card is CardFileActionState.Saved) {
            _cardFileActionState.value = CardFileActionState.Idle
        }
    }

    fun preparedInstall(): StoreActionState.ReadyToInstall? {
        val ready = _actionState.value as? StoreActionState.ReadyToInstall
        if (ready != null) return ready
        val asking = _actionState.value as? StoreActionState.AskCompileAfterInstall
        if (asking != null) {
            return StoreActionState.ReadyToInstall(
                appId = asking.appId,
                apkFile = asking.apkFile,
                release = asking.release,
                entry = asking.entry,
                apkSigner = asking.apkSigner,
            )
        }
        val failed = _actionState.value as? StoreActionState.QuietInstallFailed
        if (failed != null) {
            return StoreActionState.ReadyToInstall(
                appId = failed.appId,
                apkFile = failed.apkFile,
                release = failed.release,
                entry = failed.entry,
                apkSigner = failed.apkSigner,
            )
        }
        val checking = _actionState.value as? StoreActionState.CheckingAdb ?: return lastPrepared
        return lastPrepared?.takeIf { it.appId == checking.appId }
    }

    fun markCheckingAdb() {
        val state = preparedInstall() ?: return
        lastPrepared = state
        _actionState.value = StoreActionState.CheckingAdb(state.appId)
    }

    fun restoreReadyToInstall() {
        val checking = _actionState.value as? StoreActionState.CheckingAdb ?: return
        val prepared = lastPrepared ?: return
        if (prepared.appId == checking.appId) {
            _actionState.value = prepared
        }
    }

    fun promptCompileAfterInstall() {
        val state = preparedInstall() ?: lastPrepared ?: return
        lastPrepared = state
        _actionState.value = StoreActionState.AskCompileAfterInstall(
            appId = state.appId,
            apkFile = state.apkFile,
            release = state.release,
            entry = state.entry,
            apkSigner = state.apkSigner,
        )
    }

    fun dismissCompilePrompt() {
        val asking = _actionState.value as? StoreActionState.AskCompileAfterInstall ?: return
        _actionState.value = StoreActionState.ReadyToInstall(
            appId = asking.appId,
            apkFile = asking.apkFile,
            release = asking.release,
            entry = asking.entry,
            apkSigner = asking.apkSigner,
        )
    }

    fun quietInstallInProgress(): Boolean = when (_actionState.value) {
        is StoreActionState.CheckingAdb,
        is StoreActionState.AskCompileAfterInstall,
        is StoreActionState.QuietInstalling,
        is StoreActionState.CompilingAfterInstall,
        -> true
        else -> false
    }

    fun isAdbQuietlyAvailable(): Boolean = StoreAdbAvailability.isQuietlyAvailable(context)

    fun apkBytes(file: File): Long = if (file.isFile) file.length() else 0L

    fun installedVersionCode(packageName: String): Long? =
        installedInfo(packageName)?.versionCode

    fun installPreparedApk() {
        val state = preparedInstall() ?: return
        lastPrepared = state
        if (!validatePrepared(state)) return
        try {
            ApkInstaller.install(context, state.apkFile)
            _actionState.value = state
        } catch (error: ActivityNotFoundException) {
            _actionState.value = StoreActionState.Error(state.appId, StoreErrors.NO_ACTIVITY)
        } catch (error: Exception) {
            _actionState.value = StoreActionState.Error(
                state.appId,
                errorText(error, StoreErrorContext.INSTALL),
            )
        }
    }

    fun beginQuietInstall(): StoreActionState.ReadyToInstall? {
        val state = preparedInstall() ?: return null
        lastPrepared = state
        if (!validatePrepared(state)) return null
        _actionState.value = StoreActionState.QuietInstalling(state.appId)
        return state
    }

    fun runQuietInstall(apkFile: File) {
        StoreAdbPmInstaller.install(context, apkFile)
    }

    fun markCompilingAfterInstall(appId: String, packageName: String) {
        _actionState.value = StoreActionState.CompilingAfterInstall(appId, packageName)
    }

    fun markInstalledAfterCompile(
        appId: String,
        packageName: String,
        compiled: Boolean,
        compileError: String? = null,
    ) {
        lastPrepared?.apkFile?.delete()
        lastPrepared = null
        refreshInstalledStatuses()
        _actionState.value = StoreActionState.InstalledAfterCompile(
            appId = appId,
            packageName = packageName,
            compiled = compiled,
            compileError = compileError,
        )
    }

    fun failQuietInstall(reason: String) {
        val prepared = lastPrepared ?: preparedInstall()
        if (prepared == null) {
            _actionState.value = StoreActionState.Error(null, StoreErrors.QUIET_INSTALL_FAILED)
            return
        }
        lastPrepared = prepared
        _actionState.value = StoreActionState.QuietInstallFailed(
            appId = prepared.appId,
            apkFile = prepared.apkFile,
            release = prepared.release,
            entry = prepared.entry,
            apkSigner = prepared.apkSigner,
            reason = reason.ifBlank { StoreErrors.QUIET_INSTALL_FAILED },
        )
    }

    fun dismissInstalledResult() {
        if (_actionState.value is StoreActionState.InstalledAfterCompile) {
            _actionState.value = StoreActionState.Idle
        }
    }

    private fun validatePrepared(state: StoreActionState.ReadyToInstall): Boolean {
        if (state.entry.isPhoneDistribution) {
            _actionState.value = StoreActionState.Error(
                state.appId,
                StoreErrors.PHONE_APK_NOT_FOR_HU,
            )
            return false
        }
        if (!state.apkFile.isFile) {
            _actionState.value = StoreActionState.Error(state.appId, StoreErrors.APK_MISSING)
            return false
        }
        // Main thread: reuse the signer read during verification (reading it verifies the whole APK).
        // The installed package may have changed since then.
        val installed = ApkVerifier.installedSigner(context, state.entry.packageName)
        if (installed != null && state.apkSigner?.sharesLineageWith(installed) == false) {
            _actionState.value = StoreActionState.Error(state.appId, StoreErrors.CERT_CONFLICTS_INSTALLED)
            return false
        }
        return true
    }

    /**
     * Loads `changelog.<lang>.txt` for [appId] when the detail card opens.
     * Prefers the Store UI language, then the other language.
     */
    suspend fun loadAppChangelog(appId: String) {
        val row = lastRows.firstOrNull { it.entry.id == appId } ?: return
        val current = _appChangelogs.value[appId]
        if (current != null && current !is AppChangelogState.Idle) return
        val selectedChannel = _channel.value
        setChangelog(appId, AppChangelogState.Loading)
        val preferred = storeUiLang()
        val order = if (preferred == "en") listOf("en", "ru") else listOf("ru", "en")
        val channels = if (selectedChannel == UpdateChannel.RELEASE) {
            listOf(UpdateChannel.RELEASE)
        } else {
            listOf(selectedChannel, UpdateChannel.RELEASE)
        }
        var finished = false
        try {
            var lastError: Exception? = null
            for (channel in channels) {
                for (lang in order) {
                    val logical = row.entry.resolveChangelogLogicalPath(lang)
                    val path = YandexDiskPath.physicalPath(channel, logical)
                    val text = try {
                        withContext(Dispatchers.IO) { cloud.fetchText(path).trim() }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        lastError = error
                        null
                    }
                    if (!text.isNullOrBlank()) {
                        if (_channel.value == selectedChannel) {
                            setChangelog(appId, AppChangelogState.Ready(text = text, lang = lang))
                        }
                        finished = true
                        return
                    }
                }
            }
            if (_channel.value == selectedChannel) {
                // A missing file is the normal case; only a network failure is an error.
                val state = if (lastError != null && !isNetworkAvailable()) {
                    AppChangelogState.Error(StoreErrors.NETWORK_UNAVAILABLE)
                } else {
                    AppChangelogState.Absent
                }
                setChangelog(appId, state)
            }
            finished = true
        } finally {
            if (!finished && _appChangelogs.value[appId] is AppChangelogState.Loading) {
                _appChangelogs.value = _appChangelogs.value - appId
            }
        }
    }

    private fun setChangelog(appId: String, state: AppChangelogState) {
        _appChangelogs.value = _appChangelogs.value + (appId to state)
    }

    fun clearAppChangelog(appId: String) {
        _appChangelogs.value = _appChangelogs.value - appId
    }

    /** Browser URL for the current remote APK (QR on phone-distribution cards). */
    fun phoneApkBrowseUrl(row: StoreAppRow): String? {
        if (!row.entry.isPhoneDistribution) return null
        val release = row.remote ?: return null
        return StorePublicShareUrl.apkBrowseUrl(
            yandexPublicKey = BuildConfig.STORE_PUBLIC_KEY,
            mailRuPublicUrl = BuildConfig.STORE_MAILRU_PUBLIC_URL,
            cloudSource = _cloudSource.value,
            channel = row.remotesChannel,
            appId = row.entry.id,
            apkFileName = release.apkFileName,
        )
    }

    /**
     * Opens an installed catalog app. Prefers DCL Binder `launchApp(mode=app_area)` when
     * `ras.dashing.tbox.launcher` is installed and looks alive; otherwise ordinary
     * [android.content.Context.startActivity] (same fallback when DCL is dead / forbidden).
     */
    fun openInstalledApp(packageName: String): Boolean =
        StoreDclAppLauncher.open(context, packageName)

    /** Opens the system uninstall dialog. False if refused (e.g. Store itself). */
    fun uninstallApp(packageName: String): Boolean =
        runCatching { ApkUninstaller.uninstall(context, packageName) }.getOrDefault(false)

    fun canInstallPackages(): Boolean = InstallPermissionHelper.canInstallPackages(context)

    fun refreshInstalledStatuses() {
        val ready = _listState.value as? StoreListState.Ready ?: return
        val updated = ready.rows.map { row ->
            if (row.entry.isPhoneDistribution) {
                row.copy(installed = null)
            } else {
                row.copy(installed = installedInfo(row.entry.packageName))
            }
        }
        lastRows = updated
        _listState.value = ready.copy(rows = updated)
        val action = _actionState.value
        if (action is StoreActionState.QuietInstalling ||
            action is StoreActionState.CompilingAfterInstall ||
            action is StoreActionState.InstalledAfterCompile ||
            action is StoreActionState.CheckingAdb ||
            action is StoreActionState.AskCompileAfterInstall ||
            action is StoreActionState.QuietInstallFailed
        ) {
            return
        }
        val prepared = action as? StoreActionState.ReadyToInstall ?: return
        val installed = updated.firstOrNull { it.entry.id == prepared.appId }?.installed ?: return
        if (installed.versionCode >= prepared.release.versionCode) {
            // Installed from the system dialog: the cached APK is no longer needed.
            prepared.apkFile.delete()
            lastPrepared = null
            _actionState.value = StoreActionState.Idle
        }
    }

    private fun loadReleasesWithFallback(
        channel: UpdateChannel,
        entry: StoreCatalogEntry,
    ): Pair<List<AppReleaseInfo>, UpdateChannel> {
        val channels = if (channel == UpdateChannel.RELEASE) {
            listOf(UpdateChannel.RELEASE)
        } else {
            listOf(channel, UpdateChannel.RELEASE)
        }
        var lastError: Exception? = null
        for (candidate in channels) {
            try {
                return loadReleases(candidate, entry) to candidate
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastError ?: IOException(StoreErrors.APP_INFO_EMPTY)
    }

    private fun loadReleases(
        channel: UpdateChannel,
        entry: StoreCatalogEntry,
    ): List<AppReleaseInfo> {
        val path = YandexDiskPath.physicalPath(channel, entry.resolveManifestLogicalPath())
        val json = cloud.fetchText(path)
        val manifest = try {
            AppReleaseManifest.parse(json)
        } catch (error: Exception) {
            throw IOException(StoreErrors.APP_INFO_PARSE, error)
        }
        if (manifest.releases.isEmpty()) {
            throw IOException(StoreErrors.APP_INFO_EMPTY)
        }
        return manifest.releases.map { release ->
            if (release.apkSizeBytes != null && release.apkSizeBytes > 0L) return@map release
            val apkPath = YandexDiskPath.appApkPath(channel, entry.id, release.apkFileName)
            val size = runCatching {
                cloud.fetchPublicResourceSize(apkPath)
            }.getOrNull()
            if (size != null) release.copy(apkSizeBytes = size) else release
        }
    }

    private fun downloadsDisplayName(entry: StoreCatalogEntry, release: AppReleaseInfo): String =
        buildString {
            append(entry.id)
            if (release.versionName.isNotBlank()) {
                append('-')
                append(release.versionName.replace(Regex("""[^\w.\-]+"""), "_"))
            }
            append(".apk")
        }

    private suspend fun saveApkToDownloads(
        entry: StoreCatalogEntry,
        release: AppReleaseInfo,
        cacheFile: File,
    ): File = DownloadsSaver.save(
        context,
        cacheFile,
        downloadsDisplayName(entry, release),
    )

    private suspend fun downloadOneCardFile(
        entry: StoreCatalogEntry,
        appId: String,
        fileName: String,
    ): CardFilesResult {
        val downloader = CardFilesDownloader(
            cacheDir = File(context.cacheDir, "store/files"),
            download = { diskPath, dest, onProgress ->
                cloud.downloadToFile(diskPath, dest, onProgress)
            },
            publish = { source, folder, name ->
                DownloadsSaver.saveFile(context, source, folder, name)
            },
            existing = { folder, name -> DownloadsSaver.existingFile(folder, name) },
        )
        val throttle = ProgressThrottle()
        // Card attachments are release-only (same as catalog icon / description).
        return downloader.saveOne(entry, fileName) { fileProgress, downloaded, total ->
            if (downloaded == 0L || throttle.shouldEmit(downloaded, total)) {
                _cardFileActionState.value = CardFileActionState.Downloading(
                    appId = appId,
                    fileName = fileProgress.name,
                    downloadedBytes = downloaded,
                    totalBytes = total,
                )
            }
        }
    }

    /**
     * Size, SHA-256, package name and the catalog certificate pin. With [checkInstalledSigner]
     * (APK for this device) also refuses a key the system installer would reject as an update
     * of the installed package. Returns the APK signer when it had to be read.
     */
    private fun verifyDownloadedApk(
        file: File,
        entry: StoreCatalogEntry,
        release: AppReleaseInfo,
        checkInstalledSigner: Boolean = false,
    ): ApkSigner? {
        if (!file.exists() || file.length() <= 0L) {
            throw IOException(StoreErrors.APK_MISSING)
        }
        if (!ApkVerifier.verifySha256(file, release.sha256)) {
            rejectApk(file, StoreErrors.CHECKSUM_MISMATCH)
        }
        if (!ApkVerifier.verifyPackageName(context, file, entry.packageName)) {
            rejectApk(file, StoreErrors.PACKAGE_MISMATCH)
        }
        val pinned = entry.signingCertSha256.isNotEmpty()
        val installed = if (checkInstalledSigner) {
            ApkVerifier.installedSigner(context, entry.packageName)
        } else {
            null
        }
        if (!pinned && installed == null) return null
        val signer = ApkVerifier.apkSigner(context, file)
            ?: rejectApk(file, StoreErrors.CERT_UNREADABLE)
        if (pinned && entry.signingCertSha256.none { it.equals(signer.current, ignoreCase = true) }) {
            rejectApk(file, StoreErrors.CERT_MISMATCH)
        }
        if (installed != null && !signer.sharesLineageWith(installed)) {
            rejectApk(file, StoreErrors.CERT_CONFLICTS_INSTALLED)
        }
        return signer
    }

    private fun rejectApk(file: File, error: String): Nothing {
        file.delete()
        throw IOException(error)
    }

    private fun apkCacheRoot(): File = File(context.cacheDir, "store/apk")

    private fun apkDestinationFile(appId: String, release: AppReleaseInfo): File {
        val dir = File(apkCacheRoot(), appId)
        dir.mkdirs()
        return File(dir, release.apkFileName)
    }

    /**
     * Only one download runs at a time and a new one replaces the prepared APK,
     * so older cached APKs (and the pre-0.1.2 `store/<appId>` layout) are dropped.
     */
    private fun pruneApkCache() {
        apkCacheRoot().deleteRecursively()
        File(context.cacheDir, "store").listFiles()?.forEach { child ->
            if (child.isDirectory && child.name != "icons" && child.name != "apk") {
                child.deleteRecursively()
            }
        }
    }

    private fun clearPartialDownloads(appId: String, release: AppReleaseInfo) {
        val file = apkDestinationFile(appId, release)
        file.delete()
        File(file.parentFile, "${file.name}.part").delete()
    }

    private fun installedInfo(packageName: String): InstalledAppInfo? {
        if (packageName.isBlank()) return null
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledAppInfo(
                versionName = info.versionName.orEmpty(),
                versionCode = code,
            )
        }.getOrNull()
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun errorText(
        error: Throwable,
        context: StoreErrorContext = StoreErrorContext.GENERIC,
    ): String {
        val key = StoreUserError.keyOf(error, context)
        Log.w(TAG, "store user error key=$key context=$context: ${error.message}", error)
        return key
    }

    private companion object {
        const val TAG = "StoreRepository"
    }
}

/** Limits progress updates to whole-percent steps (or 256 KiB when size is unknown). */
internal class ProgressThrottle {
    private var lastPercent = -1
    private var lastBytes = -1L

    fun shouldEmit(downloaded: Long, total: Long?): Boolean {
        if (total != null && total > 0L) {
            val percent = ((downloaded * 100L) / total).toInt()
            if (percent == lastPercent) return false
            lastPercent = percent
            return true
        }
        if (lastBytes >= 0L && downloaded - lastBytes < UNKNOWN_SIZE_STEP) return false
        lastBytes = downloaded
        return true
    }

    private companion object {
        const val UNKNOWN_SIZE_STEP = 256L * 1024L
    }
}
