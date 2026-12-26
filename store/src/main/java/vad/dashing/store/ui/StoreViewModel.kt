package vad.dashing.store.ui

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicBoolean
import vad.dashing.store.DownloadTarget
import vad.dashing.store.HuKind
import vad.dashing.store.StoreAppRow
import vad.dashing.store.StoreIconLoader
import vad.dashing.store.StoreListState
import vad.dashing.store.StoreRepository
import vad.dashing.store.StoreActionState
import vad.dashing.store.dexopt.CompileState
import vad.dashing.store.dexopt.StoreAdbAvailability
import vad.dashing.store.dexopt.StoreAppCompiler
import vad.dashing.store.install.CompilePromptAnswer
import vad.dashing.store.install.CompilePromptDecision
import vad.dashing.store.install.InstallTapDecision
import vad.dashing.store.install.StoreAdbPmInstaller
import vad.dashing.store.install.StoreInstallPolicy
import vad.dashing.store.grant.StoreGrantErrors
import vad.dashing.store.grant.StoreGrantPermissions
import vad.dashing.store.grant.StoreGrantState
import vad.dashing.store.grant.StorePermissionGranter
import vad.dashing.store.disk.ApkLanguage
import vad.dashing.store.disk.CloudSource
import vad.dashing.store.disk.UpdateChannel

class StoreViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = StoreRepository(application)
    private val iconLoader = StoreIconLoader(application, repository.cloud())
    private val compiler = StoreAppCompiler(application)
    private val granter = StorePermissionGranter(application)

    val listState = repository.listState
    val actionState = repository.actionState
    val cardFileActionState = repository.cardFileActionState
    val channel = repository.channel
    val cloudSource = repository.cloudSource
    val apkLanguage = repository.apkLanguage
    val appChangelogs = repository.appChangelogs
    val hu = repository.hu
    val compileStates = compiler.states

    private val _grantAdbAvailable = MutableStateFlow(false)
    val grantAdbAvailable: StateFlow<Boolean> = _grantAdbAvailable.asStateFlow()

    private val _grantState = MutableStateFlow<StoreGrantState>(StoreGrantState.Idle)
    val grantState: StateFlow<StoreGrantState> = _grantState.asStateFlow()

    /** Not a head unit (phone, tablet, emulator): Downloads is the main action. */
    val isHeadUnit: Boolean get() = hu != HuKind.UNKNOWN

    private val _selectedAppId = MutableStateFlow<String?>(null)
    val selectedAppId: StateFlow<String?> = _selectedAppId.asStateFlow()

    private val _selectedSectionId = MutableStateFlow<String?>(null)
    val selectedSectionId: StateFlow<String?> = _selectedSectionId.asStateFlow()

    private val _page = MutableStateFlow(0)
    val page: StateFlow<Int> = _page.asStateFlow()

    private val _icons = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val icons: StateFlow<Map<String, Bitmap>> = _icons.asStateFlow()

    private var refreshJob: Job? = null
    private var downloadJob: Job? = null
    private var cardFileJob: Job? = null
    private var iconsJob: Job? = null
    private val changelogJobs = mutableMapOf<String, Job>()
    private var compileJob: Job? = null
    private var installJob: Job? = null
    private var grantJob: Job? = null
    private var grantAdbJob: Job? = null
    private val grantCancelled = AtomicBoolean(false)

    private val _hideInstallProgress = MutableStateFlow(false)
    val hideInstallProgress: StateFlow<Boolean> = _hideInstallProgress.asStateFlow()

    init {
        viewModelScope.launch {
            listState.collect { state ->
                val ready = state as? StoreListState.Ready ?: return@collect
                val view = buildCatalogView(
                    rows = ready.rows,
                    sections = ready.sections,
                    selectedSectionId = _selectedSectionId.value,
                    page = _page.value,
                    lang = repository.storeUiLang(),
                )
                if (view.selectedSectionId != _selectedSectionId.value) {
                    _selectedSectionId.value = view.selectedSectionId
                }
                if (view.page != _page.value) {
                    _page.value = view.page
                }
            }
        }
        refresh()
    }

    fun refresh() {
        val previous = refreshJob
        iconsJob?.cancel()
        refreshJob = viewModelScope.launch {
            previous?.cancelAndJoin()
            repository.refreshCatalog()
            prefetchIcons()
        }
    }

    fun selectSection(id: String?) {
        _selectedSectionId.value = id
        _page.value = 0
    }

    fun setPage(page: Int) {
        _page.value = page.coerceAtLeast(0)
    }

    fun setChannel(channel: UpdateChannel) {
        if (channel == this.channel.value) return
        cancelDownload()
        repository.setChannel(channel)
        _selectedSectionId.value = null
        _page.value = 0
        resetIcons()
        refresh()
    }

    fun setCloudSource(source: CloudSource) {
        if (source == cloudSource.value) return
        cancelDownload()
        repository.setCloudSource(source)
        _selectedSectionId.value = null
        _page.value = 0
        resetIcons()
        refresh()
    }

    fun setApkLanguage(language: ApkLanguage) {
        repository.setApkLanguage(language)
    }

    fun setAppApkFlavor(appId: String, flavor: String) {
        repository.setAppApkFlavor(appId, flavor)
    }

    fun selectApp(appId: String?) {
        _selectedAppId.value = appId
        repository.dismissActionResult()
    }

    /** Called by the detail screen while its changelog is still [vad.dashing.store.disk.AppChangelogState.Idle]. */
    fun loadChangelog(appId: String) {
        if (changelogJobs[appId]?.isActive == true) return
        changelogJobs[appId] = viewModelScope.launch {
            try {
                repository.loadAppChangelog(appId)
            } finally {
                changelogJobs.remove(appId)
            }
        }
    }

    /** Re-run when the detail card opens or the installed version changes. */
    fun checkCompileStatus(packageName: String) {
        if (!isHeadUnit || packageName.isBlank()) return
        viewModelScope.launch { compiler.check(packageName) }
    }

    fun compile(packageName: String) {
        if (!isHeadUnit || compileJob?.isActive == true) return
        compileJob = viewModelScope.launch { compiler.compile(packageName) }
    }

    /**
     * Quiet ADB check for the grant button: same rule as the install-compile prompt.
     * Timeout or a missing authorization hides the button; install is not blocked.
     */
    fun refreshGrantAdbAvailability() {
        grantAdbJob?.cancel()
        grantAdbJob = viewModelScope.launch {
            val available = checkAdbForInstallPrompt()
            _grantAdbAvailable.value = available
        }
    }

    fun grantPreparedPermissions(row: StoreAppRow) {
        if (!isHeadUnit || grantJob?.isActive == true) return
        val installed = row.installed != null
        if (!StoreGrantPermissions.shouldShowButton(
                isHeadUnit = isHeadUnit,
                phoneDistribution = row.entry.isPhoneDistribution,
                installed = installed,
                grantPermissions = row.entry.grantPermissions,
                adbQuietlyAvailable = _grantAdbAvailable.value,
                sdkInt = android.os.Build.VERSION.SDK_INT,
            )
        ) {
            return
        }
        grantCancelled.set(false)
        grantJob = viewModelScope.launch {
            _grantState.value = StoreGrantState.Running(row.entry.id)
            val deadlineMs = System.currentTimeMillis() + StorePermissionGranter.GRANT_TIMEOUT_MS
            val outcome = try {
                withContext(Dispatchers.IO) {
                    granter.grant(
                        packageName = row.entry.packageName,
                        entries = row.entry.grantPermissions,
                        installed = installed,
                        sdkInt = android.os.Build.VERSION.SDK_INT,
                        cancelled = { grantCancelled.get() },
                        deadlineMs = deadlineMs,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                StoreGrantState.Failed(row.entry.id, StoreGrantErrors.GENERIC)
            }
            _grantState.value = when (outcome) {
                is StoreGrantState.Done -> outcome.copy(appId = row.entry.id)
                is StoreGrantState.Partial -> outcome.copy(appId = row.entry.id)
                is StoreGrantState.Failed -> outcome.copy(appId = row.entry.id)
                is StoreGrantState.Running -> StoreGrantState.Running(row.entry.id)
                StoreGrantState.Idle -> StoreGrantState.Idle
            }
            refreshGrantAdbAvailability()
        }
    }

    fun cancelGrant() {
        if (_grantState.value !is StoreGrantState.Running) return
        grantCancelled.set(true)
    }

    fun dismissGrantResult() {
        if (_grantState.value is StoreGrantState.Running) return
        _grantState.value = StoreGrantState.Idle
    }

    fun download(appId: String, target: DownloadTarget = DownloadTarget.INSTALL) {
        if (repository.quietInstallInProgress()) return
        val previous = downloadJob
        val previousFile = cardFileJob
        downloadJob = viewModelScope.launch {
            previousFile?.cancelAndJoin()
            previous?.cancelAndJoin()
            repository.downloadAndVerify(appId, target)
        }
    }

    fun downloadCardFile(appId: String, fileName: String) {
        val previous = cardFileJob
        val previousApk = downloadJob
        cardFileJob = viewModelScope.launch {
            previousApk?.cancelAndJoin()
            previous?.cancelAndJoin()
            repository.downloadCardFile(appId, fileName)
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel(CancellationException("Canceled by user"))
        cardFileJob?.cancel(CancellationException("Canceled by user"))
        repository.cancelDownload()
    }

    fun reportError(appId: String?, message: String) {
        repository.reportActionError(appId, message)
    }

    fun reportCardFileError(appId: String, fileName: String?, message: String) {
        repository.reportCardFileError(appId, fileName, message)
    }

    fun dismissActionResult() {
        repository.dismissActionResult()
    }

    fun install() {
        if (installJob?.isActive == true) return
        installJob = viewModelScope.launch {
            val prepared = repository.preparedInstall() ?: return@launch
            _hideInstallProgress.value = false
            if (!isHeadUnit || compiler.isCompiling) {
                repository.installPreparedApk()
                return@launch
            }
            repository.markCheckingAdb()
            val available = checkAdbForInstallPrompt()
            val decision = StoreInstallPolicy.onInstallTap(
                adbAvailable = available,
                isHeadUnit = isHeadUnit,
                isSelfUpdate = prepared.entry.packageName == getApplication<Application>().packageName,
                apkBytes = repository.apkBytes(prepared.apkFile),
                compileBusy = compiler.isCompiling,
            )
            when (decision) {
                InstallTapDecision.SYSTEM_INSTALL -> {
                    repository.restoreReadyToInstall()
                    repository.installPreparedApk()
                }
                InstallTapDecision.ASK_COMPILE_AFTER_INSTALL -> repository.promptCompileAfterInstall()
            }
        }
    }

    fun cancelAdbCheck() {
        if (repository.actionState.value !is StoreActionState.CheckingAdb) return
        installJob?.cancel(CancellationException("ADB check canceled"))
        installJob = viewModelScope.launch {
            repository.restoreReadyToInstall()
            repository.installPreparedApk()
        }
    }

    fun continueInstallInBackground() {
        _hideInstallProgress.value = true
    }

    fun installWithSystemInstaller() {
        repository.installPreparedApk()
    }

    /**
     * Install prompt only: existing quiet check (authorized key + port 5555).
     * Does not open an ADB session, so «Разрешить отладку» is not shown.
     * Timeout or a missing authorization means ADB is unavailable.
     */
    private suspend fun checkAdbForInstallPrompt(): Boolean =
        try {
            withTimeout(StoreAdbAvailability.CHECK_TIMEOUT_MS) {
                withContext(Dispatchers.IO) { repository.isAdbQuietlyAvailable() }
            }
        } catch (_: TimeoutCancellationException) {
            false
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }

    fun answerCompilePrompt(compileAfterInstall: Boolean) {
        if (installJob?.isActive == true) return
        val answer = if (compileAfterInstall) CompilePromptAnswer.YES else CompilePromptAnswer.NO
        when (StoreInstallPolicy.onCompilePrompt(answer)) {
            CompilePromptDecision.SYSTEM_INSTALL -> repository.installPreparedApk()
            CompilePromptDecision.QUIET_INSTALL_THEN_COMPILE -> quietInstallThenCompile()
        }
    }

    fun dismissCompilePrompt() {
        repository.dismissCompilePrompt()
    }

    fun dismissInstalledResult() {
        repository.dismissInstalledResult()
    }

    private fun quietInstallThenCompile() {
        installJob = viewModelScope.launch {
            val prepared = repository.beginQuietInstall() ?: return@launch
            _hideInstallProgress.value = false
            try {
                withTimeout(StoreAdbPmInstaller.INSTALL_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) { repository.runQuietInstall(prepared.apkFile) }
                }
            } catch (error: TimeoutCancellationException) {
                Log.w(TAG, "quiet install timed out", error)
                val installed = repository.installedVersionCode(prepared.entry.packageName)
                if (installed == null || installed < prepared.release.versionCode) {
                    repository.failQuietInstall("pm install timed out")
                    return@launch
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "quiet install failed: ${error.message}", error)
                val installed = repository.installedVersionCode(prepared.entry.packageName)
                if (installed != null && installed >= prepared.release.versionCode) {
                    Log.w(TAG, "package already at ${prepared.release.versionCode}; continuing to compile")
                } else {
                    repository.failQuietInstall(error.message ?: "")
                    return@launch
                }
            }
            val packageName = prepared.entry.packageName
            repository.markCompilingAfterInstall(prepared.appId, packageName)
            val compileState = compiler.compile(packageName)
            val compiled = compileState is CompileState.Compiled
            val compileError = (compileState as? CompileState.Failed)?.message
            repository.markInstalledAfterCompile(
                appId = prepared.appId,
                packageName = packageName,
                compiled = compiled,
                compileError = compileError,
            )
            _hideInstallProgress.value = false
        }
    }

    private companion object {
        const val TAG = "StoreViewModel"
    }

    fun openApp(packageName: String): Boolean = repository.openInstalledApp(packageName)

    fun uninstallApp(packageName: String): Boolean = repository.uninstallApp(packageName)

    fun phoneApkBrowseUrl(row: StoreAppRow): String? = repository.phoneApkBrowseUrl(row)

    fun canInstallPackages(): Boolean = repository.canInstallPackages()

    fun onResume() {
        repository.refreshInstalledStatuses()
    }

    private fun resetIcons() {
        iconsJob?.cancel()
        iconLoader.clearMemory()
        _icons.value = emptyMap()
    }

    private fun prefetchIcons() {
        iconsJob?.cancel()
        val ready = listState.value as? StoreListState.Ready ?: return
        iconsJob = viewModelScope.launch {
            for (row in ready.rows) {
                val entry = row.entry
                if (_icons.value.containsKey(entry.id)) continue
                val bitmap = try {
                    // Icons are release-only card assets (same as catalog description).
                    iconLoader.load(entry, UpdateChannel.RELEASE)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
                if (bitmap != null) {
                    _icons.value = _icons.value + (entry.id to bitmap)
                }
            }
        }
    }
}
