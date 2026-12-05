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

    fun triggerKind(trigger: AutomationTrigger): String = when (trigger) {
        is AutomationTrigger.SystemEvent -> "system_event"
        is AutomationTrigger.WidgetPressed -> "widget_press"
        is AutomationTrigger.HardKey -> "hard_key"
        is AutomationTrigger.EspBleBtn -> "esp_ble_btn"
        is AutomationTrigger.EspGpioBtn -> "esp_gpio_btn"
        is AutomationTrigger.Interval -> "interval"
        is AutomationTrigger.NumericThreshold -> "numeric_threshold"
        is AutomationTrigger.StateEquals -> "state_equals"
        is AutomationTrigger.Geofence -> "geofence"
        is AutomationTrigger.Time -> "time"
        is AutomationTrigger.Solar -> "solar"
    }

    fun triggerConfigured(trigger: AutomationTrigger): String = when (trigger) {
        is AutomationTrigger.SystemEvent -> trigger.event.storageKey
        is AutomationTrigger.WidgetPressed ->
            "widget=${trigger.triggerId} press=${trigger.pressKind.storageKey}"
        is AutomationTrigger.HardKey ->
            "key=${trigger.keyCode} status=${trigger.keyStatus.storageKey}"
        is AutomationTrigger.EspBleBtn ->
            "mac=${trigger.mac} btn=${trigger.btn} act=${trigger.act.storageKey}"
        is AutomationTrigger.EspGpioBtn ->
            "ch=${trigger.channel} status=${trigger.status.storageKey}"
        is AutomationTrigger.Interval -> "every=${trigger.intervalMillis}ms"
        is AutomationTrigger.NumericThreshold ->
            "${trigger.signal.storageKey} ${trigger.direction.storageKey} ${formatNumber(trigger.threshold)}" +
                " src=${trigger.source.storageKey}"
        is AutomationTrigger.StateEquals ->
            "${trigger.signal.storageKey}=${trigger.expectedState} src=${trigger.source.storageKey}"
        is AutomationTrigger.Geofence ->
            "${trigger.direction.storageKey} r=${trigger.zoneRadiusMeters} " +
                "@ ${trigger.latitude},${trigger.longitude}"
        is AutomationTrigger.Time ->
            "at=${trigger.at.hour}:${trigger.at.minute.toString().padStart(2, '0')}"
        is AutomationTrigger.Solar ->
            "${trigger.event.storageKey} ${trigger.offsetDirection.storageKey}${trigger.offsetMinutes}m"
    }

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

    fun conditionSummary(condition: AutomationCondition): String = when (condition) {
        AutomationCondition.Always -> "always"
        is AutomationCondition.Numeric ->
            "${condition.signal.storageKey} ${condition.comparison.storageKey} ${formatNumber(condition.expectedValue)}"
        is AutomationCondition.State ->
            "${condition.signal.storageKey}=${condition.expectedState}"
        is AutomationCondition.TriggeredBy ->
            "triggered_by=${condition.triggerIds.sorted().joinToString(",")}"
        is AutomationCondition.All -> "all(${condition.conditions.size})"
        is AutomationCondition.Any -> "any(${condition.conditions.size})"
        is AutomationCondition.Not -> "not"
        is AutomationCondition.Time -> "time"
        is AutomationCondition.Solar -> "solar"
        is AutomationCondition.Geofence -> "geofence ${condition.presence.storageKey}"
        is AutomationCondition.UiState -> "ui=${condition.state.storageKey}"
        is AutomationCondition.TriggerWidget ->
            "widget=${condition.triggerId} active=${condition.active}"
        is AutomationCondition.AutomationEnabled ->
            "automation=${condition.automationId} enabled=${condition.enabled}"
        is AutomationCondition.AdbTcp -> "adb_tcp listening=${condition.listening}"
    }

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
            condition.expectedState to signalValueText(snapshot[key])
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

    fun actionKind(action: AutomationAction): String = when (action) {
        is AutomationAction.Delay -> "delay"
        is AutomationAction.IfThenElse -> "if_then_else"
        is AutomationAction.CanCommand -> "can"
        is AutomationAction.LaunchApplication -> "launch_app"
        is AutomationAction.OpenMainScreen -> "open_main"
        is AutomationAction.HttpRequest -> "http"
        is AutomationAction.Builtin -> action.type.storageKey
    }

    fun actionSummary(action: AutomationAction): String = when (action) {
        is AutomationAction.Delay -> "delay ${action.durationMillis}ms"
        is AutomationAction.IfThenElse -> "if ${conditionSummary(action.condition)}"
        is AutomationAction.CanCommand ->
            "can ${action.bus.storageKey} id=${action.propertyId} ${action.operation.storageKey}"
        is AutomationAction.LaunchApplication -> "launch ${action.packageName}"
        is AutomationAction.OpenMainScreen -> "main ${action.target.storageKey}"
        is AutomationAction.HttpRequest -> "http"
        is AutomationAction.Builtin -> {
            val extras = buildList {
                if (action.stringValue.isNotBlank()) add(action.stringValue)
                if (action.intValue != 0) add(action.intValue.toString())
                if (action.boolValue) add("true")
            }
            if (extras.isEmpty()) action.type.storageKey
            else "${action.type.storageKey}(${extras.joinToString(",")})"
        }
    }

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
