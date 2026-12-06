package vad.dashing.tbox.automation

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import vad.dashing.tbox.AppContextHolder

/**
 * Persists the last attempt trace per automation id (overwrite).
 * Isolated SharedPreferences file — not part of automations_json / settings backup blob.
 */
object AutomationLastRunStore {
    const val PREFS = "tbox_automation_last_runs"

    private val QUIET_OUTCOMES: Set<AutomationLastRunOutcome> = setOf(
        AutomationLastRunOutcome.COOLDOWN,
        AutomationLastRunOutcome.SKIP,
        AutomationLastRunOutcome.LOOP_GUARD,
    )

    private val _traces = MutableStateFlow<Map<String, AutomationLastRunTrace>>(emptyMap())
    val traces: StateFlow<Map<String, AutomationLastRunTrace>> = _traces.asStateFlow()

    @Volatile
    private var loaded = false

    @Volatile
    private var usingTestStore = false

    private var testMap: MutableMap<String, String> = linkedMapOf()

    fun record(
        trace: AutomationLastRunTrace,
        context: Context? = AppContextHolder.appContextOrNull,
    ) {
        ensureLoaded(context)
        val previous = _traces.value[trace.automationId]
        if (!shouldPersistLastRun(previous?.outcome, trace.outcome)) {
            return
        }
        val encoded = AutomationLastRunTraceCodec.encode(trace)
        writeRaw(context, trace.automationId, encoded)
        _traces.update { it + (trace.automationId to trace) }
    }

    /**
     * Hot triggers on cooldown / run-mode SKIP / loop-guard rewrite the same quiet
     * outcome often. Skip prefs + in-memory overwrite when the new outcome is quiet
     * and either matches the previous quiet outcome or would erase a useful prior
     * success/error/reject from the last-run dialog.
     *
     * Repeated [AutomationLastRunOutcome.CONDITION_REJECTED] is also quiet: keep the
     * first reject visible (including after a useful success/error), but do not churn
     * SharedPreferences / StateFlow on every false condition poll.
     */
    internal fun shouldPersistLastRun(
        previous: AutomationLastRunOutcome?,
        next: AutomationLastRunOutcome,
    ): Boolean {
        if (next == AutomationLastRunOutcome.CONDITION_REJECTED &&
            previous == AutomationLastRunOutcome.CONDITION_REJECTED
        ) {
            return false
        }
        if (next !in QUIET_OUTCOMES) return true
        if (previous == null) return true
        if (previous == next) return false
        if (previous !in QUIET_OUTCOMES) return false
        return true
    }

    fun get(
        automationId: String,
        context: Context? = AppContextHolder.appContextOrNull,
    ): AutomationLastRunTrace? {
        ensureLoaded(context)
        return _traces.value[automationId]
    }

    fun retain(
        ids: Set<String>,
        context: Context? = AppContextHolder.appContextOrNull,
    ) {
        ensureLoaded(context)
        val removed = _traces.value.keys.filterNot { it in ids }
        if (removed.isEmpty()) return
        removed.forEach { id -> removeRaw(context, id) }
        _traces.update { current -> current.filterKeys { it in ids } }
    }

    fun clearAll(context: Context? = AppContextHolder.appContextOrNull) {
        if (usingTestStore) {
            testMap.clear()
        } else {
            val app = context?.applicationContext
            app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.clear()?.apply()
        }
        _traces.value = emptyMap()
        loaded = true
    }

    internal fun useInMemoryStoreForTests(
        initial: Map<String, AutomationLastRunTrace> = emptyMap(),
    ) {
        usingTestStore = true
        testMap = initial.mapValues { AutomationLastRunTraceCodec.encode(it.value) }.toMutableMap()
        _traces.value = initial
        loaded = true
    }

    internal fun resetForTests() {
        usingTestStore = false
        testMap = linkedMapOf()
        _traces.value = emptyMap()
        loaded = false
    }

    private fun ensureLoaded(context: Context?) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val loadedMap = linkedMapOf<String, AutomationLastRunTrace>()
            if (usingTestStore) {
                testMap.forEach { (id, raw) ->
                    AutomationLastRunTraceCodec.decode(raw)?.let { loadedMap[id] = it }
                }
            } else {
                val app = context?.applicationContext
                if (app != null) {
                    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    prefs.all.forEach { (key, value) ->
                        val raw = value as? String ?: return@forEach
                        AutomationLastRunTraceCodec.decode(raw)?.let { loadedMap[key] = it }
                    }
                }
            }
            _traces.value = loadedMap
            loaded = true
        }
    }

    private fun writeRaw(context: Context?, automationId: String, raw: String) {
        if (usingTestStore) {
            testMap[automationId] = raw
            return
        }
        val app = context?.applicationContext ?: return
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(automationId, raw)
            .apply()
    }

    private fun removeRaw(context: Context?, automationId: String) {
        if (usingTestStore) {
            testMap.remove(automationId)
            return
        }
        val app = context?.applicationContext ?: return
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(automationId)
            .apply()
    }
}
