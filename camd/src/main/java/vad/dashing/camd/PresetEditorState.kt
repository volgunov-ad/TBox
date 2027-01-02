package vad.dashing.camd

import java.util.concurrent.atomic.AtomicInteger

/**
 * Draft of a preset or a camera correction. Pure logic: crop limits, dirty flag,
 * factory reset, and the look used to redraw a frozen frame.
 */
internal object PresetEditorState {

    enum class Mode { PRESET, CORRECTION }

    enum class Group(val title: String) {
        USER("Свои"),
        FULL("Полный кадр"),
        PART("Части кадра"),
        DCL("DCL"),
        STOCK("Штатные виды"),
    }

    fun groupOf(preset: CamdPreset): Group = when {
        !preset.builtin -> Group.USER
        preset.name.startsWith("full_") -> Group.FULL
        preset.name.startsWith("stock_") -> Group.STOCK
        preset.name.startsWith("dcl_") -> Group.DCL
        else -> Group.PART
    }

    fun displayTitle(preset: CamdPreset): String = TITLES[preset.name] ?: preset.name

    fun commandLine(preset: CamdPreset): String {
        val camera = CamdSources.camera(preset.cameraId)
        val short = camera?.title?.substringAfter(" · ") ?: "камера ${preset.cameraId}"
        return "${preset.name} · ${preset.cameraId} · $short"
    }

    fun grouped(presets: List<CamdPreset>): List<Pair<Group, List<CamdPreset>>> {
        val buckets = Group.entries.associateWith { ArrayList<CamdPreset>() }
        presets.forEach { buckets.getValue(groupOf(it)).add(it) }
        return Group.entries.mapNotNull { group ->
            val items = buckets.getValue(group)
            if (items.isEmpty()) null else group to items
        }
    }

    fun applyCrop(crop: CamdCrop, x: Float = crop.x, y: Float = crop.y, w: Float = crop.w, h: Float = crop.h): CamdCrop =
        CamdCrop.clamp(CamdCrop(x, y, w, h))

    fun isDirty(saved: CamdPreset?, draft: CamdPreset): Boolean {
        if (saved == null) return true
        return saved.cameraId != draft.cameraId ||
            saved.rotation != draft.rotation ||
            saved.flipH != draft.flipH ||
            saved.flipV != draft.flipV ||
            saved.crop != draft.crop ||
            saved.defaultCorrection != draft.defaultCorrection ||
            saved.correction != draft.correction
    }

    fun isLensDirty(saved: CamdLensCorrection, draft: CamdLensCorrection): Boolean = saved != draft

    fun resetDraft(draft: CamdPreset): CamdPreset {
        if (draft.builtin) {
            return CamdBuiltinPresets.byName(draft.name) ?: draft
        }
        return draft.copy(
            rotation = 0,
            flipH = false,
            flipV = false,
            crop = CamdCrop.IDENTITY,
            defaultCorrection = true,
            correction = CamdLensCorrection.IDENTITY,
        )
    }

    fun resolvedLens(
        cameraId: Int,
        defaultCorrection: Boolean,
        own: CamdLensCorrection,
        cameraLens: CamdLensCorrection,
    ): CamdLensCorrection = when {
        CamdSources.isStock(cameraId) -> CamdLensCorrection.IDENTITY
        defaultCorrection -> cameraLens
        else -> own
    }

    fun lookForPreset(
        draft: CamdPreset,
        cameraLens: CamdLensCorrection,
        stockView: CamdStockView?,
        withoutSettings: Boolean,
    ): SnapLook {
        if (withoutSettings) {
            return SnapLook(
                lens = if (CamdSources.isStock(draft.cameraId)) {
                    CamdLensCorrection.IDENTITY
                } else {
                    cameraLens
                },
                stockView = stockView,
            )
        }
        val crop = if (draft.crop.isIdentity()) CamdCrop.IDENTITY else CamdCrop.clamp(draft.crop)
        return SnapLook(
            rotation = draft.rotation,
            flipH = draft.flipH,
            flipV = draft.flipV,
            crop = crop,
            lens = resolvedLens(draft.cameraId, draft.defaultCorrection, draft.correction, cameraLens),
            stockView = stockView,
        )
    }

    fun lookForCorrection(
        cameraId: Int,
        lens: CamdLensCorrection,
        stockView: CamdStockView?,
        withoutSettings: Boolean,
    ): SnapLook = SnapLook(
        lens = when {
            CamdSources.isStock(cameraId) -> CamdLensCorrection.IDENTITY
            withoutSettings -> CamdLensCorrection.IDENTITY
            else -> CamdLensCorrection.clamp(lens)
        },
        stockView = stockView,
    )

    /** Window size is a fraction of the screen, so equal fractions are not a square. */
    fun windowAspect(windowW: Float, windowH: Float, screenW: Int, screenH: Int): Float {
        val width = windowW.coerceAtLeast(0.01f) * screenW.coerceAtLeast(1)
        val height = windowH.coerceAtLeast(0.01f) * screenH.coerceAtLeast(1)
        return width / height
    }

    fun captureErrorText(code: String): String = when (code) {
        "busy" -> "Камера занята"
        "no_signal", "frame_timeout" -> "Нет кадра с камеры. Возможно, её нет в комплектации"
        "stock_cal_missing" -> "На ГУ нет калибровки для этого вида"
        "unknown_input", "unknown_preset" -> "Неизвестная камера"
        "grabber_failed" -> "Не удалось получить кадр"
        "cancelled" -> "Снимок отменён"
        else -> "Нет кадра с камеры. Возможно, её нет в комплектации"
    }

    private val TITLES = mapOf(
        "full_cabin" to "Салон, полный кадр",
        "full_oms" to "OMS, полный кадр",
        "full_dms" to "DMS, полный кадр",
        "full_left" to "Лево, полный кадр",
        "full_right" to "Право, полный кадр",
        "full_front" to "Перед, полный кадр",
        "full_rear" to "Зад, полный кадр",
        "stock_front" to "Штатный вид: перед",
        "stock_right" to "Штатный вид: право",
        "stock_rear" to "Штатный вид: зад",
        "stock_left" to "Штатный вид: лево",
        "stock_wide_front" to "Штатный вид: широкий перед",
        "stock_wide_rear" to "Штатный вид: широкий зад",
        "front_left" to "Перед, левая половина",
        "front_right" to "Перед, правая половина",
        "rear_left" to "Зад, левая половина",
        "rear_right" to "Зад, правая половина",
        "left_top" to "Лево, верхняя половина",
        "left_bottom" to "Лево, нижняя половина",
        "right_top" to "Право, верхняя половина",
        "right_bottom" to "Право, нижняя половина",
        "dcl_left_blind_zone" to "DCL: левая слепая зона",
        "dcl_left_side" to "DCL: левый борт",
        "dcl_right_blind_zone" to "DCL: правая слепая зона",
        "dcl_right_side" to "DCL: правый борт",
        "dcl_front" to "DCL: перед",
        "dcl_rear" to "DCL: зад",
    )
}

/** Latest-wins gate: a slider move bumps [generation]; an older draw is dropped. */
internal class PreviewRenderGate {
    private val generation = AtomicInteger(0)

    fun next(): Int = generation.incrementAndGet()

    fun isCurrent(token: Int): Boolean = token == generation.get()

    fun current(): Int = generation.get()
}

/** Process memory so a singleTask relaunch of MainActivity can offer the unfinished draft. */
internal object PresetEditorMemory {
    data class Held(
        val mode: PresetEditorState.Mode,
        val presetName: String,
        val saved: CamdPreset?,
        val draft: CamdPreset,
        val cameraId: Int,
        val savedLens: CamdLensCorrection,
        val draftLens: CamdLensCorrection,
        val isNew: Boolean,
    ) {
        val dirty: Boolean
            get() = when (mode) {
                PresetEditorState.Mode.PRESET -> PresetEditorState.isDirty(if (isNew) null else saved, draft)
                PresetEditorState.Mode.CORRECTION -> PresetEditorState.isLensDirty(savedLens, draftLens)
            }
    }

    @Volatile
    var held: Held? = null

    @Volatile
    private var discarded = false

    fun beginSession() {
        discarded = false
    }

    fun persist(value: Held) {
        if (!discarded) held = value
    }

    /** «Не сохранять» and a clean Back. Dispose must not put the draft back. */
    fun discard() {
        discarded = true
        held = null
    }

    fun resumeHeld(
        mode: PresetEditorState.Mode,
        presetName: String,
        cameraId: Int,
        explicitResume: Boolean,
        recreated: Boolean,
    ): Held? {
        val current = held ?: return null
        if (current.mode != mode) return null
        if (!explicitResume && !recreated) return null
        val same = when (mode) {
            PresetEditorState.Mode.CORRECTION -> current.cameraId == cameraId
            PresetEditorState.Mode.PRESET -> current.draft.name == presetName
        }
        return if (same) current else null
    }
}
