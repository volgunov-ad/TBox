package vad.dashing.tbox.mbcan

import android.content.Context
import java.lang.reflect.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import vad.dashing.tbox.HeadUnitCanMode

/**
 * App-owned services that CAN code calls without depending on the application module.
 * [TboxApplication] installs the real sinks at process start.
 */
/**
 * Map int consts to names; skip ambiguous ids and value-alias fields.
 * `@JvmField` ints must survive R8 — see the app ProGuard keep rules.
 */
object CanPropertyNames {
    fun uniqueConstNameMap(clazz: Class<*>): Map<Int, String> {
        val first = LinkedHashMap<Int, String>()
        val conflicts = HashSet<Int>()
        for (field in clazz.declaredFields) {
            if (!Modifier.isStatic(field.modifiers)) continue
            if (field.type != Int::class.javaPrimitiveType) continue
            val name = field.name
            if (name.startsWith("$")) continue
            if (isValueAliasConstName(name)) continue
            field.isAccessible = true
            val id = field.getInt(null)
            if (id in conflicts) continue
            val prev = first.putIfAbsent(id, name)
            if (prev != null && prev != name) {
                first.remove(id)
                conflicts.add(id)
            }
        }
        return first
    }

    private fun isValueAliasConstName(name: String): Boolean {
        if (name.endsWith("_VALUE") || name.contains("_VALUE_")) return true
        if (name.startsWith("LIGHTCONTROL_")) return true
        if (name.startsWith("LAS_MODE_") && name != "LAS_MODE_SELECTION") return true
        if (name.startsWith("HVAC_CUSTOM_")) return true
        if (name.startsWith("HVAC_AIR_RECIRCULATION_VALUE")) return true
        if (name.startsWith("HVAC_FAN_DIRECTION_")) return true
        if (name.startsWith("WINDOW_A10_")) return true
        if (name == "SUNROOF_TILT") return true
        return false
    }
}

object CanRuntime {
    @Volatile
    var logSink: (level: String, tag: String, message: String) -> Unit = { _, _, _ -> }

    @Volatile
    var carSpeed: StateFlow<Float?> = MutableStateFlow(null)

    @Volatile
    var appContext: () -> Context? = { null }

    @Volatile
    var onHeadUnitMode: (HeadUnitCanMode) -> Unit = {}

    @Volatile
    var onHardKey: (keyCode: Int, keyStatus: Int) -> Unit = { _, _ -> }

    @Volatile
    var marks: CanMarkSink = CanMarkSink.None
}

interface CanMarkSink {
    fun markUi(detail: String)
    fun markPush(detail: String)
    fun pushMarksEnabled(): Boolean
    fun markUiCommand(command: MbCanCommand, result: MbCanCommandResult)
    fun markUiAudioVolume(value: Int, result: MbCanCommandResult)
    fun vehicleProp(propertyId: Int): String
    fun audioProp(propertyId: Int): String
    fun shouldMarkVhalPush(propertyId: Int): Boolean
    fun uniqueConstNameMap(clazz: Class<*>): Map<Int, String>

    object None : CanMarkSink {
        override fun markUi(detail: String) = Unit
        override fun markPush(detail: String) = Unit
        override fun pushMarksEnabled(): Boolean = false
        override fun markUiCommand(command: MbCanCommand, result: MbCanCommandResult) = Unit
        override fun markUiAudioVolume(value: Int, result: MbCanCommandResult) = Unit
        override fun vehicleProp(propertyId: Int): String = "id=$propertyId"
        override fun audioProp(propertyId: Int): String = "id=$propertyId"
        override fun shouldMarkVhalPush(propertyId: Int): Boolean = true
        override fun uniqueConstNameMap(clazz: Class<*>): Map<Int, String> = emptyMap()
    }
}
