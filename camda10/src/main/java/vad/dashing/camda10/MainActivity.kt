package vad.dashing.camda10

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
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
 */
class MainActivity : Activity() {
    private var avm: AtcAvm? = null
    private var status: TextView? = null
    private var started = false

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
            override fun surfaceCreated(holder: SurfaceHolder) = attach(holder)
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) = detach()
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

    private fun attach(holder: SurfaceHolder) {
        if (AtcAvm.loadError != null) return
        val session = try {
            AtcAvm.open()
        } catch (error: Throwable) {
            status?.text = "ATCAVM(): ${error.javaClass.simpleName}: ${error.message}"
            return
        }
        avm = session
        val init = runCatching { session.init() }
        val surface = runCatching { session.setRenderSurface(0, holder.surface) }
        val start = runCatching { session.startRender(0) }
        started = start.getOrNull() == 0
        status?.text = "init=${code(init)} surface=${code(surface)} start=${code(start)}"
    }

    private fun showPort(port: Int) {
        val session = avm
        if (session == null) {
            status?.text = AtcAvm.loadError ?: "Поверхность ещё не готова"
            return
        }
        val view = runCatching { session.setCurView(0, intArrayOf(port)) }
        status?.text = "порт $port setCurView=${code(view)}"
    }

    private fun detach() {
        val session = avm ?: return
        avm = null
        if (started) runCatching { session.stopRender(0) }
        runCatching { session.deinit() }
        started = false
    }

    private fun code(result: Result<Int>): String = result.fold(
        onSuccess = { it.toString() },
        onFailure = { it.javaClass.simpleName + ": " + it.message },
    )
}
