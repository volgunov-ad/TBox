package vad.dashing.camd

import android.content.SharedPreferences

/**
 * Named rot / flip / crop bundle for one camera. Built-ins are editable but never
 * deleted or renamed; user presets are freely managed. The name is the API address
 * (OPEN preset=<name>), so names are globally unique across all cameras.
 *
 * defaultCorrection = true resolves lens corrections from the source camera prefs
 * at OPEN time; false uses the correction values frozen inside the preset.
 */
data class CamdPreset(
    val name: String,
    val cameraId: Int,
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val crop: CamdCrop = CamdCrop.IDENTITY,
    val defaultCorrection: Boolean = true,
    val correction: CamdLensCorrection = CamdLensCorrection.IDENTITY,
    val builtin: Boolean = false,
) {
    companion object {
        const val NAME_MAX = 32
        private val NAME_REGEX = Regex("^[a-z0-9_]{1,32}$")

        fun isValidName(name: String): Boolean = NAME_REGEX.matches(name)

        fun normalizeRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360
    }
}

object CamdBuiltinPresets {
    val all: List<CamdPreset> = listOf(
        full("full_cabin", 0),
        full("full_oms", 1),
        full("full_dms", 3),
        full("full_left", 4),
        full("full_right", 5),
        full("full_front", 8),
        full("full_rear", 9),
        full("stock_front", 40),
        full("stock_right", 41),
        full("stock_rear", 42),
        full("stock_left", 43),
        full("stock_wide_front", 44),
        full("stock_wide_rear", 45),
        CamdPreset("front_left", 8, crop = CamdCrop(0f, 0f, 0.5f, 1f), builtin = true),
        CamdPreset("front_right", 8, crop = CamdCrop(0.5f, 0f, 0.5f, 1f), builtin = true),
        CamdPreset("rear_left", 9, crop = CamdCrop(0f, 0f, 0.5f, 1f), builtin = true),
        CamdPreset("rear_right", 9, crop = CamdCrop(0.5f, 0f, 0.5f, 1f), builtin = true),
        CamdPreset("left_top", 4, rotation = 90, crop = CamdCrop(0f, 0f, 1f, 0.5f), builtin = true),
        CamdPreset("left_bottom", 4, rotation = 90, crop = CamdCrop(0f, 0.5f, 1f, 0.5f), builtin = true),
        CamdPreset("right_top", 5, rotation = 270, crop = CamdCrop(0f, 0f, 1f, 0.5f), builtin = true),
        CamdPreset("right_bottom", 5, rotation = 270, crop = CamdCrop(0f, 0.5f, 1f, 0.5f), builtin = true),
        // DCL factory defaults (from HU export camd_settings_20261124_111801).
        CamdPreset(
            "dcl_left_blind_zone",
            9,
            rotation = 339,
            flipH = true,
            crop = CamdCrop(0.4271f, 0.0801f, 0.508f, 0.8094f),
            defaultCorrection = false,
            correction = CamdLensCorrection(
                k1 = -1f,
                k2 = 0.9858f,
                cx = 0.1176f,
                cy = -0.0332f,
                tiltV = -0.1765f,
                tiltH = -0.06641f,
            ),
            builtin = true,
        ),
        CamdPreset(
            "dcl_left_side",
            4,
            rotation = 90,
            crop = CamdCrop(0f, 0f, 0.9926f, 0.9929f),
            defaultCorrection = false,
            correction = CamdLensCorrection(
                k1 = -1f,
                k2 = 1f,
                cx = 0.2464f,
                cy = 0.1601f,
                tiltV = -0.004904f,
                tiltH = 0.003495f,
            ),
            builtin = true,
        ),
        CamdPreset(
            "dcl_right_blind_zone",
            9,
            rotation = 11,
            flipH = true,
            crop = CamdCrop(0f, 0.1203f, 0.433f, 0.6263f),
            defaultCorrection = false,
            correction = CamdLensCorrection(
                k1 = -0.8268f,
                k2 = 0.7009f,
                cx = 0.2456f,
                cy = 0.04415f,
                tiltV = 0.2327f,
                tiltH = -0.3409f,
            ),
            builtin = true,
        ),
        CamdPreset(
            "dcl_right_side",
            5,
            rotation = 280,
            crop = CamdCrop(0f, 0f, 0.9923f, 0.9939f),
            defaultCorrection = false,
            correction = CamdLensCorrection(
                k1 = -0.8321f,
                k2 = 0.9877f,
                cx = -0.04787f,
                cy = 0.1026f,
                tiltV = -0.01881f,
                tiltH = -0.1662f,
            ),
            builtin = true,
        ),
        // Trailing export fragments (same values as overridden full_front / full_rear).
        CamdPreset(
            "dcl_front",
            8,
            crop = CamdCrop(0f, 0f, 0.9941999912261963f, 0.7436000108718872f),
            defaultCorrection = false,
            correction = CamdLensCorrection(
                k1 = -0.8552405834197998f,
                k2 = 0.744962215423584f,
                cx = -0.023818425834178925f,
                cy = 0.24563753604888916f,
                tiltV = 0.05140483379364014f,
                tiltH = 0.026158928871154785f,
            ),
            builtin = true,
        ),
        CamdPreset(
            "dcl_rear",
            9,
            flipH = true,
            crop = CamdCrop(0f, 0f, 0.9936000108718872f, 0.9944999814033508f),
            defaultCorrection = false,
            correction = CamdLensCorrection(
                k1 = -1f,
                k2 = 0.9838429689407349f,
                cx = -0.021876446902751923f,
                cy = -0.04323837161064148f,
                tiltV = -0.223419189453125f,
                tiltH = -0.024627089500427246f,
            ),
            builtin = true,
        ),
    )

    fun byName(name: String): CamdPreset? = all.firstOrNull { it.name == name }

    private fun full(name: String, cameraId: Int) = CamdPreset(name, cameraId, builtin = true)
}

object CamdPresetStore {
    private const val KEY = "presets_json"

    fun all(prefs: SharedPreferences): List<CamdPreset> {
        val stored = readStored(prefs)
        val builtins = CamdBuiltinPresets.all.map { definition ->
            stored.overrides.firstOrNull { it.name == definition.name }?.let { saved ->
                definition.copy(
                    rotation = saved.rotation,
                    flipH = saved.flipH,
                    flipV = saved.flipV,
                    crop = saved.crop,
                    defaultCorrection = saved.defaultCorrection,
                    correction = saved.correction,
                )
            } ?: definition
        }
        val users = stored.user
            .filter { CamdBuiltinPresets.byName(it.name) == null }
            .map { it.copy(builtin = false) }
            .sortedBy { it.name }
        return builtins + users
    }

    fun byName(prefs: SharedPreferences, name: String): CamdPreset? =
        all(prefs).firstOrNull { it.name == name }

    /** Saves a user preset. Returns an error token or null on success. */
    fun saveUser(prefs: SharedPreferences, preset: CamdPreset): String? {
        if (!CamdPreset.isValidName(preset.name)) return "bad_name"
        if (!CamdSources.isKnown(preset.cameraId)) return "unknown_camera"
        val entry = preset.copy(
            rotation = CamdPreset.normalizeRotation(preset.rotation),
            crop = CamdCrop.clamp(preset.crop),
            correction = CamdLensCorrection.clamp(preset.correction),
            builtin = false,
        )
        val stored = readStored(prefs)
        val replacing = stored.user.any { it.name == entry.name }
        if (!replacing && CamdBuiltinPresets.byName(entry.name) != null) return "name_taken"
        val users = stored.user.filterNot { it.name == entry.name } + entry
        writeStored(prefs, stored.copy(user = users))
        return null
    }

    fun deleteUser(prefs: SharedPreferences, name: String): Boolean {
        val stored = readStored(prefs)
        if (stored.user.none { it.name == name }) return false
        writeStored(prefs, stored.copy(user = stored.user.filterNot { it.name == name }))
        return true
    }

    /** Persists user edits of a built-in preset; name and camera stay fixed. */
    fun saveBuiltinOverride(
        prefs: SharedPreferences,
        name: String,
        rotation: Int,
        flipH: Boolean,
        flipV: Boolean,
        crop: CamdCrop,
        defaultCorrection: Boolean,
        correction: CamdLensCorrection,
    ): Boolean {
        val definition = CamdBuiltinPresets.byName(name) ?: return false
        val entry = definition.copy(
            rotation = CamdPreset.normalizeRotation(rotation),
            flipH = flipH,
            flipV = flipV,
            crop = CamdCrop.clamp(crop),
            defaultCorrection = defaultCorrection,
            correction = CamdLensCorrection.clamp(correction),
        )
        val stored = readStored(prefs)
        val overrides = stored.overrides.filterNot { it.name == name } + entry
        writeStored(prefs, stored.copy(overrides = overrides))
        return true
    }

    /** Drops user edits of a built-in preset so [all] returns the factory definition. */
    fun resetBuiltinOverride(prefs: SharedPreferences, name: String): Boolean {
        if (CamdBuiltinPresets.byName(name) == null) return false
        val stored = readStored(prefs)
        if (stored.overrides.none { it.name == name }) return true
        writeStored(prefs, stored.copy(overrides = stored.overrides.filterNot { it.name == name }))
        return true
    }

    internal fun encodePreset(preset: CamdPreset): CamdJson = CamdJson.obj(
        listOf(
            "name" to CamdJson.str(preset.name),
            "camera" to CamdJson.num(preset.cameraId),
            "rotation" to CamdJson.num(preset.rotation),
            "flipH" to CamdJson.bool(preset.flipH),
            "flipV" to CamdJson.bool(preset.flipV),
            "cropX" to CamdJson.num(preset.crop.x),
            "cropY" to CamdJson.num(preset.crop.y),
            "cropW" to CamdJson.num(preset.crop.w),
            "cropH" to CamdJson.num(preset.crop.h),
            "defCorr" to CamdJson.bool(preset.defaultCorrection),
            "corrK1" to CamdJson.num(preset.correction.k1),
            "corrK2" to CamdJson.num(preset.correction.k2),
            "corrCx" to CamdJson.num(preset.correction.cx),
            "corrCy" to CamdJson.num(preset.correction.cy),
            "corrTiltV" to CamdJson.num(preset.correction.tiltV),
            "corrTiltH" to CamdJson.num(preset.correction.tiltH),
        )
    )

    internal fun decodePreset(value: CamdJson, builtinDefault: Boolean): CamdPreset? {
        val fields = value.asObj() ?: return null
        val name = fields["name"]?.asStr() ?: return null
        if (!CamdPreset.isValidName(name)) return null
        val camera = fields["camera"]?.asInt() ?: return null
        if (!CamdSources.isKnown(camera)) return null
        val crop = CamdCrop.clamp(
            CamdCrop(
                x = fields["cropX"]?.asNum()?.toFloat() ?: 0f,
                y = fields["cropY"]?.asNum()?.toFloat() ?: 0f,
                w = fields["cropW"]?.asNum()?.toFloat() ?: 1f,
                h = fields["cropH"]?.asNum()?.toFloat() ?: 1f,
            )
        )
        // Entries saved before per-preset corrections default to camera corrections.
        val correction = CamdLensCorrection.clamp(
            CamdLensCorrection(
                k1 = fields["corrK1"]?.asNum()?.toFloat() ?: 0f,
                k2 = fields["corrK2"]?.asNum()?.toFloat() ?: 0f,
                cx = fields["corrCx"]?.asNum()?.toFloat() ?: 0f,
                cy = fields["corrCy"]?.asNum()?.toFloat() ?: 0f,
                tiltV = fields["corrTiltV"]?.asNum()?.toFloat() ?: 0f,
                tiltH = fields["corrTiltH"]?.asNum()?.toFloat() ?: 0f,
            )
        )
        return CamdPreset(
            name = name,
            cameraId = camera,
            rotation = CamdPreset.normalizeRotation(fields["rotation"]?.asInt() ?: 0),
            flipH = fields["flipH"]?.asBool() ?: false,
            flipV = fields["flipV"]?.asBool() ?: false,
            crop = crop,
            defaultCorrection = fields["defCorr"]?.asBool() ?: true,
            correction = correction,
            builtin = builtinDefault,
        )
    }

    private data class Stored(val user: List<CamdPreset>, val overrides: List<CamdPreset>)

    private fun readStored(prefs: SharedPreferences): Stored {
        val text = prefs.getString(KEY, null) ?: return Stored(emptyList(), emptyList())
        val root = CamdJson.parse(text) ?: return Stored(emptyList(), emptyList())
        val fields = root.asObj() ?: return Stored(emptyList(), emptyList())
        val user = fields["user"]?.asArr()?.mapNotNull { decodePreset(it, builtinDefault = false) } ?: emptyList()
        val overrides = fields["builtin"]?.asArr()?.mapNotNull { decodePreset(it, builtinDefault = true) } ?: emptyList()
        return Stored(user, overrides)
    }

    private fun writeStored(prefs: SharedPreferences, stored: Stored) {
        val json = CamdJson.obj(
            listOf(
                "user" to CamdJson.arr(stored.user.map { encodePreset(it) }),
                "builtin" to CamdJson.arr(stored.overrides.map { encodePreset(it) }),
            )
        )
        prefs.edit().putString(KEY, CamdJson.write(json)).apply()
    }
}
