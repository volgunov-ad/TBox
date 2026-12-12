package vad.dashing.tbox.daynight

import android.content.ContentResolver
import android.os.Build
import android.provider.Settings

/**
 * Pure mapping + Settings key names for head-unit day/night (A9 mbCAN vs A10 Adayo).
 * App contract stays `theme = 1` light, `theme = 2` dark.
 *
 * Read-only companion for satellite apps (`:camd`, `:mqtt`, `:store`). TBM keeps write /
 * follow-toggle / CAN-based stack selection in [vad.dashing.tbox.HeadUnitDayNightMapping].
 *
 * Naming note: in this project «Android 10» means the Adayo/VHAL head-unit stack.
 * Stock UI may show [Build.VERSION.RELEASE] as `10` while [Build.VERSION.SDK_INT] is still
 * API 28 (Pie) — see docs/CAN_BACKENDS_RU.md.
 */
object HeadUnitDayNightMapping {
    // --- A9 (mbCAN) ---
    const val A9_NIGHT_MODE_AUTO_KEY = "com.mb.provider.night_mode_auto"
    const val A9_DAY_NIGHT_STATUS_KEY = "DAY_NIGHT_STATUS"

    const val A9_NIGHT_MODE_LIGHT_MANUAL = 0
    const val A9_NIGHT_MODE_AUTO = 1
    const val A9_NIGHT_MODE_DARK_MANUAL = 2

    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    // --- A10 (Adayo) ---
    const val A10_SKIN_KEY = "adayo_skin"
    const val A10_AUTO_SKIN_KEY = "auto_skin"

    /** Day skin (stock ThemeHelper.DAY_SKIN / LightFragment). */
    const val A10_SKIN_DAY = 1
    /** Night skin (stock ThemeHelper.NIGHT_SKIN; Launcher getSkin default). */
    const val A10_SKIN_NIGHT = 2

    const val A10_AUTO_SKIN_OFF = 0
    const val A10_AUTO_SKIN_ON = 1

    enum class SettingsStack {
        A9,
        Adayo,
    }

    /**
     * When non-null, overrides [detectSettingsStack] (unit tests). Production leaves this null.
     */
    @Volatile
    var settingsStackOverride: SettingsStack? = null

    /**
     * Detect A9 vs Adayo without CAN / UniversalCanRepository.
     *
     * Presence must not use `getInt(key, default)` — that cannot tell “key missing” from
     * “key equals default”. Prefer [Settings.Global.getString] / [Settings.System.getString],
     * and fall back to `getInt(key)` (throws [Settings.SettingNotFoundException] when absent)
     * so Robolectric and real HUs agree after `putInt`. When Adayo keys are present, they win
     * even if A9 keys also exist. When neither is set, fall back to SDK ≥ Q → Adayo.
     */
    fun detectSettingsStack(resolver: ContentResolver): SettingsStack {
        settingsStackOverride?.let { return it }
        val adayoPresent =
            globalKeyPresent(resolver, A10_SKIN_KEY) ||
                globalKeyPresent(resolver, A10_AUTO_SKIN_KEY)
        if (adayoPresent) return SettingsStack.Adayo

        val a9Present =
            globalKeyPresent(resolver, A9_NIGHT_MODE_AUTO_KEY) ||
                systemKeyPresent(resolver, A9_DAY_NIGHT_STATUS_KEY)
        if (a9Present) return SettingsStack.A9

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            SettingsStack.Adayo
        } else {
            SettingsStack.A9
        }
    }

    /** Effective Material theme from A9 keys: 1 light, 2 dark. */
    fun effectiveThemeFromA9(nightModeAuto: Int, dayNightStatus: Int): Int {
        return when (nightModeAuto) {
            A9_NIGHT_MODE_LIGHT_MANUAL -> THEME_LIGHT
            A9_NIGHT_MODE_DARK_MANUAL -> THEME_DARK
            else -> normalizeTheme(dayNightStatus)
        }
    }

    fun effectiveThemeFromA10(skin: Int): Int = normalizeA10Skin(skin)

    fun normalizeTheme(raw: Int): Int = if (raw == THEME_DARK) THEME_DARK else THEME_LIGHT

    /** Launcher defaults missing/0 skin to night (2). */
    fun normalizeA10Skin(raw: Int): Int =
        if (raw == A10_SKIN_DAY) THEME_LIGHT else THEME_DARK

    fun globalKeyPresent(resolver: ContentResolver, key: String): Boolean {
        return try {
            if (Settings.Global.getString(resolver, key) != null) return true
            Settings.Global.getInt(resolver, key)
            true
        } catch (_: Settings.SettingNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun systemKeyPresent(resolver: ContentResolver, key: String): Boolean {
        return try {
            if (Settings.System.getString(resolver, key) != null) return true
            Settings.System.getInt(resolver, key)
            true
        } catch (_: Settings.SettingNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
