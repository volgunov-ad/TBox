package vad.dashing.tbox.automation

import vad.dashing.tbox.ruEn
import org.json.JSONArray
import org.json.JSONObject

/** Compact outcome of one automation attempt after a trigger fire (or RunNow). */
enum class AutomationLastRunOutcome(val storageKey: String) {
    SUCCESS("success"),
    ERROR("error"),
    CANCELLED("cancelled"),
    CONDITION_REJECTED("condition_rejected"),
    CONDITION_WAIT_TIMEOUT("condition_wait_timeout"),
    SKIP("skip"),
    COOLDOWN("cooldown"),
    LOOP_GUARD("loop_guard"),
    RUN_NOW_REJECTED("run_now_rejected");

    companion object {
        fun fromStorageKey(raw: String?): AutomationLastRunOutcome? =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() }
    }
}

data class AutomationLastRunValueCompare(
    val label: String,
    val configured: String,
    val actual: String,
    val matched: Boolean? = null,
)

data class AutomationLastRunTriggerTrace(
    val triggerId: String,
    val kind: String,
    val fired: Boolean,
    val configured: String,
    val actual: String,
    val oldValue: String = "",
    val newValue: String = "",
    val matched: Boolean? = null,
)

data class AutomationLastRunConditionTrace(
    val index: Int,
    val summary: String,
    val configured: String,
    val actual: String,
    val passed: Boolean,
)

data class AutomationLastRunWaitSample(
    val elapsedFromWaitStartMs: Long,
    val summary: String,
    val ready: Boolean,
)

data class AutomationLastRunConditionWaitTrace(
    val waitMillis: Long,
    val timedOut: Boolean,
    val samples: List<AutomationLastRunWaitSample> = emptyList(),
)

data class AutomationLastRunActionTrace(
    val index: Int,
    val kind: String,
    val summary: String,
    val ran: Boolean,
    val success: Boolean?,
    val message: String = "",
    val gateSummary: String? = null,
    val gatePassed: Boolean? = null,
    val branch: String? = null,
    val nested: List<AutomationLastRunActionTrace> = emptyList(),
)

data class AutomationLastRunTrace(
    val automationId: String,
    val runId: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
    val outcome: AutomationLastRunOutcome,
    val message: String = "",
    val firedTrigger: AutomationLastRunTriggerTrace? = null,
    val otherTriggers: List<AutomationLastRunTriggerTrace> = emptyList(),
    val conditions: List<AutomationLastRunConditionTrace> = emptyList(),
    val conditionWait: AutomationLastRunConditionWaitTrace? = null,
    val actions: List<AutomationLastRunActionTrace> = emptyList(),
)

object AutomationLastRunTraceLimits {
    const val MAX_MESSAGE_CHARS = 240
    const val MAX_FIELD_CHARS = 160
    const val MAX_WAIT_SAMPLES = 20
    const val MAX_ACTION_DEPTH = 4
    const val MAX_NESTED_ACTIONS = 40
}

object AutomationLastRunTraceCodec {
    fun encode(trace: AutomationLastRunTrace): String =
        encodeObject(trace).toString()

    fun decode(raw: String): AutomationLastRunTrace? = runCatching {
        if (raw.isBlank()) return null
        decodeObject(JSONObject(raw))
    }.getOrNull()

    fun encodeObject(trace: AutomationLastRunTrace): JSONObject =
        JSONObject()
            .put("automationId", trace.automationId)
            .put("runId", trace.runId)
            .put("startedAtEpochMs", trace.startedAtEpochMs)
            .put("finishedAtEpochMs", trace.finishedAtEpochMs)
            .put("outcome", trace.outcome.storageKey)
            .put("message", truncate(trace.message, AutomationLastRunTraceLimits.MAX_MESSAGE_CHARS))
            .put("firedTrigger", trace.firedTrigger?.let(::encodeTrigger))
            .put("otherTriggers", JSONArray().also { arr ->
                trace.otherTriggers.forEach { arr.put(encodeTrigger(it)) }
            })
            .put("conditions", JSONArray().also { arr ->
                trace.conditions.forEach { arr.put(encodeCondition(it)) }
            })
            .put("conditionWait", trace.conditionWait?.let(::encodeWait))
            .put("actions", JSONArray().also { arr ->
                trace.actions.forEach { arr.put(encodeAction(it)) }
            })

    fun decodeObject(json: JSONObject): AutomationLastRunTrace {
        val outcome = AutomationLastRunOutcome.fromStorageKey(json.optString("outcome"))
            ?: AutomationLastRunOutcome.ERROR
        return AutomationLastRunTrace(
            automationId = json.optString("automationId"),
            runId = json.optString("runId"),
            startedAtEpochMs = json.optLong("startedAtEpochMs"),
            finishedAtEpochMs = json.optLong("finishedAtEpochMs"),
            outcome = outcome,
            message = json.optString("message"),
            firedTrigger = json.optJSONObject("firedTrigger")?.let(::decodeTrigger),
            otherTriggers = json.optJSONArray("otherTriggers").mapObjects(::decodeTrigger),
            conditions = json.optJSONArray("conditions").mapObjects(::decodeCondition),
            conditionWait = json.optJSONObject("conditionWait")?.let(::decodeWait),
            actions = json.optJSONArray("actions").mapObjects(::decodeAction),
        )
    }

    private fun encodeTrigger(t: AutomationLastRunTriggerTrace): JSONObject =
        JSONObject()
            .put("triggerId", t.triggerId)
            .put("kind", t.kind)
            .put("fired", t.fired)
            .put("configured", truncate(t.configured))
            .put("actual", truncate(t.actual))
            .put("oldValue", truncate(t.oldValue))
            .put("newValue", truncate(t.newValue))
            .put("matched", t.matched)

    private fun decodeTrigger(json: JSONObject): AutomationLastRunTriggerTrace =
        AutomationLastRunTriggerTrace(
            triggerId = json.optString("triggerId"),
            kind = json.optString("kind"),
            fired = json.optBoolean("fired"),
            configured = json.optString("configured"),
            actual = json.optString("actual"),
            oldValue = json.optString("oldValue"),
            newValue = json.optString("newValue"),
            matched = if (json.has("matched") && !json.isNull("matched")) json.optBoolean("matched") else null,
        )

    private fun encodeCondition(c: AutomationLastRunConditionTrace): JSONObject =
        JSONObject()
            .put("index", c.index)
            .put("summary", truncate(c.summary))
            .put("configured", truncate(c.configured))
            .put("actual", truncate(c.actual))
            .put("passed", c.passed)

    private fun decodeCondition(json: JSONObject): AutomationLastRunConditionTrace =
        AutomationLastRunConditionTrace(
            index = json.optInt("index"),
            summary = json.optString("summary"),
            configured = json.optString("configured"),
            actual = json.optString("actual"),
            passed = json.optBoolean("passed"),
        )

    private fun encodeWait(w: AutomationLastRunConditionWaitTrace): JSONObject =
        JSONObject()
            .put("waitMillis", w.waitMillis)
            .put("timedOut", w.timedOut)
            .put(
                "samples",
                JSONArray().also { arr ->
                    w.samples.take(AutomationLastRunTraceLimits.MAX_WAIT_SAMPLES).forEach { sample ->
                        arr.put(
                            JSONObject()
                                .put("elapsedFromWaitStartMs", sample.elapsedFromWaitStartMs)
                                .put("summary", truncate(sample.summary))
                                .put("ready", sample.ready),
                        )
                    }
                },
            )

    private fun decodeWait(json: JSONObject): AutomationLastRunConditionWaitTrace =
        AutomationLastRunConditionWaitTrace(
            waitMillis = json.optLong("waitMillis"),
            timedOut = json.optBoolean("timedOut"),
            samples = json.optJSONArray("samples").mapObjects { sample ->
                AutomationLastRunWaitSample(
                    elapsedFromWaitStartMs = sample.optLong("elapsedFromWaitStartMs"),
                    summary = sample.optString("summary"),
                    ready = sample.optBoolean("ready"),
                )
            },
        )

    private fun encodeAction(a: AutomationLastRunActionTrace, depth: Int = 0): JSONObject =
        JSONObject()
            .put("index", a.index)
            .put("kind", a.kind)
            .put("summary", truncate(a.summary))
            .put("ran", a.ran)
            .put("success", a.success)
            .put("message", truncate(a.message, AutomationLastRunTraceLimits.MAX_MESSAGE_CHARS))
            .put("gateSummary", a.gateSummary?.let { truncate(it) })
            .put("gatePassed", a.gatePassed)
            .put("branch", a.branch)
            .put(
                "nested",
                JSONArray().also { arr ->
                    if (depth < AutomationLastRunTraceLimits.MAX_ACTION_DEPTH) {
                        a.nested.take(AutomationLastRunTraceLimits.MAX_NESTED_ACTIONS).forEach {
                            arr.put(encodeAction(it, depth + 1))
                        }
                    }
                },
            )

    private fun decodeAction(json: JSONObject): AutomationLastRunActionTrace =
        AutomationLastRunActionTrace(
            index = json.optInt("index"),
            kind = json.optString("kind"),
            summary = json.optString("summary"),
            ran = json.optBoolean("ran"),
            success = if (json.has("success") && !json.isNull("success")) json.optBoolean("success") else null,
            message = json.optString("message"),
            gateSummary = json.optString("gateSummary").takeIf { it.isNotEmpty() },
            gatePassed = if (json.has("gatePassed") && !json.isNull("gatePassed")) {
                json.optBoolean("gatePassed")
            } else {
                null
            },
            branch = json.optString("branch").takeIf { it.isNotEmpty() },
            nested = json.optJSONArray("nested").mapObjects(::decodeAction),
        )

    private fun truncate(
        value: String,
        max: Int = AutomationLastRunTraceLimits.MAX_FIELD_CHARS,
    ): String {
        if (value.length <= max) return value
        return value.take(max - 1) + "…"
    }

    private fun <T> JSONArray?.mapObjects(map: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                add(map(obj))
            }
        }
    }
}

fun AutomationLastRunOutcome.userLabel(): String = when (this) {
    AutomationLastRunOutcome.SUCCESS -> ruEn("Успех", "Success")
    AutomationLastRunOutcome.ERROR -> ruEn("Ошибка", "Error")
    AutomationLastRunOutcome.CANCELLED -> ruEn("Отменено", "Cancelled")
    AutomationLastRunOutcome.CONDITION_REJECTED -> ruEn("Условия не выполнены", "Conditions not met")
    AutomationLastRunOutcome.CONDITION_WAIT_TIMEOUT ->
        ruEn("Таймаут ожидания условий", "Condition wait timeout")
    AutomationLastRunOutcome.SKIP -> ruEn("Пропуск (режим выполнения)", "Skipped (run mode)")
    AutomationLastRunOutcome.COOLDOWN -> ruEn("Пауза 2 с", "2 s cooldown")
    AutomationLastRunOutcome.LOOP_GUARD -> ruEn("Глобальный ограничитель", "Global loop guard")
    AutomationLastRunOutcome.RUN_NOW_REJECTED ->
        ruEn("Отказ «Выполнить сейчас»", "“Run now” rejected")
}

fun formatAutomationLastRunTrace(trace: AutomationLastRunTrace): String = buildString {
    val time = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm:ss", java.util.Locale.getDefault())
        .format(java.util.Date(trace.finishedAtEpochMs.coerceAtLeast(trace.startedAtEpochMs)))
    appendLine(ruEn("Исход: ${trace.outcome.userLabel()}", "Outcome: ${trace.outcome.userLabel()}"))
    appendLine(ruEn("Время: $time", "Time: $time"))
    if (trace.message.isNotBlank()) {
        appendLine(ruEn("Сообщение: ${trace.message}", "Message: ${trace.message}"))
    }
    appendLine()
    appendLine(ruEn("Триггер", "Trigger"))
    val fired = trace.firedTrigger
    if (fired == null) {
        appendLine(ruEn("  (нет данных)", "  (no data)"))
    } else {
        appendLine(ruEn("  Сработал: #${fired.triggerId} (${fired.kind})", "  Fired: #${fired.triggerId} (${fired.kind})"))
        appendLine(ruEn("  Настроено: ${fired.configured}", "  Configured: ${fired.configured}"))
        appendLine(ruEn("  Факт: ${fired.actual}", "  Actual: ${fired.actual}"))
        if (fired.oldValue.isNotBlank() || fired.newValue.isNotBlank()) {
            appendLine(
                ruEn(
                    "  Было → стало: ${fired.oldValue.ifBlank { "—" }} → ${fired.newValue.ifBlank { "—" }}",
                    "  Old → new: ${fired.oldValue.ifBlank { "—" }} → ${fired.newValue.ifBlank { "—" }}",
                ),
            )
        }
    }
    if (trace.otherTriggers.isNotEmpty()) {
        appendLine(ruEn("  Другие триггеры правила:", "  Other rule triggers:"))
        trace.otherTriggers.forEach { other ->
            val match = when (other.matched) {
                true -> ruEn("совпадает", "matches")
                false -> ruEn("не совпадает", "does not match")
                null -> "—"
            }
            appendLine(
                ruEn(
                    "  • #${other.triggerId} (${other.kind}): $match; настр. ${other.configured}; факт ${other.actual}",
                    "  • #${other.triggerId} (${other.kind}): $match; cfg ${other.configured}; actual ${other.actual}",
                ),
            )
        }
    }
    appendLine()
    appendLine(ruEn("Условия", "Conditions"))
    if (trace.conditions.isEmpty()) {
        appendLine(ruEn("  (нет общих условий)", "  (no shared conditions)"))
    } else {
        trace.conditions.forEach { c ->
            val pass = if (c.passed) ruEn("да", "yes") else ruEn("нет", "no")
            appendLine(
                ruEn(
                    "  ${c.index + 1}. ${c.summary}: $pass",
                    "  ${c.index + 1}. ${c.summary}: $pass",
                ),
            )
            appendLine(ruEn("     настр. ${c.configured}", "     cfg ${c.configured}"))
            appendLine(ruEn("     факт ${c.actual}", "     actual ${c.actual}"))
        }
    }
    trace.conditionWait?.let { wait ->
        appendLine(
            ruEn(
                "  Ожидание: ${wait.waitMillis} мс, таймаут=${if (wait.timedOut) "да" else "нет"}",
                "  Wait: ${wait.waitMillis} ms, timedOut=${wait.timedOut}",
            ),
        )
        for (item in ellipsizeAutomationCheckSequence(wait.samples)) {
            when (item) {
                is EllipsizedCheckItem.Value -> {
                    val sample = item.value
                    appendLine(
                        ruEn(
                            "    +${sample.elapsedFromWaitStartMs} мс: ${sample.summary} (ready=${sample.ready})",
                            "    +${sample.elapsedFromWaitStartMs} ms: ${sample.summary} (ready=${sample.ready})",
                        ),
                    )
                }
                EllipsizedCheckItem.Ellipsis -> appendLine("    …")
            }
        }
    }
    appendLine()
    appendLine(ruEn("Действия", "Actions"))
    if (trace.actions.isEmpty()) {
        appendLine(ruEn("  (не выполнялись)", "  (none ran)"))
    } else {
        fun appendActions(list: List<AutomationLastRunActionTrace>, indent: String) {
            list.forEach { a ->
                val ran = if (a.ran) ruEn("да", "yes") else ruEn("нет", "no")
                val ok = when (a.success) {
                    true -> ruEn("ok", "ok")
                    false -> ruEn("ошибка", "fail")
                    null -> "—"
                }
                appendLine("$indent${a.index + 1}. [${a.kind}] ${a.summary} — ran=$ran, $ok")
                if (a.gateSummary != null) {
                    appendLine(
                        ruEn(
                            "$indent   gate: ${a.gateSummary} → ${a.gatePassed}",
                            "$indent   gate: ${a.gateSummary} → ${a.gatePassed}",
                        ),
                    )
                }
                if (a.branch != null) {
                    appendLine(ruEn("$indent   ветка: ${a.branch}", "$indent   branch: ${a.branch}"))
                }
                if (a.message.isNotBlank()) {
                    appendLine("$indent   ${a.message}")
                }
                if (a.nested.isNotEmpty()) {
                    appendActions(a.nested, "$indent  ")
                }
            }
        }
        appendActions(trace.actions, "  ")
    }
}

/**
 * O(1)-memory collector for condition-wait log samples: keeps the first check and the
 * latest check only (matches last-run UX first / … / last from [ellipsizeAutomationCheckSequence]).
 *
 * Intermediate ticks update timing/ready for the eventual last sample without allocating
 * more entries; [snapshots] materializes the last summary once at the end of the wait.
 */
class AutomationWaitSampleBuffer {
    private var first: AutomationLastRunWaitSample? = null
    private var lastElapsedMs: Long = 0L
    private var lastReady: Boolean = false
    private var seen: Int = 0

    /** Number of [record] calls so far (may be >> [size]). */
    val seenCount: Int get() = seen

    /** Bound size of retained samples (0, 1, or 2). */
    val size: Int
        get() = when {
            first == null -> 0
            seen <= 1 -> 1
            else -> 2
        }

    /**
     * Record one readiness tick. [firstSummary] is evaluated only for the first tick;
     * later ticks store elapsed/ready only until [snapshots].
     */
    fun record(
        elapsedFromWaitStartMs: Long,
        ready: Boolean,
        firstSummary: () -> String,
    ) {
        seen += 1
        if (first == null) {
            first = AutomationLastRunWaitSample(
                elapsedFromWaitStartMs = elapsedFromWaitStartMs,
                summary = firstSummary(),
                ready = ready,
            )
            return
        }
        lastElapsedMs = elapsedFromWaitStartMs
        lastReady = ready
    }

    /**
     * Build the retained sample list. [lastSummary] runs at most once, and only when more
     * than one tick was recorded.
     */
    fun snapshots(lastSummary: () -> String): List<AutomationLastRunWaitSample> {
        val firstSample = first ?: return emptyList()
        if (seen <= 1) return listOf(firstSample)
        return listOf(
            firstSample,
            AutomationLastRunWaitSample(
                elapsedFromWaitStartMs = lastElapsedMs,
                summary = lastSummary(),
                ready = lastReady,
            ),
        )
    }
}

/**
 * Keep at most [max] wait samples for persistence / legacy callers.
 * Prefer first + last when [max] is 2 (last-run UX); otherwise first + evenly spaced later ones.
 */
fun filterAutomationWaitSamples(
    samples: List<AutomationLastRunWaitSample>,
    max: Int = AutomationLastRunTraceLimits.MAX_WAIT_SAMPLES,
): List<AutomationLastRunWaitSample> {
    if (samples.size <= max || max <= 0) return samples
    if (max == 1) return listOf(samples.last())
    if (max == 2) {
        return listOf(samples.first(), samples.last())
    }
    val result = ArrayList<AutomationLastRunWaitSample>(max)
    result += samples.first()
    val remaining = max - 1
    val tail = samples.drop(1)
    if (remaining >= tail.size) {
        result += tail
        return result
    }
    for (i in 0 until remaining) {
        val index = ((i + 1) * (tail.size) / remaining) - 1
        result += tail[index.coerceIn(0, tail.lastIndex)]
    }
    return result.distinctBy { it.elapsedFromWaitStartMs to it.summary to it.ready }
}

/** Display token for a state-check sequence: keep first and last, omit the middle. */
sealed class EllipsizedCheckItem<out T> {
    data class Value<T>(val value: T) : EllipsizedCheckItem<T>()
    data object Ellipsis : EllipsizedCheckItem<Nothing>()
}

/**
 * For state-check sequences (e.g. condition-wait samples), show only the first and last
 * check with an ellipsis between them when there are more than two.
 */
fun <T> ellipsizeAutomationCheckSequence(items: List<T>): List<EllipsizedCheckItem<T>> {
    if (items.isEmpty()) return emptyList()
    if (items.size == 1) return listOf(EllipsizedCheckItem.Value(items.first()))
    if (items.size == 2) {
        return listOf(
            EllipsizedCheckItem.Value(items.first()),
            EllipsizedCheckItem.Value(items.last()),
        )
    }
    return listOf(
        EllipsizedCheckItem.Value(items.first()),
        EllipsizedCheckItem.Ellipsis,
        EllipsizedCheckItem.Value(items.last()),
    )
}
