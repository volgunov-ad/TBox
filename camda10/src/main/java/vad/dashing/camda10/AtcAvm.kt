package vad.dashing.camda10

import android.view.Surface
import java.lang.reflect.InvocationTargetException

/**
 * The head unit already has this class in `/system/framework/autochips.jar`.
 * The boot classpath hides any copy shipped in the APK, so the calls are reflective.
 */
internal class AtcAvm private constructor(private val instance: Any) {
    fun init(): Int = call("init")

    fun deinit(): Int = call("deinit")

    fun setRenderSurface(index: Int, surface: Surface): Int =
        call("setRenderSurface", Integer.TYPE, index, Surface::class.java, surface)

    fun startRender(index: Int): Int = call("startRender", Integer.TYPE, index)

    fun stopRender(index: Int): Int = call("stopRender", Integer.TYPE, index)

    fun setCurView(view: Int, ports: IntArray): Int =
        call("setCurView", Integer.TYPE, view, IntArray::class.java, ports)

    private fun call(name: String, vararg packed: Any?): Int {
        val count = packed.size / 2
        val types = Array(count) { packed[it * 2] as Class<*> }
        val values = Array(count) { packed[it * 2 + 1] }
        return try {
            clazz.getMethod(name, *types).invoke(instance, *values) as Int
        } catch (error: InvocationTargetException) {
            throw error.cause ?: error
        }
    }

    companion object {
        const val PORT_FRONT = 0
        const val PORT_REAR = 1
        const val PORT_LEFT = 2
        const val PORT_RIGHT = 3

        val loadError: String?
        private val clazz: Class<*>

        init {
            val loaded = runCatching { Class.forName("com.autochips.atcavm.ATCAVM") }
            loadError = loaded.exceptionOrNull()?.toString()
            clazz = loaded.getOrElse { Any::class.java }
        }

        fun open(): AtcAvm = AtcAvm(clazz.getDeclaredConstructor().newInstance())
    }
}
