package vad.dashing.tbox

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.view.Display
import android.view.ViewTreeObserver
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import java.io.File
import java.io.FileWriter
import androidx.core.net.toUri
import vad.dashing.tbox.ui.TboxApp
import vad.dashing.tbox.ui.AppLauncherPickerIconCacheHostEffect
import vad.dashing.tbox.update.InstallPermissionHelper
import vad.dashing.tbox.freeform.FreeformCompanionSession
import vad.dashing.tbox.freeform.FreeformLaunchHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vad.dashing.tbox.dcl.DclLauncherEnvironmentSetting
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    companion object {
        private const val TAG = "MainActivity"

        /** Survives [finish] of the display-0 instance so a launcher fallback cannot loop. */
        @Volatile
        private var lastAdayoExternalRedirectAtMs: Long = 0L
    }

    private val finishForWindowModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != MainActivityIntentHelper.ACTION_FINISH_FOR_WINDOW_MODE) return
            finish()
        }
    }

    // Контракт для стандартных разрешений (Android 10-)
    private val requestStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            onStoragePermissionsGranted()
        } else {
            onStoragePermissionsDenied()
        }
    }

    // Контракт для MANAGE_EXTERNAL_STORAGE (Android 11+)
    private val manageExternalStorageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (hasStoragePermissions()) {
            onStoragePermissionsGranted()
        } else {
            onStoragePermissionsDenied()
        }
    }

    private val installPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* permission state refreshed from UpdateTab on resume */ }

    // Переменные для хранения данных/тега, которые нужно сохранить после получения разрешений
    private var pendingSaveTag: String? = null
    private var pendingDataToSave: List<String>? = null
    private var pendingJsonBackup: String? = null
    private var pendingJsonBackupExcludeTripsAndRefuels: Boolean = false
    /** After MANAGE_EXTERNAL_STORAGE / legacy storage is granted, run this (e.g. open image picker for wallpapers). */
    private var pendingWallpaperPickerAction: (() -> Unit)? = null

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            val text = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader().readText()
                }.orEmpty()
            }.getOrElse { "" }
            if (text.isBlank()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.toast_backup_import_read_error),
                        Toast.LENGTH_LONG
                    ).show()
                }
                return@launch
            }
            val result = settingsManager.importFullBackupJson(appDataManager, text)
            withContext(Dispatchers.Main) {
                if (result.isSuccess) {
                    serviceCommand(BackgroundService.ACTION_RELOAD_TRIPS_FROM_STORE, "", "")
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.toast_backup_import_ok),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val msg = when (result.exceptionOrNull()?.message) {
                        "invalid_json" -> getString(R.string.toast_backup_import_error_invalid_json)
                        "unsupported_format" -> getString(R.string.toast_backup_import_error_format)
                        "missing_settings" -> getString(R.string.toast_backup_import_error_missing)
                        "missing_app_data" -> getString(R.string.toast_backup_import_error_missing)
                        else -> getString(
                            R.string.toast_backup_import_error,
                            result.exceptionOrNull()?.message ?: ""
                        )
                    }
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // Флаг для отслеживания состояния переключателя mock-локации
    private var isMockLocationSettingPending = false

    private lateinit var settingsManager: SettingsManager
    private lateinit var appDataManager: AppDataManager

    override fun onCreate(savedInstanceState: Bundle?) {
        MainActivityLoadTimings.reset()
        MainActivityLoadTimings.mark("main_onCreate_start")
        super.onCreate(savedInstanceState)
        MainActivityLoadTimings.mark("main_after_super")

        settingsManager = SettingsManager(this)
        appDataManager = AppDataManager(this)
        MainActivityLoadTimings.mark("main_after_managers")

        consumeFloatingDashboardTileEditIntent(intent)
        consumeThemeOpenIntent(intent)
        MainActivityLoadTimings.mark("main_after_intent")

        // DCL Main mode is applied only by MainActivityIntentHelper (widgets, boot,
        // broadcasts). Do not self-reopen via DCL launchApp — dock/launcher owns layout.
        // A10 Adayo ActivityView is independent: external starts on display 0 may
        // redirect here when the stock-window option is on and DCL environment is off.
        if (redirectExternalLaunchToAdayoStockWindow(instanceMayRedirect = savedInstanceState == null)) return

        MainActivityLoadTimings.mark("main_before_setContent")
        setContent {
            AppLauncherPickerIconCacheHostEffect(Unit)
            Surface(
                modifier = Modifier.fillMaxSize()
            ) {
                TboxApp(
                    settingsManager = settingsManager,
                    appDataManager = appDataManager,
                    onTboxRestart = { rebootTBox() },
                    onSaveToFile = { tag, dataList ->
                        saveDataToFile(tag, dataList)
                    },
                    onExportSettingsBackup = { exportSettingsAndAppDataBackup(excludeTripsAndRefuels = false) },
                    onExportSettingsBackupWithoutTrips = {
                        exportSettingsAndAppDataBackup(excludeTripsAndRefuels = true)
                    },
                    onImportSettingsBackup = {
                        importBackupLauncher.launch(arrayOf("application/json", "application/*", "*/*"))
                    },
                    onServiceCommand = { sendAction, extraName, extraValue ->
                        serviceCommand(sendAction, extraName, extraValue)
                    },
                    onMockLocationSettingChanged = { power ->
                        handleMockPowerStateChange(power)
                    },
                    onTripFinishAndStart = {
                        serviceCommand(BackgroundService.ACTION_TRIP_FINISH_AND_START, "", "")
                    },
                    onRequestWallpaperStorageAccess = { afterGranted ->
                        runWallpaperPickerWithStorageIfNeeded(afterGranted)
                    },
                    onOpenInstallPermissionSettings = { openInstallPermissionSettings() },
                )
            }
        }
        MainActivityLoadTimings.mark("main_after_setContent")
        startBackgroundService()
        MainActivityLoadTimings.mark("main_after_start_service")
        scheduleMainActivityFirstLayoutTiming()
        ContextCompat.registerReceiver(
            this,
            finishForWindowModeReceiver,
            IntentFilter(MainActivityIntentHelper.ACTION_FINISH_FOR_WINDOW_MODE),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun scheduleMainActivityFirstLayoutTiming() {
        val decor = window.decorView
        decor.viewTreeObserver.addOnGlobalLayoutListener(
            object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    decor.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    MainActivityLoadTimings.mark("main_first_global_layout")
                    MainActivityLoadTimings.log("Timings.MainActivity")
                }
            }
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeFloatingDashboardTileEditIntent(intent)
        consumeThemeOpenIntent(intent)
        redirectExternalLaunchToAdayoStockWindow(instanceMayRedirect = true)
    }

    /**
     * External starts (ADB, shortcut, other apps) bypass [MainActivityIntentHelper].
     * On A10 with the stock-window setting on and DCL environment off, hand them to
     * the Adayo launcher ActivityView. Does not call DCL `launchApp`.
     *
     * Pending tile-edit / theme requests are already on their buses for the relaunched
     * instance. A repeat launcher tap on an already-open fullscreen Main (`onNewIntent`,
     * `singleTask`) uses the same gate when the instance is still on display 0.
     */
    private fun redirectExternalLaunchToAdayoStockWindow(instanceMayRedirect: Boolean): Boolean {
        @Suppress("DEPRECATION")
        val displayId = windowManager.defaultDisplay?.displayId ?: Display.DEFAULT_DISPLAY
        if (!instanceMayRedirect || displayId != Display.DEFAULT_DISPLAY) return false
        val launcherAvailable = AdayoStockAppWindow.isAvailable(this)
        if (!launcherAvailable) return false
        // Application seeds this cache before Main starts. Do not block the UI
        // thread on DataStore. An unread CAN mode stays unset so the process
        // default Android 9 is not treated as "not A10".
        val settings = AdayoExternalLaunchRedirect.resolveSettingsForRedirect(
            snapshot = AdayoExternalLaunchRedirect.currentSettings(),
            fallbackDclEnvironmentEnabled = DclLauncherEnvironmentSetting.enabled,
            fallbackStockWindowEnabled = LaunchMainInStockAppWindowSetting.enabled,
        )
        val now = SystemClock.elapsedRealtime()
        val redirect = AdayoExternalLaunchRedirect.shouldRedirect(
            dclEnvironmentEnabled = settings.dclEnvironmentEnabled,
            stockWindowEnabled = settings.stockWindowEnabled,
            headUnitIsAndroid10 = AdayoExternalLaunchRedirect.headUnitIsAndroid10ForRedirect(
                storedMode = settings.storedMode,
                adayoLauncherAvailable = launcherAvailable,
                adayoLauncherPackagePresent = AdayoStockAppWindow.isLauncherPackagePresent(this),
            ),
            adayoLauncherAvailable = launcherAvailable,
            instanceMayRedirect = true,
            displayId = displayId,
            nowMs = now,
            lastRedirectAtMs = lastAdayoExternalRedirectAtMs,
        )
        if (!redirect) return false
        val launched = AdayoStockAppWindow.canHandleLaunchApp(this) &&
            AdayoStockAppWindow.launchInAppWindow(
                context = this,
                packageName = packageName,
                activityClass = MainActivity::class.java.name,
            )
        val commit = AdayoExternalLaunchRedirect.afterLaunchAttempt(launched)
        if (commit.startBackgroundService) {
            startBackgroundService()
        }
        if (!commit.finishDisplay0Main) {
            Log.w(TAG, "Adayo stock-window redirect: LAUNCH_APP failed, keeping fullscreen Main")
            return false
        }
        if (commit.recordCooldown) {
            lastAdayoExternalRedirectAtMs = now
        }
        Log.i(TAG, "External launch on default display redirected to Adayo stock app window")
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        return true
    }

    /**
     * When started from a floating overlay to edit a tile, switch to the home main screen and
     * queue the dialog request for [MainScreen].
     */
    private fun consumeFloatingDashboardTileEditIntent(intent: Intent?) {
        val i = intent ?: return
        val panelId = i.getStringExtra(MainActivityIntentHelper.EXTRA_FLOATING_DASHBOARD_PANEL_ID)
            .orEmpty()
        val widgetIndex = i.getIntExtra(
            MainActivityIntentHelper.EXTRA_FLOATING_DASHBOARD_WIDGET_INDEX,
            -1
        )
        if (panelId.isBlank() || widgetIndex < 0) return
        val floatingScreenId = i.getStringExtra(MainActivityIntentHelper.EXTRA_FLOATING_SCREEN_ID)
        if (floatingScreenId == null) {
            FloatingDashboardTileEditRequestBus.post(panelId, widgetIndex)
        } else if (!FloatingScreenController.policy.value.editorOpen) {
            // The request is already on the bus; a late or replayed intent must not reopen it.
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            settingsManager.saveSelectedTab(SettingsManager.MAIN_SCREEN_TAB_KEY)
        }
    }

    private fun consumeThemeOpenIntent(intent: Intent?) {
        val i = intent ?: return
        val request = ThemeOpenIntentParser.parse(i) ?: return
        ThemeOpenRequestBus.post(request)
        setIntent(
            Intent(i).apply {
                action = Intent.ACTION_MAIN
                data = null
                clipData = null
                removeExtra(Intent.EXTRA_STREAM)
            },
        )
    }

    override fun onRestart() {
        super.onRestart()
        startBackgroundService()
    }

    override fun onStart() {
        super.onStart()
        // Manual launch / bring-to-front while window-mode overlay is up: drop the overlay
        // (and freeform session) so MainActivity is not covered. Do not restore MainActivity
        // again — it is already starting.
        if (FreeformCompanionSession.isActive) {
            FreeformLaunchHelper.exitWindowMode(this)
        }
    }

    override fun onStop() {
        super.onStop()
        FloatingScreenController.onEditorLeft()
    }

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (requestCode >= 0) FloatingScreenController.onResultRequested()
        try {
            @Suppress("DEPRECATION")
            super.startActivityForResult(intent, requestCode, options)
        } catch (e: RuntimeException) {
            FloatingScreenController.onResultReturned()
            throw e
        }
    }

    override fun onResume() {
        super.onResume()
        FloatingScreenController.onResultReturned()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(finishForWindowModeReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun startBackgroundService() {
        val intent = Intent(this, BackgroundService::class.java).apply {
            action = BackgroundService.ACTION_START
        }
        startServiceSafely(intent)
    }

    /*private fun modemCheck() {
        val intent = Intent(this, BackgroundService::class.java).apply {
            action = BackgroundService.ACTION_MODEM_CHECK
        }
        startServiceSafely(intent)
    }*/

    /*private fun atCmdSend(cmd: String) {
        val intent = Intent(this, BackgroundService::class.java).apply {
            action = BackgroundService.ACTION_SEND_AT
            putExtra(BackgroundService.EXTRA_AT_CMD, cmd)
        }
        startService(intent)
    }*/

    /*private fun setModemMode(mode: String = "on") {
        val intent = Intent(this, BackgroundService::class.java).apply {
            action = when (mode) {
                "off" -> {
                    BackgroundService.ACTION_MODEM_OFF
                }
                "fly" -> {
                    BackgroundService.ACTION_MODEM_FLY
                }
                else -> {
                    BackgroundService.ACTION_MODEM_ON
                }
            }
        }
        startServiceSafely(intent)
    }*/

    private fun serviceCommand(sendAction: String, extraName:String, extraValue: String) {
        val intent = Intent(this, BackgroundService::class.java).apply {
            action = sendAction
            if (extraName != "" && extraValue != "") {
                putExtra(extraName, extraValue)
            }
            /*when (command) {
                "suspend" -> {
                    action = BackgroundService.ACTION_TBOX_APP_SUSPEND
                    putExtra(BackgroundService.EXTRA_APP_NAME, app)
                }

                "resume" -> {
                    action = BackgroundService.ACTION_TBOX_APP_RESUME
                    putExtra(BackgroundService.EXTRA_APP_NAME, app)
                }

                "stop" -> {
                    action = BackgroundService.ACTION_TBOX_APP_STOP
                    putExtra(BackgroundService.EXTRA_APP_NAME, app)
                }

                else -> {
                    action = when (app) {
                        "CRT" -> {
                            when (command) {
                                "close" -> {
                                    BackgroundService.ACTION_CLOSE
                                }

                                "open" -> {
                                    BackgroundService.ACTION_OPEN
                                }

                                else -> {
                                    null
                                }
                            }
                        }

                        else -> { null }
                    }
                }
            }
            if (action == null) return*/
        }
        startServiceSafely(intent)
    }

    private fun rebootTBox() {
        val intent = Intent(this, BackgroundService::class.java).apply {
            action = BackgroundService.ACTION_TBOX_REBOOT
        }
        startServiceSafely(intent)
    }

    /*private fun apnManage(number: Int, cmd: String) {
        val intent = Intent(this, BackgroundService::class.java).apply {
            when (cmd) {
                "restart" -> {
                    action = if (number == 1) {
                        BackgroundService.ACTION_APN1_RESTART
                    }
                    else {
                        BackgroundService.ACTION_APN2_RESTART
                    }
                }
                "fly" -> {
                    action = if (number == 1) {
                        BackgroundService.ACTION_APN1_FLY
                    }
                    else {
                        BackgroundService.ACTION_APN2_FLY
                    }
                }
                "reconnect" -> {
                    action = if (number == 1) {
                        BackgroundService.ACTION_APN1_RECONNECT
                    }
                    else {
                        BackgroundService.ACTION_APN2_RECONNECT
                    }
                }
            }
        }
        startServiceSafely(intent)
    }*/

    /*private fun updateInfo() {
        val intent = Intent(this, BackgroundService::class.java).apply {
            action = BackgroundService.ACTION_GET_INFO
        }
        startServiceSafely(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
    }*/

    private fun exportSettingsAndAppDataBackup(excludeTripsAndRefuels: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) {
            val json = runCatching {
                settingsManager.exportFullBackupJson(
                    appDataManager,
                    excludeTripsAndRefuels = excludeTripsAndRefuels
                )
            }.getOrElse { e ->
                Log.e(TAG, "Ошибка формирования резервной копии", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.toast_backup_export_error, e.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                saveJsonBackupToDownloads(json, excludeTripsAndRefuels)
            }
        }
    }

    private fun saveJsonBackupToDownloads(json: String, excludeTripsAndRefuels: Boolean) {
        if (hasStoragePermissions()) {
            performJsonBackupSave(json, excludeTripsAndRefuels)
        } else {
            pendingJsonBackup = json
            pendingJsonBackupExcludeTripsAndRefuels = excludeTripsAndRefuels
            requestStoragePermissions()
        }
    }

    private fun performJsonBackupSave(json: String, excludeTripsAndRefuels: Boolean) {
        try {
            val savePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            } else {
                Environment.getExternalStorageDirectory().absolutePath + "/Download"
            }
            val saveDir = File(savePath)
            if (!saveDir.exists()) {
                saveDir.mkdirs()
            }
            val timestamp = SimpleDateFormat(
                "yyyy-MM-dd_HH-mm-ss",
                Locale.getDefault()
            ).format(Date())
            val fileName = if (excludeTripsAndRefuels) {
                "tbox_backup_no_trips_refuels_$timestamp.json"
            } else {
                "tbox_backup_$timestamp.json"
            }
            val dataFile = File(savePath, fileName)
            val written = AtomicUtf8FileWriter.writeJsonObjectText(dataFile, json).getOrThrow()
            Toast.makeText(
                this,
                getString(R.string.toast_saved_to, written.absolutePath),
                Toast.LENGTH_LONG
            ).show()
            Log.d(TAG, "Резервная копия сохранена: ${written.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка сохранения резервной копии", e)
            Toast.makeText(
                this,
                getString(R.string.toast_save_error, e.message ?: ""),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun saveDataToFile(tag: String, dataList: List<String>) {
        // Проверяем есть ли уже разрешения
        if (hasStoragePermissions()) {
            // Если разрешения есть - сразу сохраняем
            performFileSave(tag, dataList)
        } else {
            // Если разрешений нет - сохраняем данные и запрашиваем разрешения
            pendingSaveTag = tag
            pendingDataToSave = dataList
            requestStoragePermissions()
        }
    }

    private fun performFileSave(tag: String, dataList: List<String>) {
        try {
            val savePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Для Android 11+ используем Downloads directory через MediaStore
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            } else {
                // Для старых версий
                Environment.getExternalStorageDirectory().absolutePath + "/Download"
            }

            // Создаем папку если не существует
            val saveDir = File(savePath)
            if (!saveDir.exists()) {
                saveDir.mkdirs()
            }

            val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss",
                Locale.getDefault()).format(Date())
            val dataFile = File(savePath, "tbox_${tag}_$timestamp.txt")

            FileWriter(dataFile).use { writer ->
                dataList.forEach { value ->
                    writer.append("$value\n")
                }
            }

            Toast.makeText(
                this,
                getString(R.string.toast_saved_to, dataFile.absolutePath),
                Toast.LENGTH_LONG
            ).show()
            Log.d(TAG, "Файл сохранен: ${dataFile.absolutePath}")

        } catch (e: Exception) {
            Log.e(TAG, "Ошибка сохранения файла", e)
            Toast.makeText(
                this,
                getString(R.string.toast_save_error, e.message ?: ""),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun requestStoragePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android 11+ - используем MANAGE_EXTERNAL_STORAGE
            requestManageExternalStoragePermission()
        } else {
            // Android 10 и ниже - запрашиваем стандартные разрешения
            requestLegacyStoragePermissions()
        }
    }

    private fun requestLegacyStoragePermissions() {
        val permissions = arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        requestStoragePermissionLauncher.launch(permissions)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun requestManageExternalStoragePermission() {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            intent.data = "package:$packageName".toUri()
            manageExternalStorageLauncher.launch(intent)
        } catch (_: Exception) {
            // Fallback
            val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            manageExternalStorageLauncher.launch(intent)
        }
    }

    private fun hasStoragePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            hasLegacyStoragePermissions()
        }
    }

    private fun hasLegacyStoragePermissions(): Boolean {
        return (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }

    /**
     * Opens the wallpaper image picker after storage access if needed (Android 11+: all files).
     * Used when SAF tree is unavailable and [GetContent] needs broad storage to resolve sibling files.
     */
    private fun runWallpaperPickerWithStorageIfNeeded(action: () -> Unit) {
        if (hasStoragePermissions()) {
            action()
        } else {
            pendingWallpaperPickerAction = action
            requestStoragePermissions()
        }
    }

    private fun onStoragePermissionsGranted() {
        Log.d(TAG, "Storage permissions granted")
        // Если есть ожидающие данные для сохранения - сохраняем их
        pendingDataToSave?.let { data ->
            val tag = pendingSaveTag ?: "data"
            performFileSave(tag, data)
            pendingSaveTag = null
            pendingDataToSave = null
        }
        pendingJsonBackup?.let { json ->
            performJsonBackupSave(json, pendingJsonBackupExcludeTripsAndRefuels)
            pendingJsonBackup = null
            pendingJsonBackupExcludeTripsAndRefuels = false
        }
        pendingWallpaperPickerAction?.let { action ->
            pendingWallpaperPickerAction = null
            action()
        }
    }

    private fun onStoragePermissionsDenied() {
        Log.w(TAG, "Storage permissions denied")
        Toast.makeText(this, getString(R.string.toast_storage_permission_denied), Toast.LENGTH_LONG).show()
        pendingSaveTag = null
        pendingDataToSave = null
        pendingJsonBackup = null
        pendingJsonBackupExcludeTripsAndRefuels = false
        pendingWallpaperPickerAction = null
    }

    private fun startServiceSafely(intent: Intent) {
        try {
            startForegroundService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка запуска сервиса", e)
            Toast.makeText(this, getString(R.string.toast_service_start_error), Toast.LENGTH_SHORT).show()
        }
    }

    // Контракт для разрешений локации
    private val requestLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            // Разрешения получены - включаем mock-локацию
            enableMockLocation()
        } else {
            // Разрешения не получены - отключаем переключатель
            disableMockLocation()
            Toast.makeText(
                this,
                getString(R.string.toast_mock_location_permissions_required),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private var pendingMockPowerState: vad.dashing.tbox.location.MockPowerState =
        vad.dashing.tbox.location.MockPowerState.ALWAYS_ON

    // Обработчик изменения настройки mock-локации
    private fun handleMockLocationSettingChange(enabled: Boolean) {
        handleMockPowerStateChange(
            if (enabled) {
                vad.dashing.tbox.location.MockPowerState.ALWAYS_ON
            } else {
                vad.dashing.tbox.location.MockPowerState.OFF
            },
        )
    }

    private fun handleMockPowerStateChange(power: vad.dashing.tbox.location.MockPowerState) {
        if (power.isMockEnabled) {
            pendingMockPowerState = power
            if (hasLocationPermissions()) {
                enableMockLocation(power)
            } else {
                isMockLocationSettingPending = true
                requestLocationPermissions()
            }
        } else {
            disableMockLocation()
        }
    }

    // Включение mock-локации (после получения разрешений)
    private fun enableMockLocation(
        power: vad.dashing.tbox.location.MockPowerState = pendingMockPowerState,
    ) {
        isMockLocationSettingPending = false
        CoroutineScope(Dispatchers.IO).launch {
            settingsManager.saveMockPowerStateSetting(power)
        }
    }

    // Отключение mock-локации
    private fun disableMockLocation() {
        isMockLocationSettingPending = false
        CoroutineScope(Dispatchers.IO).launch {
            settingsManager.saveMockPowerStateSetting(
                vad.dashing.tbox.location.MockPowerState.OFF,
            )
        }
    }

    // Запрос разрешений локации
    private fun requestLocationPermissions() {
        val permissions = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        requestLocationPermissionLauncher.launch(permissions)
    }

    // Проверка наличия разрешений локации
    private fun hasLocationPermissions(): Boolean {
        return (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }

    private fun openInstallPermissionSettings() {
        installPermissionLauncher.launch(
            InstallPermissionHelper.createUnknownSourcesSettingsIntent(this)
        )
    }
}
