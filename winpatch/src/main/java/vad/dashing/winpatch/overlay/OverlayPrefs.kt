package vad.dashing.winpatch.overlay

import android.content.Context
import vad.dashing.winpatch.WinPatchCodec
import vad.dashing.winpatch.WinPatchCodec.Layout

object OverlayPrefs {
    private const val PREFS_NAME = "winpatch_overlay"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HAS_POSITION = "has_position"
    private const val KEY_X = "pos_x"
    private const val KEY_Y = "pos_y"
    private const val KEY_DEFAULT_LAYOUT = "default_layout"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun defaultLayoutOrNull(context: Context): Layout? {
        return when (prefs(context).getString(KEY_DEFAULT_LAYOUT, null)?.lowercase()) {
            WinPatchCodec.LAYOUT_BARS -> Layout.Bars
            WinPatchCodec.LAYOUT_WINDOW -> Layout.Window
            else -> null
        }
    }

    fun defaultLayout(context: Context): Layout = defaultLayoutOrNull(context) ?: Layout.Bars

    fun setDefaultLayout(context: Context, layout: Layout) {
        val value = if (layout == Layout.Bars) WinPatchCodec.LAYOUT_BARS else WinPatchCodec.LAYOUT_WINDOW
        prefs(context).edit().putString(KEY_DEFAULT_LAYOUT, value).apply()
    }

    fun savedPosition(context: Context): Pair<Int, Int>? {
        val p = prefs(context)
        if (!p.getBoolean(KEY_HAS_POSITION, false)) return null
        return p.getInt(KEY_X, 0) to p.getInt(KEY_Y, 0)
    }

    fun savePosition(context: Context, x: Int, y: Int) {
        prefs(context).edit()
            .putBoolean(KEY_HAS_POSITION, true)
            .putInt(KEY_X, x)
            .putInt(KEY_Y, y)
            .apply()
    }
}
