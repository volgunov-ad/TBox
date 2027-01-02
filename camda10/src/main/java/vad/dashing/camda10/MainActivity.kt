package vad.dashing.camda10

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * One AVM surface and four ports. Stock AVM services stay running:
 * this process only asks the existing service to draw into our surface.
 * Stock reverse view replaces that surface and stops render on exit, so the
 * picture is bound again when this window is back in front.
 */
class MainActivity : Activity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rebind = Runnable { bindIfVisible() }

    private var avm: AtcAvm? = null
    private var holder: SurfaceHolder? = null
    private var status: TextView? = null
    private var started = false
    private var currentPort = AtcAvm.PORT_FRONT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            text = AtcAvm.loadError?.let { "Класс AVM недоступен:\n$it" }
                ?: "Выберите камеру. Штатный обзор не выключается."
        }
        val ports = listOf(
            AtcAvm.PORT_REAR to "Зад",
            AtcAvm.PORT_FRONT to "Перед",
            AtcAvm.PORT_RIGHT to "Право",
            AtcAvm.PORT_LEFT to "Лево",
        )
        ports.forEach { (port, title) ->
            buttons.addView(Button(this).apply {
                text = title
                setOnClickListener { showPort(port) }
            })
        }
        val surface = SurfaceView(this)
        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(created: SurfaceHolder) {
                holder = created
                attach(created)
            }

            override fun surfaceChanged(changed: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

            override fun surfaceDestroyed(destroyed: SurfaceHolder) {
                if (holder === destroyed) holder = null
                detach()
            }
        })
        root.addView(buttons)
        root.addView(status, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        root.addView(surface, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f,
        ))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        scheduleRebind()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) scheduleRebind() else mainHandler.removeCallbacks(rebind)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(rebind)
        super.onDestroy()
    }

    private fun scheduleRebind() {
        mainHandler.removeCallbacks(rebind)
        // Stock AVM stops render a few hundred ms after the reverse window closes.
        mainHandler.postDelayed(rebind, REBIND_DELAY_MS)
    }

    private fun bindIfVisible() {
        if (!hasWindowFocus()) return
        val current = holder ?: return
        attach(current)
    }

    private fun attach(surfaceHolder: SurfaceHolder) {
        if (AtcAvm.loadError != null) return
        if (!surfaceHolder.surface.isValid) return
        val session = avm ?: try {
            AtcAvm.open()
        } catch (error: Throwable) {
            status?.text = "ATCAVM(): ${error.javaClass.simpleName}: ${error.message}"
            return
        }
        avm = session
        val init = runCatching { session.init() }
        val surface = runCatching { session.setRenderSurface(0, surfaceHolder.surface) }
        val start = runCatching { session.startRender(0) }
        started = start.getOrNull() == 0
        val view = runCatching { session.setCurView(0, intArrayOf(currentPort)) }
        status?.text = "init=${code(init)} surface=${code(surface)} start=${code(start)} view=${code(view)}"
    }

    private fun showPort(port: Int) {
        currentPort = port
        val current = holder
        if (current != null && hasWindowFocus()) attach(current)
        val session = avm
        if (session == null) {
            status?.text = AtcAvm.loadError ?: "Поверхность ещё не готова"
            return
        }
        val view = runCatching { session.setCurView(0, intArrayOf(port)) }
        status?.text = "порт $port setCurView=${code(view)}"
    }

    private fun detach() {
        mainHandler.removeCallbacks(rebind)
        val session = avm ?: return
        avm = null
        if (started) runCatching { session.stopRender(0) }
        started = false
    }

    private fun code(result: Result<Int>): String = result.fold(
        onSuccess = { it.toString() },
        onFailure = { it.javaClass.simpleName + ": " + it.message },
    )

    private companion object {
        const val REBIND_DELAY_MS = 500L
    }
}
