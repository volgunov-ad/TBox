package vad.dashing.camd

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import vad.dashing.camd.ui.theme.CamdTheme
import vad.dashing.tbox.daynight.rememberIsHeadUnitDarkTheme

class MainActivity : ComponentActivity() {

    private lateinit var controller: CamdController
    private lateinit var recorder: RecorderController
    private val accessibilityGranted = mutableStateOf(false)
    private val accessibilityPromptSkipped = mutableStateOf(false)
    private val showAccessibilityPrompt = mutableStateOf(false)
    private lateinit var accessibilityHelper: AccessibilityAutoGrant

    private val requestStorage = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startService(Intent(this, CamdService::class.java))
    }

    private fun exportDir(): File {
        val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        } else {
            Environment.getExternalStorageDirectory().absolutePath + "/Download"
        }
        return File(base, "camd").also { it.mkdirs() }
    }

    private fun writeFileToDownloads(relativeName: String, json: String): Boolean {
        val file = File(exportDir(), relativeName)
        return try {
            file.writeText(json, Charsets.UTF_8)
            file.isFile
        } catch (_: Exception) {
            false
        }
    }

    private val exportFile = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Thread {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val name = "${CamdBackup.FILE_PREFIX}_$stamp.json"
                val json = controller.exportSettings()
                controller.setMessage(
                    if (writeFileToDownloads(name, json)) "Экспорт сохранён: /sdcard/Download/camd/$name"
                    else "Не удалось записать файл"
                )
            }.start()
        }
    }

    private val exportPresetsFile = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Thread {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val name = "${CamdBackup.PRESETS_FILE_PREFIX}_$stamp.json"
                val json = controller.exportPresets()
                controller.setMessage(
                    if (writeFileToDownloads(name, json)) "Экспорт пресетов сохранён: /sdcard/Download/camd/$name"
                    else "Не удалось записать файл"
                )
            }.start()
        }
    }

    private val importFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            Thread {
                val text = runCatching {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader().readText()
                    }
                }.getOrNull()
                if (text == null) {
                    controller.setMessage("Не удалось прочитать файл")
                    return@Thread
                }
                val summary = controller.importSettings(text)
                controller.setMessage(
                    if (summary == null) {
                        "Файл не распознан: нужен JSON экспорта «Камеры ГУ» версии 1"
                    } else {
                        "Импорт: коррекции ${summary.corrections}, пресеты ${summary.userPresets}+${summary.builtinPresets}, AVM=${summary.keepAvm}"
                    }
                )
            }.start()
        }
    }

    private val importPresetsFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            Thread {
                val text = runCatching {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader().readText()
                    }
                }.getOrNull()
                if (text == null) {
                    controller.setMessage("Не удалось прочитать файл")
                    return@Thread
                }
                val summary = controller.importPresets(text)
                controller.setMessage(
                    if (summary == null) {
                        "Файл не распознан: нужен JSON пресетов «Камеры ГУ» версии 1"
                    } else {
                        "Импорт пресетов: ${summary.userPresets}+${summary.builtinPresets}"
                    }
                )
            }.start()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startService(Intent(this, CamdService::class.java))
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startService(Intent(this, CamdService::class.java))
        } else {
            requestStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        controller = CamdController(CamdRuntime.engine(this), CamdRuntime.windows(this)) {
            runOnUiThread {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
        recorder = CamdRuntime.recorder(this)
        accessibilityHelper = AccessibilityAutoGrant(
            windows = CamdRuntime.windows(this),
            onGranted = { runOnUiThread { refreshAccessibilityStatus() } },
            onFail = { error ->
                runOnUiThread {
                    showAccessibilityPrompt.value = false
                    controller.setMessage("Автовыдача не удалась: $error")
                }
            },
        )
        setContent {
            CamdTheme(dark = rememberIsHeadUnitDarkTheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val state by controller.state.collectAsState()
                    val recorderState by recorder.state.collectAsState()
                    val granted by accessibilityGranted
                    val skipped by accessibilityPromptSkipped
                    val showPrompt by showAccessibilityPrompt
                    CamdScreen(
                        state = state,
                        recorderState = recorderState,
                        accessibilityGranted = granted,
                        onTab = controller::setTab,
                        onRecorderToggle = ::onRecorderToggleRequested,
                        onAccessibilityOpenSettings = ::openAccessibilitySettings,
                        onAccessibilityAutoGrant = ::autoGrantAccessibility,
                        onRecorderFolder = recorder::setFolder,
                        onRecorderQuota = recorder::setQuota,
                        onRecorderInput = recorder::toggleInput,
                        onRecorderSosFolder = recorder::setSosFolder,
                        onRecorderSosPrevious = recorder::setSosPrevious,
                        onRecorderSegmentSec = recorder::setSegmentSec,
                        onRecorderFpsDivisor = recorder::setFpsDivisor,
                        onRecorderOsd = recorder::setOsd,
                        onRecorderOsdAccess = recorder::requestOsdMonitorAccess,
                        onRecorderEmergencySave = { recorder.requestEmergencySave() },
                        onRecorderRepair = { recorder.requestSegmentRepair() },
                        onInput = controller::setInput,
                        onX = controller::setX,
                        onY = controller::setY,
                        onW = controller::setW,
                        onH = controller::setH,
                        onRound = controller::setRound,
                        onLensK1 = { controller.setLensField(k1 = it) },
                        onLensK2 = { controller.setLensField(k2 = it) },
                        onLensCx = { controller.setLensField(cx = it) },
                        onLensCy = { controller.setLensField(cy = it) },
                        onLensTiltV = { controller.setLensField(tiltV = it) },
                        onLensTiltH = { controller.setLensField(tiltH = it) },
                        onLensPreset = controller::setLensPreset,
                        onLensReset = controller::resetLens,
                        onOpenAsIs = controller::openAsIs,
                        onClose = controller::close,
                        onCloseAll = controller::closeAll,
                        onOpenPreset = controller::openPreset,
                        onClosePreset = controller::closeCamera,
                        onEditPreset = controller::startEditPreset,
                        onEditCamera = controller::setEditCamera,
                        onDeletePreset = controller::deletePreset,
                        onNewPresetName = controller::setNewPresetName,
                        onCreatePreset = controller::createPreset,
                        onEditRotation = controller::setEditRotation,
                        onEditFlipH = { controller.setEditFlip(horizontal = it, vertical = controller.state.value.editingPreset?.flipV ?: false) },
                        onEditFlipV = { controller.setEditFlip(horizontal = controller.state.value.editingPreset?.flipH ?: false, vertical = it) },
                        onEditDefaultCorrection = controller::setEditDefaultCorrection,
                        onEditCorrK1 = { controller.setEditCorrectionField(k1 = it) },
                        onEditCorrK2 = { controller.setEditCorrectionField(k2 = it) },
                        onEditCorrCx = { controller.setEditCorrectionField(cx = it) },
                        onEditCorrCy = { controller.setEditCorrectionField(cy = it) },
                        onEditCorrTiltV = { controller.setEditCorrectionField(tiltV = it) },
                        onEditCorrTiltH = { controller.setEditCorrectionField(tiltH = it) },
                        onEditCorrPreset = controller::setEditCorrectionPreset,
                        onResetCorr = controller::resetEditCorrection,
                        onEditCropX = { controller.setEditCropField(x = it) },
                        onEditCropY = { controller.setEditCropField(y = it) },
                        onEditCropW = { controller.setEditCropField(w = it) },
                        onEditCropH = { controller.setEditCropField(h = it) },
                        onSavePreset = controller::saveEditPreset,
                        onCancelEditPreset = controller::cancelEditPreset,
                        onShowCloseButton = controller::setShowCloseButton,
                        onTapToClose = controller::setTapToClose,
                        onExport = { exportFile.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) },
                        onImport = { importFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        onExportPresets = { exportPresetsFile.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) },
                        onImportPresets = { importPresetsFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        onKeepAvm = controller::setKeepAvmStopped,
                    )
                    if (showPrompt) {
                        AccessibilityPromptDialog(
                            onDismiss = { showAccessibilityPrompt.value = false },
                            onOpenSettings = ::openAccessibilitySettings,
                            onSkip = ::skipAccessibilityPrompt,
                            onAutoGrant = ::autoGrantAccessibility,
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::controller.isInitialized) controller.setVisible(true)
    }

    override fun onStop() {
        if (::controller.isInitialized) controller.setVisible(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshAccessibilityStatus()
    }

    private fun refreshAccessibilityStatus() {
        val raw = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        accessibilityGranted.value = AccessibilityGate.isEnabledInSetting(
            raw,
            packageName,
            CamdAccessibilityService::class.java.name,
        )
        accessibilityPromptSkipped.value = recorder.accessibilityPromptSkipped()
    }

    private fun onRecorderToggleRequested(enable: Boolean) {
        if (enable && !accessibilityGranted.value && !accessibilityPromptSkipped.value) {
            showAccessibilityPrompt.value = true
            return
        }
        recorder.setEnabled(enable)
    }

    private fun openAccessibilitySettings() {
        showAccessibilityPrompt.value = false
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun autoGrantAccessibility() {
        accessibilityHelper.grant()
    }

    private fun skipAccessibilityPrompt() {
        recorder.dismissAccessibilityPrompt()
        accessibilityPromptSkipped.value = true
        showAccessibilityPrompt.value = false
        recorder.setEnabled(true)
    }

    override fun onDestroy() {
        if (::controller.isInitialized) controller.shutdown()
        super.onDestroy()
    }
}

/**
 * Runs the mb_daemon self-grant of the accessibility service off the main thread.
 * The service connects by itself; success is observed via the secure setting re-read.
 */
private class AccessibilityAutoGrant(
    private val windows: CameraWindows,
    private val onGranted: () -> Unit,
    private val onFail: (String) -> Unit,
) {
    private val single = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "camd-a11y-grant").apply { isDaemon = true }
    }
    private val inFlight = AtomicBoolean()

    fun grant() {
        if (!inFlight.compareAndSet(false, true)) {
            return
        }
        single.execute {
            try {
                windows.grantAccessibility()
                onGranted()
            } catch (error: Exception) {
                onFail(error.message ?: "mb_daemon не ответил")
            } finally {
                inFlight.set(false)
            }
        }
    }
}

enum class CamdTab { CAMERAS, PRESETS, RECORDER, SETTINGS, BACKUP }

data class CamdUiState(
    val tab: CamdTab = CamdTab.CAMERAS,
    val inputId: Int = 0,
    val x: Float = 0.02f,
    val y: Float = 0.70f,
    val w: Float = 0.28f,
    val h: Float = 0.28f,
    val round: Boolean = false,
    val lens: CamdLensCorrection = CamdLensCorrection.IDENTITY,
    val presets: List<CamdPreset> = emptyList(),
    val editingPreset: CamdPreset? = null,
    val newPresetName: String = "",
    val busy: Boolean = false,
    val keepAvmStopped: Boolean = false,
    val showCloseButton: Boolean = true,
    val tapToClose: Boolean = false,
    val message: String = "",
    val status: String = "",
    val log: String = ""
)

class CamdController(
    private val engine: CamdEngine,
    private val windows: CameraWindows,
    private val askOverlay: () -> Unit
) {
    private val _state = MutableStateFlow(CamdUiState())
    val state: StateFlow<CamdUiState> = _state.asStateFlow()
    private val io = Executors.newSingleThreadExecutor()
    private val previewHandler = Handler(Looper.getMainLooper())
    private var previewRunnable: Runnable? = null

    /** Polling only while the screen is visible: each pass spawns getprop and re-reads prefs. */
    @Volatile
    private var visible = true
    private val pollWake = Object()
    private val poll = Thread {
        while (!Thread.currentThread().isInterrupted) {
            if (!visible) {
                try {
                    synchronized(pollWake) { pollWake.wait(5_000) }
                } catch (_: InterruptedException) {
                    return@Thread
                }
                continue
            }
            if (!_state.value.busy) {
                // All displayed settings are re-read every second so changes made
                // elsewhere (TBox Monitor AVM toggle, import, another UI instance)
                // show up immediately. Draft editingPreset is never touched here.
                // IO runs before update{} so the write itself is a short atomic
                // CAS: a tab switch landing mid-refresh is never lost (the
                // stale-snapshot overwrite used to bounce the tab back to CAMERAS).
                val inputId = _state.value.inputId
                val keepAvmStopped = windows.keepAvmStopped()
                val showCloseButton = windows.showCloseButton()
                val tapToClose = windows.tapToClose()
                val lens = windows.lensCorrection(inputId)
                val presets = windows.presets()
                val status = windows.status()
                val log = engine.logTail()
                _state.update { current ->
                    current.copy(
                        keepAvmStopped = keepAvmStopped,
                        showCloseButton = showCloseButton,
                        tapToClose = tapToClose,
                        lens = lens,
                        presets = presets,
                        status = status,
                        log = log,
                    )
                }
            }
            try {
                Thread.sleep(1000)
            } catch (_: InterruptedException) {
                return@Thread
            }
        }
    }.apply { isDaemon = true; name = "camd-poll"; start() }

    init {
        refreshSettings()
    }

    fun setVisible(value: Boolean) {
        visible = value
        if (value) synchronized(pollWake) { pollWake.notifyAll() }
    }

    fun shutdown() {
        io.shutdownNow()
        previewHandler.removeCallbacksAndMessages(null)
        poll.interrupt()
    }

    private fun refreshSettings() {
        val inputId = _state.value.inputId
        _state.update {
            it.copy(
                keepAvmStopped = windows.keepAvmStopped(),
                showCloseButton = windows.showCloseButton(),
                tapToClose = windows.tapToClose(),
                lens = windows.lensCorrection(inputId),
                presets = windows.presets(),
            )
        }
    }

    fun setTab(tab: CamdTab) {
        _state.update { it.copy(tab = tab) }
        // Fresh list every time the tab opens; also heals stale first-install state.
        if (tab == CamdTab.PRESETS) refreshSettings()
    }

    fun setInput(id: Int) {
        _state.update {
            it.copy(
                inputId = id,
                lens = windows.lensCorrection(id),
            )
        }
    }

    fun setX(value: Float) {
        _state.update { it.copy(x = value) }
        scheduleGeometryPreview()
    }

    fun setY(value: Float) {
        _state.update { it.copy(y = value) }
        scheduleGeometryPreview()
    }

    fun setW(value: Float) {
        _state.update { it.copy(w = value) }
        scheduleGeometryPreview()
    }

    fun setH(value: Float) {
        _state.update { it.copy(h = value) }
        scheduleGeometryPreview()
    }

    fun setRound(value: Boolean) {
        _state.update { it.copy(round = value) }
        scheduleGeometryPreview()
    }

    /** Debounced live move / reshape of the open window of the selected camera. */
    private fun scheduleGeometryPreview() {
        previewRunnable?.let { previewHandler.removeCallbacks(it) }
        val current = _state.value
        val runnable = Runnable {
            windows.previewWindowGeometry(current.inputId, current.x, current.y, current.w, current.h, current.round)
        }
        previewRunnable = runnable
        previewHandler.postDelayed(runnable, 150)
    }

    fun setLensField(
        k1: Float = _state.value.lens.k1,
        k2: Float = _state.value.lens.k2,
        cx: Float = _state.value.lens.cx,
        cy: Float = _state.value.lens.cy,
        tiltV: Float = _state.value.lens.tiltV,
        tiltH: Float = _state.value.lens.tiltH,
    ) {
        applyLens(
            CamdLensCorrection(
                k1 = k1,
                k2 = k2,
                cx = cx,
                cy = cy,
                tiltV = tiltV,
                tiltH = tiltH,
            ),
        )
    }

    fun setLensPreset(value: CamdLensCorrection) {
        applyLens(value)
    }

    fun resetLens() {
        applyLens(CamdLensCorrection.IDENTITY)
    }

    private fun applyLens(value: CamdLensCorrection) {
        val inputId = _state.value.inputId
        val saved = windows.setLensCorrection(inputId, value)
        _state.update { it.copy(lens = saved) }
    }

    fun setKeepAvmStopped(keep: Boolean) {
        io.execute {
            _state.update { it.copy(busy = true, keepAvmStopped = keep) }
            val result = windows.setKeepAvmStopped(keep)
            val actual = windows.keepAvmStopped()
            val status = windows.status()
            _state.update {
                it.copy(
                    busy = false,
                    keepAvmStopped = actual,
                    message = CamdUiText.describeResult(result),
                    status = status,
                )
            }
        }
    }

    fun setShowCloseButton(value: Boolean) {
        updateUiOptions(showClose = value)
    }

    fun setTapToClose(value: Boolean) {
        updateUiOptions(tap = value)
    }

    private fun updateUiOptions(
        showClose: Boolean = _state.value.showCloseButton,
        tap: Boolean = _state.value.tapToClose,
    ) {
        windows.setUiOptions(showClose, tap)
        _state.update { it.copy(showCloseButton = showClose, tapToClose = tap) }
    }

    fun openAsIs() {
        val current = _state.value
        io.execute {
            _state.update { it.copy(busy = true, message = "Открываю окно…") }
            val line = buildString {
                append(
                    String.format(
                        Locale.US,
                        "OPEN %d %.4f %.4f %.4f %.4f",
                        current.inputId,
                        current.x,
                        current.y,
                        current.w,
                        current.h,
                    )
                )
                appendShape(current.round)
            }
            runOpenLine(line)
        }
    }

    fun openPreset(name: String) {
        val current = _state.value
        io.execute {
            _state.update { it.copy(busy = true, message = "Открываю окно…") }
            val line = buildString {
                append(
                    String.format(
                        Locale.US,
                        "OPEN preset=%s %.4f %.4f %.4f %.4f",
                        name,
                        current.x,
                        current.y,
                        current.w,
                        current.h,
                    )
                )
                appendShape(current.round)
            }
            val command = CamdCommands.parse(line)
            if (command is CamdCommand.Open) {
                // Sync the selected camera with the preset source so the preview
                // geometry sliders on this tab control exactly this window.
                val preset = windows.preset(name)
                if (preset != null) {
                    _state.update { it.copy(inputId = preset.cameraId) }
                }
            }
            runOpenLine(line)
        }
    }

    private fun StringBuilder.appendShape(round: Boolean) {
        if (round) append(" shape=circle")
    }

    private fun runOpenLine(line: String) {
        val command = CamdCommands.parse(line)
        val result = if (command is CamdCommand.Open) {
            windows.open(command)
        } else {
            "state=error error=bad_geometry"
        }
        if (result.contains("overlay_permission")) askOverlay()
        val status = windows.status()
        val log = engine.logTail()
        val message = if (result.contains("overlay_permission")) {
            "Не удалось выдать показ поверх других окон."
        } else {
            CamdUiText.describeResult(result)
        }
        _state.update {
            it.copy(busy = false, message = message, status = status, log = log)
        }
    }

    fun close() {
        closeCamera(_state.value.inputId)
    }

    fun closeCamera(inputId: Int) {
        io.execute {
            _state.update { it.copy(busy = true, message = "Закрываю…") }
            val result = windows.close(inputId)
            val status = windows.status()
            val log = engine.logTail()
            _state.update {
                it.copy(busy = false, message = CamdUiText.describeResult(result), status = status, log = log)
            }
        }
    }

    fun closeAll() {
        io.execute {
            _state.update { it.copy(busy = true, message = "Закрываю все окна…") }
            val result = windows.closeAll()
            val status = windows.status()
            _state.update {
                it.copy(busy = false, message = CamdUiText.describeResult(result), status = status)
            }
        }
    }

    fun presets(cameraId: Int): List<CamdPreset> = windows.presets(cameraId)

    fun startEditPreset(preset: CamdPreset) {
        _state.update { it.copy(editingPreset = preset) }
    }

    fun cancelEditPreset() {
        val draft = _state.value.editingPreset ?: return
        // Roll the open window of this preset back to the stored values.
        windows.preset(draft.name)?.let { windows.applyPresetToWindows(it) }
        _state.update { it.copy(editingPreset = null) }
    }

    fun setNewPresetName(value: String) {
        _state.update { it.copy(newPresetName = value) }
    }

    fun createPreset() {
        val name = _state.value.newPresetName.trim()
        if (!CamdPreset.isValidName(name)) {
            _state.update {
                it.copy(
                    message = "Имя пресета: строчная латиница, цифры и _, 1–32 символа"
                )
            }
            return
        }
        val existing = windows.preset(name)
        _state.update {
            it.copy(
                newPresetName = "",
                tab = CamdTab.PRESETS,
                message = if (existing != null) {
                    "Пресет «$name» уже есть — открыл его настройки"
                } else {
                    "Новый пресет «$name»: выберите источник, настройте и нажмите «Сохранить»"
                },
                editingPreset = existing ?: CamdPreset(name, it.inputId),
            )
        }
    }

    fun setEditCamera(id: Int) {
        updateEdit { it.copy(cameraId = id) }
    }

    fun setEditRotation(degrees: Int) {
        updateEdit { it.copy(rotation = CamdPreset.normalizeRotation(degrees)) }
    }

    fun setEditFlip(horizontal: Boolean, vertical: Boolean) {
        updateEdit { it.copy(flipH = horizontal, flipV = vertical) }
    }

    /** Disabling default corrections prefills the draft with the camera's current values. */
    fun setEditDefaultCorrection(enabled: Boolean) {
        val draft = _state.value.editingPreset ?: return
        val prefilled = if (enabled) {
            draft
        } else {
            draft.copy(correction = windows.lensCorrection(draft.cameraId))
        }
        _state.update { it.copy(editingPreset = prefilled.copy(defaultCorrection = enabled)) }
    }

    fun setEditCorrectionField(
        k1: Float = _state.value.editingPreset?.correction?.k1 ?: 0f,
        k2: Float = _state.value.editingPreset?.correction?.k2 ?: 0f,
        cx: Float = _state.value.editingPreset?.correction?.cx ?: 0f,
        cy: Float = _state.value.editingPreset?.correction?.cy ?: 0f,
        tiltV: Float = _state.value.editingPreset?.correction?.tiltV ?: 0f,
        tiltH: Float = _state.value.editingPreset?.correction?.tiltH ?: 0f,
    ) {
        updateEdit {
            it.copy(
                correction = CamdLensCorrection.clamp(
                    CamdLensCorrection(
                        k1 = k1,
                        k2 = k2,
                        cx = cx,
                        cy = cy,
                        tiltV = tiltV,
                        tiltH = tiltH,
                    )
                )
            )
        }
    }

    fun setEditCorrectionPreset(value: CamdLensCorrection) {
        updateEdit { it.copy(correction = value) }
    }

    fun resetEditCorrection() {
        updateEdit { it.copy(correction = CamdLensCorrection.IDENTITY) }
    }

    fun setEditCropField(
        x: Float = _state.value.editingPreset?.crop?.x ?: 0f,
        y: Float = _state.value.editingPreset?.crop?.y ?: 0f,
        w: Float = _state.value.editingPreset?.crop?.w ?: 1f,
        h: Float = _state.value.editingPreset?.crop?.h ?: 1f,
    ) {
        updateEdit { it.copy(crop = CamdCrop(x = x, y = y, w = w, h = h)) }
    }

    private fun updateEdit(block: (CamdPreset) -> CamdPreset) {
        _state.update { it.copy(editingPreset = it.editingPreset?.let(block)) }
    }

    fun saveEditPreset() {
        val draft = _state.value.editingPreset ?: return
        io.execute {
            val error = if (draft.builtin) {
                if (windows.saveBuiltinPreset(
                        draft.name,
                        draft.rotation,
                        draft.flipH,
                        draft.flipV,
                        draft.crop,
                        draft.defaultCorrection,
                        draft.correction,
                    )
                ) {
                    null
                } else {
                    "Не удалось сохранить встроенный пресет"
                }
            } else {
                windows.saveUserPreset(draft)?.let { token -> describePresetError(token) }
            }
            refreshSettings()
            // The saved values go straight to the open window of this preset (if any),
            // and the editor stays open so the settings remain visible.
            if (error == null) windows.applyPresetToWindows(draft)
            _state.update {
                it.copy(
                    message = error ?: "Пресет «${draft.name}» сохранён: ${describeSavedSettings(draft)}",
                    editingPreset = draft,
                )
            }
        }
    }

    private fun describeSavedSettings(preset: CamdPreset): String {
        val parts = ArrayList<String>()
        if (preset.rotation != 0) parts.add("${preset.rotation}°")
        if (preset.flipH) parts.add("зеркало Г")
        if (preset.flipV) parts.add("зеркало В")
        if (!preset.crop.isIdentity()) {
            val crop = preset.crop
            parts.add(
                "вырезка ${Math.round(crop.x * 100)}/${Math.round(crop.y * 100)} " +
                    "${Math.round(crop.w * 100)}×${Math.round(crop.h * 100)}%"
            )
        }
        parts.add(
            if (preset.defaultCorrection) {
                "коррекции по умолчанию"
            } else {
                val c = preset.correction
                "коррекции свои (k1 ${fmt(c.k1)}, k2 ${fmt(c.k2)}, тилт ${fmt(c.tiltV)}/${fmt(c.tiltH)})"
            }
        )
        return parts.joinToString(", ")
    }

    private fun fmt(value: Float): String = String.format(Locale.US, "%.2f", value)

    fun deletePreset(name: String) {
        io.execute {
            val removed = windows.deleteUserPreset(name)
            refreshSettings()
            _state.update {
                it.copy(
                    message = if (removed) "Пресет «$name» удалён" else "Пресет «$name» не найден",
                )
            }
        }
    }

    private fun describePresetError(token: String): String = when (token) {
        "bad_name" -> "Имя пресета: строчная латиница, цифры и _, 1–32 символа"
        "name_taken" -> "Такое имя пресета уже занято"
        "unknown_camera" -> "Неизвестная камера"
        else -> token
    }

    fun exportSettings(): String = windows.exportSettings()

    fun importSettings(text: String): CamdImportSummary? {
        val summary = windows.importSettings(text)
        if (summary != null) refreshSettings()
        return summary
    }

    fun exportPresets(): String = windows.exportPresets()

    fun importPresets(text: String): CamdPresetsImportSummary? {
        val summary = windows.importPresets(text)
        if (summary != null) refreshSettings()
        return summary
    }

    fun setMessage(text: String) {
        _state.update { it.copy(message = text) }
    }
}

@Composable
private fun CamdScreen(
    state: CamdUiState,
    recorderState: RecorderController.UiState,
    accessibilityGranted: Boolean,
    onTab: (CamdTab) -> Unit,
    onRecorderToggle: (Boolean) -> Unit,
    onAccessibilityOpenSettings: () -> Unit,
    onAccessibilityAutoGrant: () -> Unit,
    onRecorderFolder: (String) -> Unit,
    onRecorderQuota: (Int) -> Unit,
    onRecorderInput: (Int) -> Unit,
    onRecorderSosFolder: (String) -> Unit,
    onRecorderSosPrevious: (Int) -> Unit,
    onRecorderSegmentSec: (Int) -> Unit,
    onRecorderFpsDivisor: (Int) -> Unit,
    onRecorderOsd: (RecorderOsdSettings) -> Unit,
    onRecorderOsdAccess: () -> Unit,
    onRecorderEmergencySave: () -> Unit,
    onRecorderRepair: () -> Unit,
    onInput: (Int) -> Unit,
    onX: (Float) -> Unit,
    onY: (Float) -> Unit,
    onW: (Float) -> Unit,
    onH: (Float) -> Unit,
    onRound: (Boolean) -> Unit,
    onLensK1: (Float) -> Unit,
    onLensK2: (Float) -> Unit,
    onLensCx: (Float) -> Unit,
    onLensCy: (Float) -> Unit,
    onLensTiltV: (Float) -> Unit,
    onLensTiltH: (Float) -> Unit,
    onLensPreset: (CamdLensCorrection) -> Unit,
    onLensReset: () -> Unit,
    onOpenAsIs: () -> Unit,
    onClose: () -> Unit,
    onCloseAll: () -> Unit,
    onOpenPreset: (String) -> Unit,
    onClosePreset: (Int) -> Unit,
    onEditPreset: (CamdPreset) -> Unit,
    onEditCamera: (Int) -> Unit,
    onDeletePreset: (String) -> Unit,
    onNewPresetName: (String) -> Unit,
    onCreatePreset: () -> Unit,
    onEditRotation: (Int) -> Unit,
    onEditFlipH: (Boolean) -> Unit,
    onEditFlipV: (Boolean) -> Unit,
    onEditDefaultCorrection: (Boolean) -> Unit,
    onEditCorrK1: (Float) -> Unit,
    onEditCorrK2: (Float) -> Unit,
    onEditCorrCx: (Float) -> Unit,
    onEditCorrCy: (Float) -> Unit,
    onEditCorrTiltV: (Float) -> Unit,
    onEditCorrTiltH: (Float) -> Unit,
    onEditCorrPreset: (CamdLensCorrection) -> Unit,
    onResetCorr: () -> Unit,
    onEditCropX: (Float) -> Unit,
    onEditCropY: (Float) -> Unit,
    onEditCropW: (Float) -> Unit,
    onEditCropH: (Float) -> Unit,
    onSavePreset: () -> Unit,
    onCancelEditPreset: () -> Unit,
    onShowCloseButton: (Boolean) -> Unit,
    onTapToClose: (Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onExportPresets: () -> Unit,
    onImportPresets: () -> Unit,
    onKeepAvm: (Boolean) -> Unit,
) {
    // Fixed header: title and tab row stay visible while the content scrolls.
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        ) {
            Text("Камеры ГУ", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            CamdTabRow(
                tabs = listOf(
                    CamdTab.CAMERAS to "Камеры",
                    CamdTab.PRESETS to "Пресеты",
                    CamdTab.RECORDER to "Регистратор",
                    CamdTab.SETTINGS to "Настройки",
                    CamdTab.BACKUP to "Импорт/экспорт",
                ),
                selected = state.tab,
                onTabSelected = onTab,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (state.tab) {
            CamdTab.CAMERAS -> CamerasTab(
                state = state,
                onInput = onInput,
                onX = onX,
                onY = onY,
                onW = onW,
                onH = onH,
                onRound = onRound,
                onLensK1 = onLensK1,
                onLensK2 = onLensK2,
                onLensCx = onLensCx,
                onLensCy = onLensCy,
                onLensTiltV = onLensTiltV,
                onLensTiltH = onLensTiltH,
                onLensPreset = onLensPreset,
                onLensReset = onLensReset,
                onOpenAsIs = onOpenAsIs,
                onClose = onClose,
                onCloseAll = onCloseAll,
            )
            CamdTab.SETTINGS -> SettingsTab(
                state = state,
                onKeepAvm = onKeepAvm,
                onShowCloseButton = onShowCloseButton,
                onTapToClose = onTapToClose,
            )
            CamdTab.RECORDER -> RecorderTab(
                recorderState = recorderState,
                accessibilityGranted = accessibilityGranted,
                onToggle = onRecorderToggle,
                onAccessibilityOpenSettings = onAccessibilityOpenSettings,
                onAccessibilityAutoGrant = onAccessibilityAutoGrant,
                onFolder = onRecorderFolder,
                onQuota = onRecorderQuota,
                onInput = onRecorderInput,
                onSosFolder = onRecorderSosFolder,
                onSosPrevious = onRecorderSosPrevious,
                onSegmentSec = onRecorderSegmentSec,
                onFpsDivisor = onRecorderFpsDivisor,
                onOsd = onRecorderOsd,
                onOsdAccess = onRecorderOsdAccess,
                onEmergencySave = onRecorderEmergencySave,
                onRepair = onRecorderRepair,
            )
            CamdTab.PRESETS -> PresetsTab(
                state = state,
                onX = onX,
                onY = onY,
                onW = onW,
                onH = onH,
                onRound = onRound,
                onOpenPreset = onOpenPreset,
                onClosePreset = onClosePreset,
                onEditPreset = onEditPreset,
                onEditCamera = onEditCamera,
                onDeletePreset = onDeletePreset,
                onNewPresetName = onNewPresetName,
                onCreatePreset = onCreatePreset,
                onEditRotation = onEditRotation,
                onEditFlipH = onEditFlipH,
                onEditFlipV = onEditFlipV,
                onEditDefaultCorrection = onEditDefaultCorrection,
                onEditCorrK1 = onEditCorrK1,
                onEditCorrK2 = onEditCorrK2,
                onEditCorrCx = onEditCorrCx,
                onEditCorrCy = onEditCorrCy,
                onEditCorrTiltV = onEditCorrTiltV,
                onEditCorrTiltH = onEditCorrTiltH,
                onEditCorrPreset = onEditCorrPreset,
                onResetCorr = onResetCorr,
                onEditCropX = onEditCropX,
                onEditCropY = onEditCropY,
                onEditCropW = onEditCropW,
                onEditCropH = onEditCropH,
                onSavePreset = onSavePreset,
                onCancelEditPreset = onCancelEditPreset,
            )
            CamdTab.BACKUP -> BackupTab(
                onExport = onExport,
                onImport = onImport,
                onExportPresets = onExportPresets,
                onImportPresets = onImportPresets,
            )
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        // Diagnostics (service status, grabber log tail) live on the Cameras tab only.
        if (state.message.isNotBlank()) {
            Text(state.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        if (state.tab == CamdTab.CAMERAS) {
            if (state.status.isNotBlank()) {
                Text(
                    CamdUiText.describeStatus(state.status),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.log.isNotBlank()) {
                Text(
                    state.log,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        }
    }
}

@Composable
private fun CamdTabRow(
    tabs: List<Pair<CamdTab, String>>,
    selected: CamdTab,
    onTabSelected: (CamdTab) -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState),
        ) {
            tabs.forEach { (tab, title) ->
                val backgroundColor = if (selected == tab) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.background
                }
                val textColor = if (selected == tab) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onBackground
                }
                Box(
                    modifier = Modifier
                        .clickable { onTabSelected(tab) }
                        .background(backgroundColor)
                        .padding(vertical = 16.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        color = textColor,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp))
    }
}

@Composable
private fun CamerasTab(
    state: CamdUiState,
    onInput: (Int) -> Unit,
    onX: (Float) -> Unit,
    onY: (Float) -> Unit,
    onW: (Float) -> Unit,
    onH: (Float) -> Unit,
    onRound: (Boolean) -> Unit,
    onLensK1: (Float) -> Unit,
    onLensK2: (Float) -> Unit,
    onLensCx: (Float) -> Unit,
    onLensCy: (Float) -> Unit,
    onLensTiltV: (Float) -> Unit,
    onLensTiltH: (Float) -> Unit,
    onLensPreset: (CamdLensCorrection) -> Unit,
    onLensReset: () -> Unit,
    onOpenAsIs: () -> Unit,
    onClose: () -> Unit,
    onCloseAll: () -> Unit,
) {
    val input = remember(state.inputId) { CamdSources.camera(state.inputId) }
    val openIds = remember(state.status) { CamdUiText.openWindowIds(state.status) }
    Text(
        "Одно окно на камеру. Одиночное нажатие плитки в TBox Monitor открывает его, двойное закрывает. " +
            "Повторное открытие только двигает окно.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CamdSources.allSources().forEach { camera ->
            FilterChip(
                selected = camera.id == state.inputId,
                onClick = { onInput(camera.id) },
                label = {
                    Text(
                        if (camera.id in openIds) "● ${camera.title}" else camera.title,
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        }
    }
    if (openIds.isNotEmpty()) {
        Text(
            "● — окно этой камеры сейчас на экране",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (input?.heldByAvm == true && !state.keepAvmStopped) {
        Text(
            "Этот вход держит штатный AVM. Пока такое окно открыто, AVM будет остановлен.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Окно на экране (предпросмотр)",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        "Эти параметры окна — только для предпросмотра в «Камеры ГУ». В своей программе " +
            "(плитка, автоматизация, DCL) положение и размер окна настраиваются отдельно.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "Кадр ${input?.width}×${input?.height}",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    FractionSlider("X", state.x, onX)
    FractionSlider("Y", state.y, onY)
    FractionSlider("Ширина", state.w, onW)
    FractionSlider("Высота", state.h, onH)
    SettingSwitch(
        checked = state.round,
        enabled = !state.busy,
        title = "Круглое окно",
        description = "Изображение вписанным кругом с прозрачными углами — как «кругляши» слепых зон.",
        onCheckedChange = onRound,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onOpenAsIs, enabled = !state.busy) {
            Text("Открыть как есть", style = MaterialTheme.typography.labelLarge)
        }
        Button(onClick = onClose, enabled = !state.busy) {
            Text("Закрыть выбранную", style = MaterialTheme.typography.labelLarge)
        }
        Button(onClick = onCloseAll, enabled = !state.busy && openIds.isNotEmpty()) {
            Text("Закрыть все", style = MaterialTheme.typography.labelLarge)
        }
    }
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Визуальная коррекция (на камеру)",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        "Не калибровка объектива и не Brown–Conrady. k1/k2 и сдвиг центра — «рыбий глаз», тилт — перспектива «трапецией». " +
            "Коррекция одна на камеру, действует всегда — и на предпросмотр, и на пресеты, и на команды других программ.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (CamdSources.isStock(state.inputId)) {
        Text(
            "Штатный вид: дисторсия и раскладка уже запечены в калибровке, коррекции ниже не действуют.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = state.lens.isIdentity(),
            onClick = onLensReset,
            label = { Text("Сброс", style = MaterialTheme.typography.labelLarge) },
        )
        FilterChip(
            selected = state.lens == CamdLensCorrection.PRESET_MILD_BARREL,
            onClick = { onLensPreset(CamdLensCorrection.PRESET_MILD_BARREL) },
            label = { Text("Лёгкая бочка", style = MaterialTheme.typography.labelLarge) },
        )
        FilterChip(
            selected = state.lens == CamdLensCorrection.PRESET_STRONG_BARREL,
            onClick = { onLensPreset(CamdLensCorrection.PRESET_STRONG_BARREL) },
            label = { Text("Сильная бочка", style = MaterialTheme.typography.labelLarge) },
        )
        FilterChip(
            selected = state.lens == CamdLensCorrection.PRESET_MILD_PINCUSHION,
            onClick = { onLensPreset(CamdLensCorrection.PRESET_MILD_PINCUSHION) },
            label = { Text("Лёгкая подушка", style = MaterialTheme.typography.labelLarge) },
        )
    }
    RangedSlider("k1", state.lens.k1, CamdLensCorrection.K_MIN, CamdLensCorrection.K_MAX, onLensK1)
    RangedSlider("k2", state.lens.k2, CamdLensCorrection.K_MIN, CamdLensCorrection.K_MAX, onLensK2)
    RangedSlider("Центр X", state.lens.cx, CamdLensCorrection.C_MIN, CamdLensCorrection.C_MAX, onLensCx)
    RangedSlider("Центр Y", state.lens.cy, CamdLensCorrection.C_MIN, CamdLensCorrection.C_MAX, onLensCy)
    RangedSlider("Тилт В", state.lens.tiltV, CamdLensCorrection.TILT_MIN, CamdLensCorrection.TILT_MAX, onLensTiltV)
    RangedSlider("Тилт Г", state.lens.tiltH, CamdLensCorrection.TILT_MIN, CamdLensCorrection.TILT_MAX, onLensTiltH)
}

@Composable
private fun RecorderTab(
    recorderState: RecorderController.UiState,
    accessibilityGranted: Boolean,
    onToggle: (Boolean) -> Unit,
    onAccessibilityOpenSettings: () -> Unit,
    onAccessibilityAutoGrant: () -> Unit,
    onFolder: (String) -> Unit,
    onQuota: (Int) -> Unit,
    onInput: (Int) -> Unit,
    onSosFolder: (String) -> Unit,
    onSosPrevious: (Int) -> Unit,
    onSegmentSec: (Int) -> Unit,
    onFpsDivisor: (Int) -> Unit,
    onOsd: (RecorderOsdSettings) -> Unit,
    onOsdAccess: () -> Unit,
    onEmergencySave: () -> Unit,
    onRepair: () -> Unit,
) {
    var showFolderDialog by remember { mutableStateOf(false) }
    var showSosFolderDialog by remember { mutableStateOf(false) }
    val internalPath = remember(recorderState.folder) {
        recorderState.folder.startsWith("/sdcard") ||
            recorderState.folder.startsWith("/data") ||
            recorderState.folder.startsWith("/storage/emulated")
    }
    SettingSwitch(
        checked = recorderState.enabled,
        enabled = true,
        title = if (recorderState.runState == RecorderController.RunState.RECORDING) {
            "● Идёт запись"
        } else {
            "Видеорегистратор"
        },
        description = when {
            recorderState.runState == RecorderController.RunState.WAITING_MEDIA &&
                recorderState.message.contains("ошибка носителя") ->
                "Ошибка записи на носитель — смените папку или флешку; запись не идёт, пока носитель снова не заработает"
            recorderState.runState == RecorderController.RunState.WAITING_MEDIA ->
                "Носитель пропал — жду его возвращения, запись продолжится автоматически"
            recorderState.runState == RecorderController.RunState.OVERFLOW ->
                "Нет места: очистите папку или увеличьте квоту"
            else ->
                "Запись включена: стартует сразу после включения и после загрузки ГУ, завершается при его выключении"
        },
        onCheckedChange = onToggle,
    )
    // Results of the switch, SOS and repair show right under it: the tab is long and the
    // bottom of it is usually off screen when the button is pressed.
    if (recorderState.message.isNotBlank()) {
        Text(
            recorderState.message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Text(
        "Пока включён регистратор, штатный AVM принудительно отключён: его нельзя включить " +
            "ни здесь, ни из TBox Monitor, ни командой — до выключения записи.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Автостарт после загрузки ГУ",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        if (accessibilityGranted) {
            "Спецвозможность выдана: Android подключает службу камер сразу после включения ГУ — " +
                "раньше броадкаста BOOT_COMPLETED."
        } else {
            "Спецвозможность не выдана: старт по броадкасту BOOT_COMPLETED. Работает, но позже " +
                "и зависит от загрузки системы."
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(onClick = onAccessibilityAutoGrant, enabled = !accessibilityGranted) {
            Text("Выдать автоматически", style = MaterialTheme.typography.labelLarge)
        }
        Button(onClick = onAccessibilityOpenSettings) {
            Text(
                if (accessibilityGranted) "Открыть спецвозможности" else "Через настройки",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Папка записи",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        recorderState.folder.ifBlank { "не выбрана" },
        style = MaterialTheme.typography.bodyLarge,
        color = if (recorderState.folder.isBlank()) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    )
    if (internalPath) {
        Text(
            "Папка на внутренней памяти ГУ: флеш-память изнашивается и места мало — лучше съёмная флешка",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Button(
        onClick = { showFolderDialog = true },
        enabled = !recorderState.enabled,
    ) {
        Text("Выбрать папку", style = MaterialTheme.typography.labelLarge)
    }
    Text(
        "Камеры (до ${RecorderController.MAX_CAMERAS})",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KnownInputs.all.forEach { camera ->
            FilterChip(
                selected = camera.id in recorderState.inputs,
                onClick = { onInput(camera.id) },
                enabled = !recorderState.enabled,
                label = { Text(camera.title, style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
    val quotaText = "Максимальный размер видео, ГБ (сейчас ${recorderState.quotaGb} ГБ)"
    // Local text so the field can be emptied while typing; only a valid number is saved
    // (clamped to 1–512 by the controller, which then resets the text to the saved value).
    var quotaInput by remember(recorderState.quotaGb) { mutableStateOf(recorderState.quotaGb.toString()) }
    OutlinedTextField(
        value = quotaInput,
        onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(4)
            quotaInput = digits
            digits.toIntOrNull()?.takeIf { it > 0 }?.let(onQuota)
        },
        label = { Text(quotaText) },
        supportingText = if (quotaInput.toIntOrNull()?.takeIf { it > 0 } == null) {
            { Text("Введите число от 1 до 512") }
        } else {
            null
        },
        isError = quotaInput.toIntOrNull()?.takeIf { it > 0 } == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        enabled = !recorderState.enabled,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        "Длина сегмента",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RecorderFiles.SEGMENT_OPTIONS_MS.forEach { optionMs ->
            val sec = (optionMs / 1000L).toInt()
            FilterChip(
                selected = recorderState.segmentSec == sec,
                onClick = { onSegmentSec(sec) },
                enabled = !recorderState.enabled,
                label = {
                    Text(
                        if (sec % 60 == 0) "${sec / 60} мин" else "$sec сек",
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        }
    }
    Text(
        "Частота записи",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RecorderFps.DIVISORS.forEach { divisor ->
            FilterChip(
                selected = recorderState.fpsDivisor == divisor,
                onClick = { onFpsDivisor(divisor) },
                enabled = !recorderState.enabled,
                label = {
                    Text(
                        "${RecorderFps.label(divisor)} кадр/с",
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        }
    }
    Text(
        "Короткие сегменты надёжнее при обрыве питания: незакрытый ролик теряется целиком. " +
            "Изменение применяется с нового сегмента и только при выключенной записи.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    RecorderOsdSection(
        osd = recorderState.osd,
        accessMessage = recorderState.osdAccessMessage,
        accessOk = recorderState.osdAccessOk,
        onOsd = onOsd,
        onOsdAccess = onOsdAccess,
    )
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Аварийное сохранение",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        "Кнопка или команда REC SOS мгновенно закрывает текущие ролики и копирует их вместе с " +
            "предыдущими в отдельную папку. Копии не удаляются ротацией квоты.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "Папка сохранения",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        recorderState.sosFolder.ifBlank { "не выбрана" },
        style = MaterialTheme.typography.bodyLarge,
        color = if (recorderState.sosFolder.isBlank()) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    )
    Button(onClick = { showSosFolderDialog = true }) {
        Text("Выбрать папку сохранения", style = MaterialTheme.typography.labelLarge)
    }
    Text(
        "Предыдущих файлов (0–5, для всех камер)",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (0..5).forEach { count ->
            FilterChip(
                selected = recorderState.sosPrevious == count,
                onClick = { onSosPrevious(count) },
                label = { Text(count.toString(), style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
    Button(
        onClick = onEmergencySave,
        enabled = recorderState.runState == RecorderController.RunState.RECORDING && !recorderState.sosRunning,
    ) {
        Text(
            if (recorderState.sosRunning) "Сохраняю…" else "Аварийно сохранить",
            style = MaterialTheme.typography.labelLarge,
        )
    }
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Восстановление битых роликов",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        "Если питание пропало посреди сегмента, ролик остался без индекса и не открывается. " +
            "Кнопка находит такие файлы в папке записи и пересобирает их в играбельные: " +
            "настройки кодирования берутся из целого ролика той же камеры, поэтому заранее " +
            "запишите хотя бы один целый. Пишущийся сейчас сегмент не трогается.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = onRepair, enabled = !recorderState.repairRunning) {
        Text(
            if (recorderState.repairRunning) "Восстанавливаю…" else "Восстановить битые",
            style = MaterialTheme.typography.labelLarge,
        )
    }
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Занято ${String.format(Locale.US, "%.1f", recorderState.usedBytes / 1_000_000_000.0)} ГБ " +
            "из ${recorderState.quotaGb} ГБ. " +
            "Сегменты по ${recorderState.segmentSec} сек (moov пишется при закрытии), при превышении квоты старейшие удаляются. " +
            "${RecorderFps.label(recorderState.fpsDivisor)} кадр/с, ${RecorderFps.bitRateLabel(recorderState.fpsDivisor)} Мбит/с на камеру; " +
            "без открытого окна камеры граббер копирует только записываемые кадры. " +
            "Запись идёт с коррекциями камеры (вкладка «Камеры»), без поворотов и вырезок пресетов.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (showFolderDialog) {
        RecorderFolderDialog(
            initial = recorderState.folder,
            onDismiss = { showFolderDialog = false },
            onPicked = { path ->
                onFolder(path)
                showFolderDialog = false
            },
        )
    }
    if (showSosFolderDialog) {
        RecorderFolderDialog(
            initial = recorderState.sosFolder,
            onDismiss = { showSosFolderDialog = false },
            onPicked = { path ->
                onSosFolder(path)
                showSosFolderDialog = false
            },
        )
    }
}

/** One-time offer to grant the accessibility-based early autostart when recording is first enabled. */
@Composable
private fun AccessibilityPromptDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onSkip: () -> Unit,
    onAutoGrant: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Автостарт после загрузки ГУ") },
        text = {
            Text(
                "Чтобы регистратор стартовал сразу после включения ГУ, выдайте приложению " +
                    "спецвозможность: Android подключит службу камер раньше броадкаста " +
                    "BOOT_COMPLETED. События экрана служба не читает. «Выдать автоматически» " +
                    "делает это через root-канал mb_daemon, как разрешение на окна. Сделать это " +
                    "можно и позже на вкладке «Регистратор».",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(onClick = onAutoGrant) {
                Text("Выдать автоматически")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpenSettings) {
                    Text("Через настройки")
                }
                TextButton(onClick = onSkip) {
                    Text("Не нужно")
                }
            }
        },
    )
}

/** Built-in folder browser in the app style: storage roots, directory browsing, folder creation. */
@Composable
private fun RecorderFolderDialog(
    initial: String,
    onDismiss: () -> Unit,
    onPicked: (String) -> Unit,
) {
    fun roots(): List<File> {
        val internal = File("/sdcard")
        val list = ArrayList<File>()
        list.add(internal)
        File("/storage").listFiles()?.filter { it.isDirectory }?.forEach { root ->
            // /storage/emulated and /storage/self are symlink aliases of the same internal storage
            if (root.canonicalPath != internal.canonicalPath) list.add(root)
        }
        return list.distinctBy { it.canonicalPath }
    }
    var current by remember {
        mutableStateOf(initial.takeIf { it.isNotBlank() }?.let { File(it) } ?: File("/sdcard"))
    }
    // Listing a slow USB stick must not freeze the dialog: read off the main thread.
    val directories by produceState(initialValue = emptyList<File>(), current) {
        value = withContext(Dispatchers.IO) {
            current.listFiles()?.filter { it.isDirectory && it.canRead() }?.sortedBy { it.name.lowercase() }
                ?: emptyList()
        }
    }
    val storageRoots by produceState(initialValue = emptyList<File>()) {
        value = withContext(Dispatchers.IO) { roots() }
    }
    var newFolderName by remember { mutableStateOf("") }
    // Cleared on every navigation — the message belongs to the directory it failed in.
    var createError by remember(current) { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Папка для записи") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    current.absolutePath,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (createError.isNotBlank()) {
                    Text(
                        createError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (current.absolutePath != "/") {
                    TextButton(onClick = { current = current.parentFile ?: current }) {
                        Text(".. наверх", style = MaterialTheme.typography.labelLarge)
                    }
                }
                storageRoots.forEach { root ->
                    if (root.absolutePath != current.absolutePath) {
                        TextButton(onClick = { current = root }) {
                            Text("→ ${root.absolutePath}", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                directories.forEach { dir ->
                    TextButton(onClick = { current = dir }) {
                        Text(dir.name, style = MaterialTheme.typography.labelLarge)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        label = { Text("новая папка") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        val name = newFolderName.trim()
                        if (name.isNotEmpty()) {
                            val created = File(current, name)
                            if (created.mkdirs() || created.isDirectory) {
                                current = created
                                newFolderName = ""
                            } else {
                                createError = "Не удалось создать «$name» в ${current.absolutePath}: нет прав на запись или имя недопустимо"
                            }
                        }
                    }) {
                        Text("Создать")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onPicked(current.absolutePath) }) {
                Text("Выбрать эту папку")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

@Composable
private fun SettingsTab(
    state: CamdUiState,
    onKeepAvm: (Boolean) -> Unit,
    onShowCloseButton: (Boolean) -> Unit,
    onTapToClose: (Boolean) -> Unit,
) {
    Text(
        "Настройки приложения «Камеры ГУ». Действуют на предпросмотр и на все окна, которые открывают " +
            "другие программы.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "Окна",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    SettingSwitch(
        checked = state.showCloseButton,
        enabled = !state.busy,
        title = "Включить крестик для закрытия окна",
        description = "Кнопка ✕ в углу каждого окна камеры. Применяется к уже открытым окнам сразу.",
        onCheckedChange = onShowCloseButton,
    )
    SettingSwitch(
        checked = state.tapToClose,
        enabled = !state.busy,
        title = "Закрывать окно при нажатии на него",
        description = "Нажатие в любом месте окна закрывает его, зона ✕ работает как раньше.",
        onCheckedChange = onTapToClose,
    )
    if (!state.showCloseButton && !state.tapToClose) {
        Text(
            "Оба переключателя выключены: окно можно закрыть только командой CLOSE " +
                "(например, двойным нажатием плитки в TBox Monitor).",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Камеры и AVM",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    SettingSwitch(
        checked = state.keepAvmStopped,
        enabled = !state.busy,
        title = "Держать штатный AVM отключенным",
        description = "Штатный AVM выключается сразу, а после перезагрузки — через 5 с после старта. " +
            "Выключение опции закрывает сырые окна и сразу включает его.",
        onCheckedChange = onKeepAvm,
    )
}

@Composable
private fun PresetsTab(
    state: CamdUiState,
    onX: (Float) -> Unit,
    onY: (Float) -> Unit,
    onW: (Float) -> Unit,
    onH: (Float) -> Unit,
    onRound: (Boolean) -> Unit,
    onOpenPreset: (String) -> Unit,
    onClosePreset: (Int) -> Unit,
    onEditPreset: (CamdPreset) -> Unit,
    onEditCamera: (Int) -> Unit,
    onDeletePreset: (String) -> Unit,
    onNewPresetName: (String) -> Unit,
    onCreatePreset: () -> Unit,
    onEditRotation: (Int) -> Unit,
    onEditFlipH: (Boolean) -> Unit,
    onEditFlipV: (Boolean) -> Unit,
    onEditDefaultCorrection: (Boolean) -> Unit,
    onEditCorrK1: (Float) -> Unit,
    onEditCorrK2: (Float) -> Unit,
    onEditCorrCx: (Float) -> Unit,
    onEditCorrCy: (Float) -> Unit,
    onEditCorrTiltV: (Float) -> Unit,
    onEditCorrTiltH: (Float) -> Unit,
    onEditCorrPreset: (CamdLensCorrection) -> Unit,
    onResetCorr: () -> Unit,
    onEditCropX: (Float) -> Unit,
    onEditCropY: (Float) -> Unit,
    onEditCropW: (Float) -> Unit,
    onEditCropH: (Float) -> Unit,
    onSavePreset: () -> Unit,
    onCancelEditPreset: () -> Unit,
) {
    Text(
        "Обрезка, поворот и зеркала хранятся в пресете вместе с камерой-источником. " +
            "Параметры окна ниже — только для предпросмотра здесь: в своей программе " +
            "(плитка, автоматизация, DCL) окно задаётся отдельно, а настройки пресета из команды не меняются.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "Окно для предпросмотра",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    FractionSlider("X", state.x, onX)
    FractionSlider("Y", state.y, onY)
    FractionSlider("Ширина", state.w, onW)
    FractionSlider("Высота", state.h, onH)
    SettingSwitch(
        checked = state.round,
        enabled = !state.busy,
        title = "Круглое окно",
        description = "Вписанный круг с прозрачными углами. Форма передаётся в команде (shape=circle), как и окно.",
        onCheckedChange = onRound,
    )
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        "Пресеты",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    state.presets.forEach { preset ->
        val camera = remember(preset.cameraId) { CamdSources.camera(preset.cameraId) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = preset.name +
                    " · " + (camera?.title ?: "камера ${preset.cameraId}") +
                    if (preset.builtin) " (встроенный)" else "",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onOpenPreset(preset.name) }, enabled = !state.busy) {
                Text("Открыть", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = { onClosePreset(preset.cameraId) }, enabled = !state.busy) {
                Text("Закрыть", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = { onEditPreset(preset) }) {
                Text("Настроить", style = MaterialTheme.typography.labelLarge)
            }
            if (!preset.builtin) {
                TextButton(onClick = { onDeletePreset(preset.name) }) {
                    Text("Удалить", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = state.newPresetName,
            onValueChange = onNewPresetName,
            label = { Text("имя: a-z 0-9 _") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onCreatePreset) {
            Text("Создать", style = MaterialTheme.typography.labelLarge)
        }
    }
    state.editingPreset?.let { draft ->
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        Text(
            "Настройка пресета «${draft.name}»" + if (draft.builtin) " (встроенный)" else "",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val draftCamera = remember(draft.cameraId) { CamdSources.camera(draft.cameraId) }
        if (draft.builtin) {
            Text(
                "Источник: ${draftCamera?.title ?: "камера ${draft.cameraId}"} (у встроенного не меняется)",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "Источник (камера)",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CamdSources.allSources().forEach { camera ->
                    FilterChip(
                        selected = draft.cameraId == camera.id,
                        onClick = { onEditCamera(camera.id) },
                        label = { Text(camera.title, style = MaterialTheme.typography.labelLarge) },
                    )
                }
            }
            if (CamdSources.isStock(draft.cameraId)) {
                Text(
                    "Штатный вид: коррекции не действуют, поворот, зеркала и вырезка работают.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text("Поворот  ${draft.rotation}°", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Slider(
            value = draft.rotation.toFloat(),
            onValueChange = { onEditRotation(it.roundToInt()) },
            valueRange = 0f..359f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 90, 180, 270).forEach { degrees ->
                FilterChip(
                    selected = draft.rotation == degrees,
                    onClick = { onEditRotation(degrees) },
                    label = { Text("$degrees°", style = MaterialTheme.typography.labelLarge) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.flipH,
                onClick = { onEditFlipH(!draft.flipH) },
                label = { Text("Зеркало Г", style = MaterialTheme.typography.labelLarge) },
            )
            FilterChip(
                selected = draft.flipV,
                onClick = { onEditFlipV(!draft.flipV) },
                label = { Text("Зеркало В", style = MaterialTheme.typography.labelLarge) },
            )
        }
        SettingSwitch(
            checked = draft.defaultCorrection,
            enabled = !state.busy,
            title = "Коррекции изображения по умолчанию",
            description = "Включено — применяются коррекции камеры-источника (вкладка «Камеры»). " +
                "Выключено — у пресета свои коррекции, настройки камеры для него не используются.",
            onCheckedChange = onEditDefaultCorrection,
        )
        if (draft.defaultCorrection) {
            Text(
                "Используются коррекции камеры " +
                    "${draftCamera?.title ?: "камера ${draft.cameraId}"} " +
                    "с вкладки «Камеры». Правка здесь недоступна.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = draft.correction.isIdentity(),
                    onClick = onResetCorr,
                    label = { Text("Сброс", style = MaterialTheme.typography.labelLarge) },
                )
                FilterChip(
                    selected = draft.correction == CamdLensCorrection.PRESET_MILD_BARREL,
                    onClick = { onEditCorrPreset(CamdLensCorrection.PRESET_MILD_BARREL) },
                    label = { Text("Лёгкая бочка", style = MaterialTheme.typography.labelLarge) },
                )
                FilterChip(
                    selected = draft.correction == CamdLensCorrection.PRESET_STRONG_BARREL,
                    onClick = { onEditCorrPreset(CamdLensCorrection.PRESET_STRONG_BARREL) },
                    label = { Text("Сильная бочка", style = MaterialTheme.typography.labelLarge) },
                )
                FilterChip(
                    selected = draft.correction == CamdLensCorrection.PRESET_MILD_PINCUSHION,
                    onClick = { onEditCorrPreset(CamdLensCorrection.PRESET_MILD_PINCUSHION) },
                    label = { Text("Лёгкая подушка", style = MaterialTheme.typography.labelLarge) },
                )
            }
            RangedSlider("k1", draft.correction.k1, CamdLensCorrection.K_MIN, CamdLensCorrection.K_MAX, onEditCorrK1)
            RangedSlider("k2", draft.correction.k2, CamdLensCorrection.K_MIN, CamdLensCorrection.K_MAX, onEditCorrK2)
            RangedSlider("Центр X", draft.correction.cx, CamdLensCorrection.C_MIN, CamdLensCorrection.C_MAX, onEditCorrCx)
            RangedSlider("Центр Y", draft.correction.cy, CamdLensCorrection.C_MIN, CamdLensCorrection.C_MAX, onEditCorrCy)
            RangedSlider("Тилт В", draft.correction.tiltV, CamdLensCorrection.TILT_MIN, CamdLensCorrection.TILT_MAX, onEditCorrTiltV)
            RangedSlider("Тилт Г", draft.correction.tiltH, CamdLensCorrection.TILT_MIN, CamdLensCorrection.TILT_MAX, onEditCorrTiltH)
        }
        Text(
            "Вырезка — часть кадра после коррекции; растягивается на всё окно.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FractionSlider("Вырезка: слева", draft.crop.x, onEditCropX)
        FractionSlider("Вырезка: сверху", draft.crop.y, onEditCropY)
        RangedSlider("Вырезка: ширина", draft.crop.w, CamdCrop.MIN_SIZE, 1f, onEditCropW)
        RangedSlider("Вырезка: высота", draft.crop.h, CamdCrop.MIN_SIZE, 1f, onEditCropH)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSavePreset, enabled = !state.busy) {
                Text("Сохранить", style = MaterialTheme.typography.labelLarge)
            }
            Button(onClick = onCancelEditPreset) {
                Text("Отмена", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun BackupTab(
    onExport: () -> Unit,
    onImport: () -> Unit,
    onExportPresets: () -> Unit,
    onImportPresets: () -> Unit,
) {
    Text(
        "Экспорт/импорт пресетов: свои и изменённые встроенные пресеты одним JSON-файлом. " +
            "Коррекции, окна и режим AVM не переносятся.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onExportPresets) {
            Text("Экспорт пресетов", style = MaterialTheme.typography.labelLarge)
        }
        Button(onClick = onImportPresets) {
            Text("Импорт пресетов", style = MaterialTheme.typography.labelLarge)
        }
    }
    Text(
        "Полный бэкап: коррекции всех камер (включая тилт), все пресеты и режим AVM одним JSON-файлом.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onExport) {
            Text("Экспорт всего", style = MaterialTheme.typography.labelLarge)
        }
        Button(onClick = onImport) {
            Text("Импорт всего", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun RecorderOsdSection(
    osd: RecorderOsdSettings,
    accessMessage: String,
    accessOk: Boolean,
    onOsd: (RecorderOsdSettings) -> Unit,
    onOsdAccess: () -> Unit,
) {
    Text(
        "Наложение на запись (OSD)",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        "Текст вшивается только в ролик, не в живое окно. Угол — один из четырёх; " +
            "в одном углу сверху вниз: дата → скорость → координаты.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OsdToggleCorner(
        title = "Дата и время",
        description = "Часы ГУ, формат локали устройства",
        enabled = osd.dateEnabled,
        corner = osd.dateCorner,
        onEnabled = { onOsd(osd.copy(dateEnabled = it)) },
        onCorner = { onOsd(osd.copy(dateCorner = it)) },
    )
    OsdToggleCorner(
        title = "Скорость",
        description = "км/ч с TBox Monitor (сигнал car_speed)",
        enabled = osd.speedEnabled,
        corner = osd.speedCorner,
        onEnabled = { onOsd(osd.copy(speedEnabled = it)) },
        onCorner = { onOsd(osd.copy(speedCorner = it)) },
    )
    if (osd.speedEnabled) {
        OsdPollChips(
            label = "Опрос скорости, с",
            selected = osd.speedPollSec,
            onSelect = { onOsd(osd.copy(speedPollSec = it)) },
        )
    }
    OsdToggleCorner(
        title = "Координаты",
        description = "широта/долгота с TBox Monitor (geo_position)",
        enabled = osd.coordsEnabled,
        corner = osd.coordsCorner,
        onEnabled = { onOsd(osd.copy(coordsEnabled = it)) },
        onCorner = { onOsd(osd.copy(coordsCorner = it)) },
    )
    if (osd.coordsEnabled) {
        OsdPollChips(
            label = "Опрос координат, с",
            selected = osd.coordsPollSec,
            onSelect = { onOsd(osd.copy(coordsPollSec = it)) },
        )
    }
    if (osd.needsMonitor) {
        Text(
            accessMessage.ifBlank {
                if (accessOk) {
                    "TBox Monitor подключён"
                } else {
                    "Запрос доступа к TBox Monitor…"
                }
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (accessOk) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Button(
            onClick = onOsdAccess,
            enabled = !accessOk,
        ) {
            Text("Подключить TBox Monitor", style = MaterialTheme.typography.labelLarge)
        }
    }
    Text(
        "Масштаб текста  ${String.format(Locale.US, "%.2f", osd.textScale)}",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Slider(
        value = osd.textScale,
        onValueChange = { onOsd(osd.copy(textScale = it)) },
        valueRange = RecorderOsdPrefs.MIN_TEXT_SCALE..RecorderOsdPrefs.MAX_TEXT_SCALE,
    )
    Text(
        "Цвет текста",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RecorderOsdColors.PRESETS.forEachIndexed { index, argb ->
            val selected = osd.colorIndex == index
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    )
                    .clickable { onOsd(osd.copy(colorIndex = index)) },
            )
        }
    }
    Text(
        "Предпросмотр (чёрный фон, как в ролике)",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp)
            .background(Color.Black)
            .padding(12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = RecorderOsdFormat.previewSample(),
            color = Color(RecorderOsdColors.colorAt(osd.colorIndex)),
            fontSize = (18f * osd.textScale).sp,
            lineHeight = (22f * osd.textScale).sp,
        )
    }
}

@Composable
private fun OsdToggleCorner(
    title: String,
    description: String,
    enabled: Boolean,
    corner: RecorderOsdCorner,
    onEnabled: (Boolean) -> Unit,
    onCorner: (RecorderOsdCorner) -> Unit,
) {
    SettingSwitch(
        checked = enabled,
        enabled = true,
        title = title,
        description = description,
        onCheckedChange = onEnabled,
    )
    if (enabled) {
        Text(
            "Угол",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecorderOsdCorner.entries.forEach { item ->
                FilterChip(
                    selected = corner == item,
                    onClick = { onCorner(item) },
                    label = {
                        Text(
                            when (item) {
                                RecorderOsdCorner.NW -> "↖"
                                RecorderOsdCorner.NE -> "↗"
                                RecorderOsdCorner.SW -> "↙"
                                RecorderOsdCorner.SE -> "↘"
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun OsdPollChips(
    label: String,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(1, 2, 3, 5, 10, 15, 30).forEach { sec ->
            FilterChip(
                selected = selected == sec,
                onClick = { onSelect(sec) },
                label = { Text("$sec", style = MaterialTheme.typography.labelLarge) },
            )
        }
    }
}

@Composable
private fun FractionSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    RangedSlider(label, value, 0f, 1f, onChange)
}

@Composable
private fun RangedSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "$label  ${String.format(Locale.US, "%.3f", value)}",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onChange,
            valueRange = min..max,
        )
    }
}

@Composable
private fun SettingSwitch(
    checked: Boolean,
    enabled: Boolean,
    title: String,
    description: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val titleColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    val descColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge, color = titleColor)
            if (description.isNotBlank()) {
                Text(text = description, style = MaterialTheme.typography.bodyLarge, color = descColor)
            }
        }
    }
}
