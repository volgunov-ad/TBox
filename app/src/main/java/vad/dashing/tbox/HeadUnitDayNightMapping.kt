package vad.dashing.tbox

import android.os.Build
import vad.dashing.tbox.mbcan.UniversalCanRepository
import vad.dashing.tbox.daynight.HeadUnitDayNightMapping as SharedDayNight

/**
 * Pure mapping + Settings key names for head-unit day/night (A9 mbCAN vs A10 Adayo).
 * App contract stays `theme = 1` light, `theme = 2` dark.
 *
 * Key names and effective-theme math live in shared
 * [vad.dashing.tbox.daynight.HeadUnitDayNightMapping] (also used by `:camd` / `:mqtt` / `:store`).
 * This facade adds Mode mapping, write-related Adayo constants, and CAN-based stack selection.
 *
 * Naming note: in this project «Android 10» means the Adayo/VHAL head-unit stack.
 * Stock UI may show [Build.VERSION.RELEASE] as `10` while [Build.VERSION.SDK_INT] is still
 * API 28 (Pie) — see [docs/CAN_BACKENDS_RU.md].
 */
object HeadUnitDayNightMapping {
    // --- A9 (mbCAN) ---
    const val A9_NIGHT_MODE_AUTO_KEY = SharedDayNight.A9_NIGHT_MODE_AUTO_KEY
    const val A9_DAY_NIGHT_STATUS_KEY = SharedDayNight.A9_DAY_NIGHT_STATUS_KEY

    const val A9_NIGHT_MODE_LIGHT_MANUAL = SharedDayNight.A9_NIGHT_MODE_LIGHT_MANUAL
    const val A9_NIGHT_MODE_AUTO = SharedDayNight.A9_NIGHT_MODE_AUTO
    const val A9_NIGHT_MODE_DARK_MANUAL = SharedDayNight.A9_NIGHT_MODE_DARK_MANUAL

    const val THEME_LIGHT = SharedDayNight.THEME_LIGHT
    const val THEME_DARK = SharedDayNight.THEME_DARK

    // --- A10 (Adayo) ---
    const val A10_SKIN_KEY = SharedDayNight.A10_SKIN_KEY
    const val A10_AUTO_SKIN_KEY = SharedDayNight.A10_AUTO_SKIN_KEY

    /** Day skin (stock ThemeHelper.DAY_SKIN / LightFragment). */
    const val A10_SKIN_DAY = SharedDayNight.A10_SKIN_DAY
    /** Night skin (stock ThemeHelper.NIGHT_SKIN; Launcher getSkin default). */
    const val A10_SKIN_NIGHT = SharedDayNight.A10_SKIN_NIGHT

    const val A10_AUTO_SKIN_OFF = SharedDayNight.A10_AUTO_SKIN_OFF
    const val A10_AUTO_SKIN_ON = SharedDayNight.A10_AUTO_SKIN_ON

    const val A10_SET_THEME_ACTION = "com.adayo.launcher.SET_THEME"
    const val A10_LAUNCHER_PACKAGE = "com.adayo.launcher"
    const val A10_AUTO_THEME_BROADCAST = "com.adayo.auto.theme"
    const val A10_SET_THEME_EXTRA_SKIN = "skin"

    /**
     * When non-null, overrides [usesAdayoKeys] (unit tests). Production always leaves this null.
     */
    @Volatile
    internal var usesAdayoKeysOverride: Boolean? = null

    /**
     * Prefer selected [HeadUnitCanMode.Android10Vhal] over [Build.VERSION.SDK_INT]:
     * Adayo HUs often keep API 28 while advertising RELEASE=10 in factory/system UI.
     *
     * Satellite apps without CAN use [SharedDayNight.detectSettingsStack] (Settings key presence).
     */
    fun usesAdayoKeys(): Boolean {
        usesAdayoKeysOverride?.let { return it }
        if (UniversalCanRepository.mode.value == HeadUnitCanMode.Android10Vhal) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }

    fun modeFromA9(nightModeAuto: Int, dayNightStatus: Int): HeadUnitDayNightRepository.Mode {
        return when (nightModeAuto) {
            A9_NIGHT_MODE_LIGHT_MANUAL -> HeadUnitDayNightRepository.Mode.LightManual
            A9_NIGHT_MODE_DARK_MANUAL -> HeadUnitDayNightRepository.Mode.DarkManual
            else -> if (normalizeTheme(dayNightStatus) == THEME_DARK) {
                HeadUnitDayNightRepository.Mode.DarkAuto
            } else {
                HeadUnitDayNightRepository.Mode.LightAuto
            }
        }
    }

    /**
     * @param autoSkin `auto_skin`: 1 = auto, 0 = manual
     * @param skin `adayo_skin`: 1 = day, 2 = night (0 / other → night default)
     */
    fun modeFromA10(autoSkin: Int, skin: Int): HeadUnitDayNightRepository.Mode {
        val dark = normalizeA10Skin(skin) == THEME_DARK
        val auto = autoSkin == A10_AUTO_SKIN_ON
        return when {
            auto && dark -> HeadUnitDayNightRepository.Mode.DarkAuto
            auto && !dark -> HeadUnitDayNightRepository.Mode.LightAuto
            !auto && dark -> HeadUnitDayNightRepository.Mode.DarkManual
            else -> HeadUnitDayNightRepository.Mode.LightManual
        }
    }

    /** Effective Material/wallpaper theme: 1 light, 2 dark. */
    fun effectiveThemeFromA9(nightModeAuto: Int, dayNightStatus: Int): Int =
        SharedDayNight.effectiveThemeFromA9(nightModeAuto, dayNightStatus)

    fun effectiveThemeFromA10(skin: Int): Int = SharedDayNight.effectiveThemeFromA10(skin)

    fun normalizeTheme(raw: Int): Int = SharedDayNight.normalizeTheme(raw)

    /** Launcher defaults missing/0 skin to night (2). */
    fun normalizeA10Skin(raw: Int): Int = SharedDayNight.normalizeA10Skin(raw)

    fun nextManualSkinForToggle(mode: HeadUnitDayNightRepository.Mode): Int {
        return when (mode) {
            HeadUnitDayNightRepository.Mode.LightManual,
            HeadUnitDayNightRepository.Mode.LightAuto,
            -> A10_SKIN_NIGHT
            HeadUnitDayNightRepository.Mode.DarkManual,
            HeadUnitDayNightRepository.Mode.DarkAuto,
            -> A10_SKIN_DAY
        }
    }

    fun nextA9ManualAutoValue(mode: HeadUnitDayNightRepository.Mode): Int {
        return when (mode) {
            HeadUnitDayNightRepository.Mode.LightManual,
            HeadUnitDayNightRepository.Mode.LightAuto,
            -> A9_NIGHT_MODE_DARK_MANUAL
            HeadUnitDayNightRepository.Mode.DarkManual,
            HeadUnitDayNightRepository.Mode.DarkAuto,
            -> A9_NIGHT_MODE_LIGHT_MANUAL
        }
    }
}
