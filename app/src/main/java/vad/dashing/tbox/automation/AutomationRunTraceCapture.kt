package vad.dashing.tbox.automation

import vad.dashing.tbox.ruEn
import java.util.UUID

/**
 * Pure helpers that build compact last-run traces from a definition + live snapshot.
 * Used by [AutomationEngine] and unit-tested without Android.
 */
object AutomationRunTraceCapture {
    fun signalValueText(value: AutomationSignalValue?): String = when (value) {
        null -> "—"
        is AutomationSignalValue.Number -> formatNumber(value.value)
        is AutomationSignalValue.State -> value.value
        is AutomationSignalValue.Position ->
            "%.5f, %.5f".format(value.latitude, value.longitude)
        AutomationSignalValue.Unavailable -> "unavailable"
    }

    fun triggerKind(trigger: AutomationTrigger): String =
        AutomationDisplayFormat.triggerKindLabel(trigger)

    fun triggerConfigured(trigger: AutomationTrigger): String =
        AutomationDisplayFormat.triggerConfiguredLabel(trigger)

    fun triggerActual(
        trigger: AutomationTrigger,
        fire: AutomationTriggerFire?,
        snapshot: Map<AutomationSignalKey, AutomationSignalValue>,
        matching: Boolean?,
    ): String {
        if (fire != null && fire.triggerId == trigger.id) {
            val newText = signalValueText(fire.newValue)
            if (newText != "—") return newText
            return ruEn("сработал", "fired")
        }
        val key = triggerSignalKey(trigger)
        if (key != null) {
            val sample = snapshot[key]
            if (sample != null) return signalValueText(sample)
        }
        return when (matching) {
            true -> ruEn("совпадает", "matches")
            false -> ruEn("не совпадает", "does not match")
            null -> "—"
        }
    }

    fun captureTriggers(
        definition: AutomationDefinition,
        fire: AutomationTriggerFire?,
        snapshot: Map<AutomationSignalKey, AutomationSignalValue>,
        triggerStillMatching: (String) -> Boolean,
    ): Pair<AutomationLastRunTriggerTrace?, List<AutomationLastRunTriggerTrace>> {
        var fired: AutomationLastRunTriggerTrace? = null
        val others = ArrayList<AutomationLastRunTriggerTrace>()
        definition.triggers.forEach { trigger ->
            val isFired = fire != null && fire.triggerId == trigger.id
            val matching = when (trigger) {
                is AutomationTrigger.SystemEvent,
                is AutomationTrigger.WidgetPressed,
                is AutomationTrigger.HardKey,
                is AutomationTrigger.EspBleBtn,
                is AutomationTrigger.EspGpioBtn,
                is AutomationTrigger.Interval,
                is AutomationTrigger.Time,
                is AutomationTrigger.Solar,
                -> if (isFired) true else null
                else -> triggerStillMatching(trigger.id)
            }
            val trace = AutomationLastRunTriggerTrace(
                triggerId = trigger.id,
                kind = triggerKind(trigger),
                fired = isFired,
                configured = triggerConfigured(trigger),
                actual = triggerActual(trigger, fire, snapshot, matching),
                oldValue = if (isFired) signalValueText(fire?.oldValue) else "",
                newValue = if (isFired) signalValueText(fire?.newValue) else "",
                matched = matching,
            )
            if (isFired) fired = trace else others += trace
        }
        return fired to others
    }

    fun captureConditions(
        definition: AutomationDefinition,
        context: AutomationTriggerContext,
        snapshot: Map<AutomationSignalKey, AutomationSignalValue>,
        wallTime: AutomationWallTime = AutomationClock.System.wallTime(),
        latitude: Double? = null,
        longitude: Double? = null,
    ): List<AutomationLastRunConditionTrace> =
        definition.conditions.mapIndexed { index, condition ->
            val passed = AutomationEvaluator.evaluateCondition(
                condition,
                context,
                snapshot,
                wallTime,
                latitude,
                longitude,
            )
            val (configured, actual) = conditionConfiguredAndActual(condition, context, snapshot)
            AutomationLastRunConditionTrace(
                index = index,
                summary = conditionSummary(condition),
                configured = configured,
                actual = actual,
                passed = passed,
            )
        }

    fun conditionSummary(condition: AutomationCondition): String =
        AutomationDisplayFormat.conditionSummary(condition)

    fun conditionConfiguredAndActual(
        condition: AutomationCondition,
        context: AutomationTriggerContext,
        snapshot: Map<AutomationSignalKey, AutomationSignalValue>,
    ): Pair<String, String> = when (condition) {
        AutomationCondition.Always -> "true" to "true"
        is AutomationCondition.Numeric -> {
            val key = AutomationSignalKey(
                condition.signal,
                condition.source,
                mac = automationSignalMacOrNull(condition.signal, condition.mac),
            )
            formatNumber(condition.expectedValue) to signalValueText(snapshot[key])
        }
        is AutomationCondition.State -> {
            val key = bleRelaySignalKey(
                condition.signal,
                condition.source,
                condition.relayId,
                condition.relayChannel,
            )
            val expected = if (condition.negate) {
                "≠ ${condition.expectedState}"
            } else {
                condition.expectedState
            }
            expected to signalValueText(snapshot[key])
        }
        is AutomationCondition.TriggeredBy -> {
            condition.triggerIds.sorted().joinToString(",") to context.triggerId
        }
        is AutomationCondition.UiState -> {
            condition.state.storageKey to
                if (AutomationUiSnapshot.matches(condition.state)) "true" else "false"
        }
        is AutomationCondition.TriggerWidget -> {
            "active=${condition.active}" to
                "active=${AutomationTriggerWidgetState.isActive(condition.triggerId)}"
        }
        is AutomationCondition.AutomationEnabled -> {
            "enabled=${condition.enabled}" to
                "enabled=${AutomationEnabledLookup.isEnabled(condition.automationId)}"
        }
        is AutomationCondition.AdbTcp -> {
            "listening=${condition.listening}" to
                "listening=${vad.dashing.tbox.adb.AdbTcpListenFact.isListening()}"
        }
        is AutomationCondition.Geofence -> {
            val geo = snapshot[AUTOMATION_GEO_DISPLAY_KEY] as? AutomationSignalValue.Position
            "@${condition.latitude},${condition.longitude} r=${condition.zoneRadiusMeters}" to
                signalValueText(geo)
        }
        is AutomationCondition.Time -> {
            listOfNotNull(
                condition.after?.let { "after=${it.hour}:${it.minute.toString().padStart(2, '0')}" },
                condition.before?.let { "before=${it.hour}:${it.minute.toString().padStart(2, '0')}" },
            ).joinToString(" ").ifBlank { "time" } to "wall-clock"
        }
        is AutomationCondition.Solar -> "solar" to "wall-clock+geo"
        is AutomationCondition.All,
        is AutomationCondition.Any,
        is AutomationCondition.Not,
        -> conditionSummary(condition) to "nested"
    }

    fun actionKind(action: AutomationAction): String =
        AutomationDisplayFormat.actionKindLabel(action)

    fun actionSummary(action: AutomationAction): String =
        AutomationDisplayFormat.actionSummary(action)

    fun buildRejectedAttempt(
        definition: AutomationDefinition,
        fire: AutomationTriggerFire?,
        outcome: AutomationLastRunOutcome,
        message: String,
        snapshot: Map<AutomationSignalKey, AutomationSignalValue>,
        triggerStillMatching: (String) -> Boolean = { false },
        context: AutomationTriggerContext? = null,
        startedAtEpochMs: Long = System.currentTimeMillis(),
        finishedAtEpochMs: Long = startedAtEpochMs,
        runId: String = UUID.randomUUID().toString(),
        conditionWait: AutomationLastRunConditionWaitTrace? = null,
        actions: List<AutomationLastRunActionTrace> = emptyList(),
    ): AutomationLastRunTrace {
        val triggerContext = context ?: AutomationTriggerContext(
            automationId = definition.id,
            triggerId = fire?.triggerId.orEmpty(),
            firedAtEpochMillis = startedAtEpochMs,
            oldValue = fire?.oldValue,
            newValue = fire?.newValue,
        )
        val (fired, others) = captureTriggers(
            definition,
            fire,
            snapshot,
            triggerStillMatching,
        )
        val conditions = if (context != null || fire != null) {
            captureConditions(definition, triggerContext, snapshot)
        } else {
            emptyList()
        }
        return AutomationLastRunTrace(
            automationId = definition.id,
            runId = runId,
            startedAtEpochMs = startedAtEpochMs,
            finishedAtEpochMs = finishedAtEpochMs,
            outcome = outcome,
            message = message.take(AutomationLastRunTraceLimits.MAX_MESSAGE_CHARS),
            firedTrigger = fired,
            otherTriggers = others,
            conditions = conditions,
            conditionWait = conditionWait,
            actions = actions,
        )
    }

    fun waitSampleSummary(
        conditions: List<AutomationLastRunConditionTrace>,
    ): String {
        if (conditions.isEmpty()) return ruEn("условий нет", "no conditions")
        val failed = conditions.filterNot { it.passed }
        if (failed.isEmpty()) return ruEn("все условия ok", "all conditions ok")
        return failed.joinToString("; ") {
            "${it.summary}: ${it.actual}"
        }.take(AutomationLastRunTraceLimits.MAX_FIELD_CHARS)
    }

    private fun triggerSignalKey(trigger: AutomationTrigger): AutomationSignalKey? = when (trigger) {
        is AutomationTrigger.NumericThreshold -> AutomationSignalKey(
            trigger.signal,
            trigger.source,
            mac = automationSignalMacOrNull(trigger.signal, trigger.mac),
        )
        is AutomationTrigger.StateEquals -> bleRelaySignalKey(
            trigger.signal,
            trigger.source,
            trigger.relayId,
            trigger.relayChannel,
        )
        is AutomationTrigger.Geofence -> AUTOMATION_GEO_DISPLAY_KEY
        else -> null
    }

    private fun formatNumber(value: Double): String {
        return if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    }
}

data class AutomationActionExecutionReport(
    val result: AutomationActionResult,
    val steps: List<AutomationLastRunActionTrace>,
)
