package vad.dashing.tbox

import android.app.Application
import android.content.ComponentCallbacks2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import vad.dashing.tbox.cacerts.HuCaCertsClient
import vad.dashing.tbox.dcl.DclLauncherEnvironmentSetting
import vad.dashing.tbox.dexopt.AppDexoptCompiler
import vad.dashing.tbox.huaudio.HuUsbAudioPolicyClient
import vad.dashing.tbox.hufirewall.HuAppNetworkClient
import vad.dashing.tbox.automation.AutomationHardKeyForwarder
import vad.dashing.tbox.automation.AutomationSignalCatalog
import vad.dashing.tbox.esp.HuCanMarkLog
import vad.dashing.tbox.mbcan.CanMarkSink
import vad.dashing.tbox.mbcan.CanPropertyNames
import vad.dashing.tbox.mbcan.CanRuntime
import vad.dashing.tbox.mbcan.MbCanCommand
import vad.dashing.tbox.mbcan.MbCanCommandResult
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.ui.AppIconCache
import vad.dashing.tbox.ui.LaunchableAppsCatalog

class TboxApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        AppContextHolder.init(this)
        CanRuntime.logSink = { level, tag, message -> TboxRepository.addLog(level, tag, message) }
        CanRuntime.carSpeed = TripTelemetryRepository.carSpeed
        CanRuntime.appContext = { AppContextHolder.appContextOrNull }
        CanRuntime.onHeadUnitMode = { mode -> AutomationSignalCatalog.setHeadUnitMode(mode) }
        val hardKeyForwarder = AutomationHardKeyForwarder()
        CanRuntime.onHardKey = { keyCode, keyStatus -> hardKeyForwarder.onHardKey(keyCode, keyStatus) }
        CanRuntime.marks = object : CanMarkSink {
            override fun markUi(detail: String) = HuCanMarkLog.markUi(detail)
            override fun markPush(detail: String) = HuCanMarkLog.markPush(detail)
            override fun pushMarksEnabled(): Boolean = HuCanMarkLog.pushMarksEnabled()
            override fun markUiCommand(command: MbCanCommand, result: MbCanCommandResult) =
                HuCanMarkLog.markUiCommand(command, result)
            override fun markUiAudioVolume(value: Int, result: MbCanCommandResult) =
                HuCanMarkLog.markUiAudioVolume(value, result)
            override fun vehicleProp(propertyId: Int): String = HuCanMarkLog.vehicleProp(propertyId)
            override fun audioProp(propertyId: Int): String = HuCanMarkLog.audioProp(propertyId)
            override fun shouldMarkVhalPush(propertyId: Int): Boolean =
                HuCanMarkLog.shouldMarkVhalPush(propertyId)
            override fun uniqueConstNameMap(clazz: Class<*>): Map<Int, String> =
                CanPropertyNames.uniqueConstNameMap(clazz)
        }
        TouchCapturingOverlayFailClosed.install()
        // Before any Preferences DataStore open: undo silent main rollback using a fresher
        // `.bak` (esp. after TBM HU reboot flush). Must stay synchronous and ahead of
        // SettingsManager / appData flows below.
        try {
            runBlocking {
                DataStoreBackupManager.healSilentRollbackIfNeeded(filesDir)
            }
        } catch (_: Exception) {
        }
        DataStoreBackupManager.startPeriodicBackup(applicationScope)
        // Keep launchable-app pickers in sync when packages are installed/removed while
        // TBox Monitor stays alive (otherwise the in-process icon list stays stale until restart).
        LaunchableAppsCatalog.ensurePackageChangeWatcher(this)
        MainActivityForegroundTracker.register(this)
        val appDataManager = AppDataManager(this)
        val settingsManager = SettingsManager(this)
        seedAdayoExternalLaunchRedirectSettings(settingsManager)
        applicationScope.launch {
            settingsManager.headUnitCanModeFlow.collectLatest { mode ->
                UniversalCanRepository.setMode(mode)
            }
        }
        applicationScope.launch {
            combine(
                settingsManager.dclLauncherEnvironmentEnabledFlow,
                settingsManager.launchMainInStockAppWindowFlow,
                settingsManager.headUnitCanModeFlow,
            ) { dclEnabled, stockWindowEnabled, mode ->
                Triple(dclEnabled, stockWindowEnabled, mode)
            }.collectLatest { (dclEnabled, stockWindowEnabled, mode) ->
                AdayoExternalLaunchRedirect.updateSettings(
                    dclEnvironmentEnabled = dclEnabled,
                    stockWindowEnabled = stockWindowEnabled,
                    storedMode = mode,
                )
            }
        }
        applicationScope.launch {
            settingsManager.cruiseControlTypeFlow.collectLatest { type ->
                VehicleFeatureSettings.updateCruise(type)
            }
        }
        applicationScope.launch {
            settingsManager.climateControlTypeFlow.collectLatest { type ->
                VehicleFeatureSettings.updateClimate(type)
            }
        }
        applicationScope.launch {
            settingsManager.launchMainInStockAppWindowFlow.collectLatest { enabled ->
                LaunchMainInStockAppWindowSetting.update(enabled)
            }
        }
        applicationScope.launch {
            settingsManager.launchMainDclModeFlow.collectLatest { mode ->
                MainDclLaunchModeSetting.update(mode)
            }
        }
        applicationScope.launch {
            settingsManager.dclLauncherEnvironmentEnabledFlow.collectLatest { enabled ->
                DclLauncherEnvironmentSetting.update(enabled)
            }
        }
        applicationScope.launch {
            combine(
                settingsManager.huCaCertsAutoInstallFlow,
                settingsManager.headUnitCanModeFlow,
            ) { enabled, mode -> enabled && mode == HeadUnitCanMode.Android10Vhal }
                .distinctUntilChanged()
                .collectLatest { shouldInstall ->
                    if (shouldInstall) HuCaCertsClient.ensureInstalled(this@TboxApplication)
                }
        }
        applicationScope.launch {
            combine(
                settingsManager.huAppNetworkAutoOpenFlow,
                settingsManager.headUnitCanModeFlow,
            ) { enabled, mode -> enabled && mode == HeadUnitCanMode.Android10Vhal }
                .distinctUntilChanged()
                .collectLatest { shouldOpen ->
                    if (shouldOpen) HuAppNetworkClient.keepOpen(this@TboxApplication)
                }
        }
        applicationScope.launch {
            combine(
                settingsManager.huDspAutoApplyFlow,
                settingsManager.headUnitCanModeFlow,
                settingsManager.huDspModeFlow,
            ) { enabled, headUnitMode, mode -> HuDspMode.startupMode(enabled, headUnitMode, mode) }
                .distinctUntilChanged()
                .collectLatest { mode ->
                    if (mode != null) HuDspClient.applyAtStartup(this@TboxApplication, mode)
                }
        }
        applicationScope.launch {
            combine(
                settingsManager.huUsbAudioAutoApplyFlow,
                settingsManager.headUnitCanModeFlow,
            ) { enabled, headUnitMode -> enabled && headUnitMode == HeadUnitCanMode.Android10Vhal }
                .distinctUntilChanged()
                .collectLatest { enabled ->
                    if (enabled) HuUsbAudioPolicyClient.applyAtStartup(this@TboxApplication)
                }
        }
        applicationScope.launch {
            settingsManager.appDexoptAutoFlow.collectLatest { enabled ->
                if (enabled) AppDexoptCompiler.autoCompileAtStartup(this@TboxApplication)
            }
        }
        applicationScope.launch {
            try {
                DataStoreBackupManager.backupAll(this@TboxApplication)
            } catch (_: Exception) {
            }
            try {
                settingsManager.reconcileSelectedTabWithMenuLayoutIfNeeded()
            } catch (_: Exception) {
            }
            try {
                settingsManager.migrateMainScreenWallpaperFilesToFolderUrisIfNeeded()
            } catch (_: Exception) {
            }
            try {
                StartupRepositoryLoader.ensureCriticalLoaded(appDataManager)
                StartupLoadTimings.log("Timings.application_startup_data")
            } catch (_: Exception) {
                // [BackgroundService.onCreate] reloads trips; motor hours stay at default until service.
            }
        }
    }

    /**
     * Fill the A10 redirect cache before [MainActivity] starts. A timeout leaves
     * the snapshot unread so Main does not block on DataStore.
     */
    private fun seedAdayoExternalLaunchRedirectSettings(settingsManager: SettingsManager) {
        try {
            val stored = runBlocking {
                withTimeoutOrNull(AdayoExternalLaunchRedirect.SETTINGS_TIMEOUT_MS) {
                    Triple(
                        settingsManager.dclLauncherEnvironmentEnabledFlow.first(),
                        settingsManager.launchMainInStockAppWindowFlow.first(),
                        settingsManager.headUnitCanModeFlow.first(),
                    )
                }
            } ?: return
            DclLauncherEnvironmentSetting.update(stored.first)
            LaunchMainInStockAppWindowSetting.update(stored.second)
            AdayoExternalLaunchRedirect.updateSettings(
                dclEnvironmentEnabled = stored.first,
                stockWindowEnabled = stored.second,
                storedMode = stored.third,
            )
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // UI_HIDDEN is skipped: floating panels keep showing tiles after the activity hides.
        val pressure = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
        if (pressure) {
            AppIconCache.clear()
        }
    }
}
