package vad.dashing.camdbench

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout

/**
 * Small overlay so a mark can be pressed without bringing this test's screen to the front.
 * Needs SYSTEM_ALERT_WINDOW; the start script grants it through appops when root is available.
 */
object BenchOverlay {

    private var view: LinearLayout? = null

    fun show(context: Context) {
        if (view != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) return
        val app = context.applicationContext
        val manager = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val row = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.argb(180, 30, 30, 30))
            setPadding(8, 8, 8, 8)
        }
        listOf("Метка", "Листаю", "Снег").forEach { label ->
            row.addView(
                Button(app).apply {
                    text = label
                    setOnClickListener { BenchMarks.add(label) }
                },
            )
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 16
            y = 16
        }
        runCatching { manager.addView(row, params) }.onSuccess { view = row }
    }

    fun hide(context: Context) {
        val row = view ?: return
        view = null
        val manager = context.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        runCatching { manager.removeView(row) }
    }
}
