package vad.dashing.camd

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import vad.dashing.camd.ui.theme.CamdTheme
import vad.dashing.tbox.daynight.rememberIsHeadUnitDarkTheme

class PresetEditorActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val windows = CamdRuntime.windows(this)
        val snaps = CamdRuntime.snaps(this)
        val mode = if (intent.getStringExtra(EXTRA_MODE) == MODE_CORRECTION) {
            PresetEditorState.Mode.CORRECTION
        } else {
            PresetEditorState.Mode.PRESET
        }
        val previewW = intent.getFloatExtra(EXTRA_WINDOW_W, 0.28f).coerceIn(0.05f, 1f)
        val previewH = intent.getFloatExtra(EXTRA_WINDOW_H, 0.28f).coerceIn(0.05f, 1f)
        val screen = resources.displayMetrics
        val windowAspect = PresetEditorState.windowAspect(
            previewW,
            previewH,
            screen.widthPixels,
            screen.heightPixels,
        )
        val presetName = intent.getStringExtra(EXTRA_PRESET_NAME).orEmpty()
        val intentCamera = intent.getIntExtra(EXTRA_CAMERA_ID, if (mode == PresetEditorState.Mode.CORRECTION) 0 else 8)
        val held = PresetEditorMemory.resumeHeld(
            mode = mode,
            presetName = presetName,
            cameraId = intentCamera,
            explicitResume = intent.getBooleanExtra(EXTRA_RESUME, false),
            recreated = savedInstanceState != null,
        )
        PresetEditorMemory.beginSession()

        val initialPreset: CamdPreset
        val savedPreset: CamdPreset?
        val isNew: Boolean
        val cameraId: Int
        val savedLens: CamdLensCorrection
        val draftLens: CamdLensCorrection
        if (held != null) {
            initialPreset = held.draft
            savedPreset = held.saved
            isNew = held.isNew
            cameraId = held.cameraId
            savedLens = held.savedLens
            draftLens = held.draftLens
        } else if (mode == PresetEditorState.Mode.CORRECTION) {
            cameraId = intent.getIntExtra(EXTRA_CAMERA_ID, 0)
            savedLens = windows.lensCorrection(cameraId)
            draftLens = savedLens
            initialPreset = CamdPreset("camera_$cameraId", cameraId)
            savedPreset = initialPreset
            isNew = false
        } else {
            val name = presetName
            isNew = intent.getBooleanExtra(EXTRA_NEW, false)
            val stored = windows.preset(name)
            savedPreset = stored
            initialPreset = stored ?: CamdPreset(name, intentCamera)
            cameraId = initialPreset.cameraId
            savedLens = windows.lensCorrection(cameraId)
            draftLens = savedLens
        }

        setContent {
            CamdTheme(dark = rememberIsHeadUnitDarkTheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    PresetEditorScreen(
                        mode = mode,
                        windows = windows,
                        snaps = snaps,
                        initialDraft = initialPreset,
                        savedPreset = savedPreset,
                        isNew = isNew,
                        initialCameraId = cameraId,
                        initialSavedLens = savedLens,
                        initialDraftLens = draftLens,
                        windowAspect = windowAspect,
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_PRESET_NAME = "preset"
        const val EXTRA_CAMERA_ID = "camera"
        const val EXTRA_NEW = "new"
        const val EXTRA_RESUME = "resume"
        const val EXTRA_WINDOW_W = "window_w"
        const val EXTRA_WINDOW_H = "window_h"
        const val MODE_PRESET = "preset"
        const val MODE_CORRECTION = "correction"

        fun presetIntent(
            context: Context,
            name: String,
            cameraId: Int,
            isNew: Boolean,
            windowW: Float,
            windowH: Float,
            resume: Boolean = false,
        ): Intent = Intent(context, PresetEditorActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_PRESET)
            .putExtra(EXTRA_PRESET_NAME, name)
            .putExtra(EXTRA_CAMERA_ID, cameraId)
            .putExtra(EXTRA_NEW, isNew)
            .putExtra(EXTRA_WINDOW_W, windowW)
            .putExtra(EXTRA_WINDOW_H, windowH)
            .putExtra(EXTRA_RESUME, resume)

        fun correctionIntent(
            context: Context,
            cameraId: Int,
            windowW: Float,
            windowH: Float,
            resume: Boolean = false,
        ): Intent = Intent(context, PresetEditorActivity::class.java)
            .putExtra(EXTRA_MODE, MODE_CORRECTION)
            .putExtra(EXTRA_CAMERA_ID, cameraId)
            .putExtra(EXTRA_WINDOW_W, windowW)
            .putExtra(EXTRA_WINDOW_H, windowH)
            .putExtra(EXTRA_RESUME, resume)
    }
}

@Composable
private fun PresetEditorScreen(
    mode: PresetEditorState.Mode,
    windows: CameraWindows,
    snaps: SnapController,
    initialDraft: CamdPreset,
    savedPreset: CamdPreset?,
    isNew: Boolean,
    initialCameraId: Int,
    initialSavedLens: CamdLensCorrection,
    initialDraftLens: CamdLensCorrection,
    windowAspect: Float,
    onClose: () -> Unit,
) {
    var draft by remember { mutableStateOf(initialDraft) }
    var saved by remember { mutableStateOf(savedPreset) }
    var draftLens by remember { mutableStateOf(initialDraftLens) }
    var savedLens by remember { mutableStateOf(initialSavedLens) }
    var cameraId by remember { mutableStateOf(initialCameraId) }
    var capture by remember { mutableStateOf<PreviewCaptureState>(PreviewCaptureState.Idle) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var withoutSettings by remember { mutableStateOf(false) }
    var windowProportions by remember { mutableStateOf(false) }
    var savedFlash by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf("") }
    var confirmLeave by remember { mutableStateOf(false) }
    var windowOpen by remember { mutableStateOf(false) }
    var openPreset by remember { mutableStateOf("") }
    val preview = remember { PresetPreview(snaps) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val dirty = when (mode) {
        PresetEditorState.Mode.PRESET -> PresetEditorState.isDirty(if (isNew && saved == null) null else saved, draft)
        PresetEditorState.Mode.CORRECTION -> PresetEditorState.isLensDirty(savedLens, draftLens)
    }
    val sourceId = if (mode == PresetEditorState.Mode.CORRECTION) cameraId else draft.cameraId
    val stock = CamdSources.isStock(sourceId)

    fun persistMemory() {
        PresetEditorMemory.persist(
            PresetEditorMemory.Held(
                mode = mode,
                presetName = draft.name,
                saved = saved,
                draft = draft,
                cameraId = cameraId,
                savedLens = savedLens,
                draftLens = draftLens,
                isNew = isNew && saved == null,
            ),
        )
    }

    fun refreshWindowBanner() {
        windowOpen = CamdUiText.openWindowIds(windows.status()).contains(sourceId)
        openPreset = windows.openPresetName(sourceId)
    }

    fun requestCapture() {
        capture = PreviewCaptureState.Capturing
        preview.capture(sourceId) { state ->
            mainHandler.post { capture = state }
        }
    }

    DisposableEffect(Unit) {
        persistMemory()
        refreshWindowBanner()
        onDispose {
            persistMemory()
            preview.close()
            bitmap?.recycle()
        }
    }

    LaunchedEffect(sourceId) {
        persistMemory()
        refreshWindowBanner()
        if (capture !is PreviewCaptureState.Ready ||
            (capture as? PreviewCaptureState.Ready)?.frame?.sourceId != sourceId
        ) {
            bitmap = null
            requestCapture()
        }
    }

    val readyFrame = (capture as? PreviewCaptureState.Ready)?.frame
    LaunchedEffect(readyFrame, draft, draftLens, withoutSettings, mode) {
        val frame = readyFrame ?: return@LaunchedEffect
        val cameraLens = windows.lensCorrection(frame.sourceId)
        val look = if (mode == PresetEditorState.Mode.CORRECTION) {
            PresetEditorState.lookForCorrection(frame.sourceId, draftLens, frame.stockView, withoutSettings)
        } else {
            PresetEditorState.lookForPreset(draft, cameraLens, frame.stockView, withoutSettings)
        }
        preview.render(frame, look) { drawn ->
            mainHandler.post {
                if (drawn == null) return@post
                val previous = bitmap
                bitmap = drawn
                if (previous != null && previous !== drawn) previous.recycle()
            }
        }
    }

    fun save(): Boolean {
        if (mode == PresetEditorState.Mode.CORRECTION) {
            if (stock) return false
            val stored = windows.setLensCorrection(cameraId, draftLens)
            savedLens = stored
            draftLens = stored
            savedFlash = true
            saveError = ""
            persistMemory()
            return true
        }
        val toSave = draft.copy(crop = CamdCrop.clamp(draft.crop))
        val error = if (toSave.builtin) {
            val factory = CamdBuiltinPresets.byName(toSave.name)
            val restored = factory != null &&
                factory.rotation == toSave.rotation &&
                factory.flipH == toSave.flipH &&
                factory.flipV == toSave.flipV &&
                factory.crop == toSave.crop &&
                factory.defaultCorrection == toSave.defaultCorrection &&
                factory.correction == toSave.correction
            val ok = if (restored) {
                windows.resetBuiltinPreset(toSave.name)
            } else {
                windows.saveBuiltinPreset(
                    toSave.name,
                    toSave.rotation,
                    toSave.flipH,
                    toSave.flipV,
                    toSave.crop,
                    toSave.defaultCorrection,
                    toSave.correction,
                )
            }
            if (ok) null else "Не удалось сохранить встроенный пресет"
        } else {
            when (windows.saveUserPreset(toSave)) {
                null -> null
                "bad_name" -> "Имя пресета: строчная латиница, цифры и _, 1–32 символа"
                "name_taken" -> "Такое имя пресета уже занято"
                "unknown_camera" -> "Неизвестная камера"
                else -> "Не удалось сохранить пресет"
            }
        }
        if (error != null) {
            saveError = error
            savedFlash = false
            return false
        }
        windows.applyPresetToWindows(toSave)
        saved = toSave
        draft = toSave
        savedFlash = true
        saveError = ""
        persistMemory()
        return true
    }

    fun leave(saveFirst: Boolean) {
        if (saveFirst && !save()) return
        PresetEditorMemory.discard()
        onClose()
    }

    BackHandler {
        if (dirty) confirmLeave = true else leave(saveFirst = false)
    }

    val title = if (mode == PresetEditorState.Mode.CORRECTION) {
        "Коррекция · ${CamdSources.camera(cameraId)?.title ?: cameraId}"
    } else {
        PresetEditorState.commandLine(draft)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = {
                if (dirty) confirmLeave = true else leave(saveFirst = false)
            }) { Text("←", style = MaterialTheme.typography.titleLarge) }
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                when {
                    saveError.isNotBlank() -> saveError
                    savedFlash && !dirty -> "Сохранено"
                    dirty -> "Не сохранено"
                    else -> ""
                },
                style = MaterialTheme.typography.bodyLarge,
                color = if (saveError.isNotBlank()) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Button(onClick = { save() }, enabled = dirty && !(mode == PresetEditorState.Mode.CORRECTION && stock)) {
                Text("Сохранить", style = MaterialTheme.typography.labelLarge)
            }
        }
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth < 900.dp
            if (stacked) {
                Column(modifier = Modifier.fillMaxSize()) {
                    PreviewPane(
                        capture = capture,
                        bitmap = bitmap,
                        withoutSettings = withoutSettings,
                        windowProportions = windowProportions,
                        windowAspect = windowAspect,
                        windowOpen = windowOpen,
                        openPreset = openPreset,
                        onRefresh = { requestCapture() },
                        onWithoutSettings = { withoutSettings = it },
                        onWindowProportions = { windowProportions = it },
                        onCloseWindow = {
                            Thread {
                                windows.close(sourceId)
                                mainHandler.post { refreshWindowBanner() }
                            }.start()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.45f),
                    )
                    SettingsPane(
                        mode = mode,
                        draft = draft,
                        draftLens = draftLens,
                        stock = stock,
                        onDraft = {
                            draft = it
                            savedFlash = false
                            saveError = ""
                            persistMemory()
                        },
                        onLens = {
                            draftLens = it
                            savedFlash = false
                            saveError = ""
                            persistMemory()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.55f),
                    )
                }
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    PreviewPane(
                        capture = capture,
                        bitmap = bitmap,
                        withoutSettings = withoutSettings,
                        windowProportions = windowProportions,
                        windowAspect = windowAspect,
                        windowOpen = windowOpen,
                        openPreset = openPreset,
                        onRefresh = { requestCapture() },
                        onWithoutSettings = { withoutSettings = it },
                        onWindowProportions = { windowProportions = it },
                        onCloseWindow = {
                            Thread {
                                windows.close(sourceId)
                                mainHandler.post { refreshWindowBanner() }
                            }.start()
                        },
                        modifier = Modifier
                            .weight(1.15f)
                            .fillMaxHeight(),
                    )
                    SettingsPane(
                        mode = mode,
                        draft = draft,
                        draftLens = draftLens,
                        stock = stock,
                        onDraft = {
                            draft = it
                            savedFlash = false
                            saveError = ""
                            persistMemory()
                        },
                        onLens = {
                            draftLens = it
                            savedFlash = false
                            saveError = ""
                            persistMemory()
                        },
                        modifier = Modifier
                            .width(420.dp)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Сохранить изменения?") },
            text = { Text("Черновик ещё не записан.") },
            confirmButton = {
                Button(onClick = {
                    confirmLeave = false
                    leave(saveFirst = true)
                }) { Text("Сохранить") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        confirmLeave = false
                        leave(saveFirst = false)
                    }) { Text("Не сохранять") }
                    TextButton(onClick = { confirmLeave = false }) { Text("Остаться") }
                }
            },
        )
    }
}

@Composable
private fun PreviewPane(
    capture: PreviewCaptureState,
    bitmap: Bitmap?,
    withoutSettings: Boolean,
    windowProportions: Boolean,
    windowAspect: Float,
    windowOpen: Boolean,
    openPreset: String,
    onRefresh: () -> Unit,
    onWithoutSettings: (Boolean) -> Unit,
    onWindowProportions: (Boolean) -> Unit,
    onCloseWindow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(Color.Black)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .fillMaxHeight()
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            when (capture) {
                PreviewCaptureState.Idle, PreviewCaptureState.Capturing -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text("Получаю кадр…", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                PreviewCaptureState.Busy -> {
                    Text("Камера занята", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                }
                is PreviewCaptureState.Failed -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            PresetEditorState.captureErrorText(capture.code),
                            color = Color.White,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Button(onClick = onRefresh) { Text("Повторить") }
                    }
                }
                is PreviewCaptureState.Ready -> {
                    val image = bitmap
                    if (image != null) {
                        val ratio = if (windowProportions) {
                            windowAspect.coerceAtLeast(0.1f)
                        } else {
                            image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f)
                        }
                        val boxRatio = maxWidth / maxHeight.coerceAtLeast(1.dp)
                        val fitted = if (boxRatio > ratio) {
                            Modifier.fillMaxHeight().aspectRatio(ratio)
                        } else {
                            Modifier.fillMaxWidth().aspectRatio(ratio)
                        }
                        Image(
                            bitmap = image.asImageBitmap(),
                            contentDescription = "Кадр",
                            contentScale = if (windowProportions) ContentScale.FillBounds else ContentScale.Fit,
                            modifier = fitted,
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
            }
        }
        val stamp = (capture as? PreviewCaptureState.Ready)?.frame?.timeMs
        if (stamp != null) {
            Text(
                "Снимок " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(stamp)),
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRefresh) { Text("Обновить кадр") }
            FilterChip(
                selected = withoutSettings,
                onClick = { onWithoutSettings(!withoutSettings) },
                label = { Text("Без настроек") },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Пропорции:", color = Color.White, style = MaterialTheme.typography.bodyLarge)
            FilterChip(
                selected = !windowProportions,
                onClick = { onWindowProportions(false) },
                label = { Text("кадр") },
            )
            FilterChip(
                selected = windowProportions,
                onClick = { onWindowProportions(true) },
                label = { Text("окно") },
            )
        }
        if (windowOpen) {
            Text(
                if (openPreset.isNotBlank()) "Окно камеры открыто ($openPreset)" else "Окно камеры открыто",
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(onClick = onCloseWindow) { Text("Закрыть окно") }
        }
    }
}

@Composable
private fun SettingsPane(
    mode: PresetEditorState.Mode,
    draft: CamdPreset,
    draftLens: CamdLensCorrection,
    stock: Boolean,
    onDraft: (CamdPreset) -> Unit,
    onLens: (CamdLensCorrection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (mode == PresetEditorState.Mode.CORRECTION) {
            Text(
                "Действует на все окна этой камеры и на запись",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stock) {
                Text(
                    "У штатного вида коррекции не действуют",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                LensSliders(draftLens, onLens)
            }
            return
        }
        if (!draft.builtin) {
            Text("Источник", style = MaterialTheme.typography.titleLarge)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CamdSources.allSources().forEach { camera ->
                    FilterChip(
                        selected = draft.cameraId == camera.id,
                        onClick = { onDraft(draft.copy(cameraId = camera.id)) },
                        label = { Text(camera.title, style = MaterialTheme.typography.labelLarge) },
                    )
                }
            }
        }
        Text("Поворот  ${draft.rotation}°", style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = draft.rotation.toFloat(),
            onValueChange = { onDraft(draft.copy(rotation = CamdPreset.normalizeRotation(it.roundToInt()))) },
            valueRange = 0f..359f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 90, 180, 270).forEach { degrees ->
                FilterChip(
                    selected = draft.rotation == degrees,
                    onClick = { onDraft(draft.copy(rotation = degrees)) },
                    label = { Text("$degrees", style = MaterialTheme.typography.labelLarge) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.flipH,
                onClick = { onDraft(draft.copy(flipH = !draft.flipH)) },
                label = { Text("Зеркало Г", style = MaterialTheme.typography.labelLarge) },
            )
            FilterChip(
                selected = draft.flipV,
                onClick = { onDraft(draft.copy(flipV = !draft.flipV)) },
                label = { Text("Зеркало В", style = MaterialTheme.typography.labelLarge) },
            )
        }
        Text("Вырезка", style = MaterialTheme.typography.titleLarge)
        EditorFraction("слева", draft.crop.x) {
            onDraft(draft.copy(crop = PresetEditorState.applyCrop(draft.crop, x = it)))
        }
        EditorFraction("сверху", draft.crop.y) {
            onDraft(draft.copy(crop = PresetEditorState.applyCrop(draft.crop, y = it)))
        }
        EditorRanged("ширина", draft.crop.w, CamdCrop.MIN_SIZE, 1f) {
            onDraft(draft.copy(crop = PresetEditorState.applyCrop(draft.crop, w = it)))
        }
        EditorRanged("высота", draft.crop.h, CamdCrop.MIN_SIZE, 1f) {
            onDraft(draft.copy(crop = PresetEditorState.applyCrop(draft.crop, h = it)))
        }
        Text("Коррекция", style = MaterialTheme.typography.titleLarge)
        if (stock) {
            Text(
                "У штатного вида коррекции не действуют",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = draft.defaultCorrection,
                    onClick = { onDraft(draft.copy(defaultCorrection = true)) },
                    label = { Text("как у камеры", style = MaterialTheme.typography.labelLarge) },
                )
                FilterChip(
                    selected = !draft.defaultCorrection,
                    onClick = { onDraft(draft.copy(defaultCorrection = false)) },
                    label = { Text("своя", style = MaterialTheme.typography.labelLarge) },
                )
            }
            if (!draft.defaultCorrection) {
                LensSliders(draft.correction) { onDraft(draft.copy(correction = it)) }
            }
        }
        Button(onClick = { onDraft(PresetEditorState.resetDraft(draft)) }) {
            Text("Сбросить всё", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun LensSliders(lens: CamdLensCorrection, onLens: (CamdLensCorrection) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = lens.isIdentity(),
            onClick = { onLens(CamdLensCorrection.IDENTITY) },
            label = { Text("Сброс", style = MaterialTheme.typography.labelLarge) },
        )
        FilterChip(
            selected = lens == CamdLensCorrection.PRESET_MILD_BARREL,
            onClick = { onLens(CamdLensCorrection.PRESET_MILD_BARREL) },
            label = { Text("Лёгкая бочка", style = MaterialTheme.typography.labelLarge) },
        )
        FilterChip(
            selected = lens == CamdLensCorrection.PRESET_STRONG_BARREL,
            onClick = { onLens(CamdLensCorrection.PRESET_STRONG_BARREL) },
            label = { Text("Сильная бочка", style = MaterialTheme.typography.labelLarge) },
        )
        FilterChip(
            selected = lens == CamdLensCorrection.PRESET_MILD_PINCUSHION,
            onClick = { onLens(CamdLensCorrection.PRESET_MILD_PINCUSHION) },
            label = { Text("Лёгкая подушка", style = MaterialTheme.typography.labelLarge) },
        )
    }
    EditorRanged("k1", lens.k1, CamdLensCorrection.K_MIN, CamdLensCorrection.K_MAX) {
        onLens(CamdLensCorrection.clamp(lens.copy(k1 = it)))
    }
    EditorRanged("k2", lens.k2, CamdLensCorrection.K_MIN, CamdLensCorrection.K_MAX) {
        onLens(CamdLensCorrection.clamp(lens.copy(k2 = it)))
    }
    EditorRanged("Центр X", lens.cx, CamdLensCorrection.C_MIN, CamdLensCorrection.C_MAX) {
        onLens(CamdLensCorrection.clamp(lens.copy(cx = it)))
    }
    EditorRanged("Центр Y", lens.cy, CamdLensCorrection.C_MIN, CamdLensCorrection.C_MAX) {
        onLens(CamdLensCorrection.clamp(lens.copy(cy = it)))
    }
    EditorRanged("Тилт В", lens.tiltV, CamdLensCorrection.TILT_MIN, CamdLensCorrection.TILT_MAX) {
        onLens(CamdLensCorrection.clamp(lens.copy(tiltV = it)))
    }
    EditorRanged("Тилт Г", lens.tiltH, CamdLensCorrection.TILT_MIN, CamdLensCorrection.TILT_MAX) {
        onLens(CamdLensCorrection.clamp(lens.copy(tiltH = it)))
    }
}

@Composable
private fun EditorFraction(label: String, value: Float, onChange: (Float) -> Unit) {
    EditorRanged(label, value, 0f, 1f, onChange)
}

@Composable
private fun EditorRanged(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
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
