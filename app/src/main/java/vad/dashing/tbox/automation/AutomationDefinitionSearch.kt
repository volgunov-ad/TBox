package vad.dashing.tbox.automation

/**
 * List-filter search for saved automation rules.
 *
 * Reuses [AutomationPickerSearch] inflection rules and the same label / group /
 * synonym / storage-key haystack the signal and action pickers expose in the editor
 * (RU/EN via [ruEn] catalogs). Name and description stay first-class; triggers,
 * top-level conditions, and actions (including nested If→Then/Else) contribute
 * editor-facing labels and keywords.
 */
object AutomationDefinitionSearch {

    fun matches(query: String, definition: AutomationDefinition): Boolean {
        if (AutomationPickerSearch.queryWords(query).isEmpty()) return true
        return AutomationPickerSearch.matches(
            query = query,
            label = definition.name,
            keywords = searchKeywords(definition),
        )
    }

    /** Flattened search strings for tests and debugging. */
    fun searchKeywords(definition: AutomationDefinition): List<String> = buildList {
        if (definition.description.isNotBlank()) add(definition.description)
        definition.triggers.forEach { addTrigger(it) }
        definition.conditions.forEach { addCondition(it) }
        definition.actions.forEach { addAction(it) }
    }

    private fun MutableList<String>.addTrigger(trigger: AutomationTrigger) {
        add(AutomationDisplayFormat.triggerKindLabel(trigger))
        add(AutomationDisplayFormat.triggerConfiguredLabel(trigger))
        when (trigger) {
            is AutomationTrigger.SystemEvent -> {
                add(trigger.event.storageKey.replace('_', ' '))
            }
            is AutomationTrigger.WidgetPressed -> {
                add(trigger.triggerId)
                add(trigger.pressKind.storageKey.replace('_', ' '))
            }
            is AutomationTrigger.HardKey -> {
                add(trigger.keyStatus.storageKey.replace('_', ' '))
            }
            is AutomationTrigger.EspBleBtn -> {
                add(trigger.mac)
                add(trigger.act.storageKey.replace('_', ' '))
                addAll(listOf("shelly", "ble", "кнопка", "button"))
            }
            is AutomationTrigger.EspGpioBtn -> {
                add(trigger.status.storageKey.replace('_', ' '))
                addAll(listOf("gpio", "эсп", "esp"))
            }
            is AutomationTrigger.Interval -> Unit
            is AutomationTrigger.NumericThreshold -> {
                addSignal(trigger.signal)
                addElmPid(trigger.signal, trigger.elmPidId)
                add(trigger.source.storageKey.replace('_', ' '))
                add(trigger.direction.storageKey.replace('_', ' '))
            }
            is AutomationTrigger.StateEquals -> {
                addSignal(trigger.signal)
                add(trigger.source.storageKey.replace('_', ' '))
                add(AutomationDisplayFormat.stateValueLabel(trigger.signal, trigger.expectedState))
                add(trigger.expectedState)
                if (trigger.negate) add("не равно")
            }
            is AutomationTrigger.Geofence -> {
                if (trigger.queryText.isNotBlank()) add(trigger.queryText)
                add(trigger.direction.storageKey.replace('_', ' '))
            }
            is AutomationTrigger.Time -> Unit
            is AutomationTrigger.Solar -> {
                add(trigger.event.storageKey.replace('_', ' '))
            }
        }
    }

    private fun MutableList<String>.addCondition(condition: AutomationCondition) {
        add(AutomationDisplayFormat.conditionSummary(condition))
        when (condition) {
            AutomationCondition.Always -> Unit
            is AutomationCondition.Numeric -> {
                addSignal(condition.signal)
                addElmPid(condition.signal, condition.elmPidId)
                add(condition.source.storageKey.replace('_', ' '))
                add(condition.comparison.storageKey.replace('_', ' '))
            }
            is AutomationCondition.State -> {
                addSignal(condition.signal)
                add(condition.source.storageKey.replace('_', ' '))
                add(AutomationDisplayFormat.stateValueLabel(condition.signal, condition.expectedState))
                add(condition.expectedState)
                if (condition.negate) add("не равно")
            }
            is AutomationCondition.TriggeredBy -> Unit
            is AutomationCondition.All -> condition.conditions.forEach { addCondition(it) }
            is AutomationCondition.Any -> condition.conditions.forEach { addCondition(it) }
            is AutomationCondition.Not -> addCondition(condition.condition)
            is AutomationCondition.Time -> Unit
            is AutomationCondition.Solar -> Unit
            is AutomationCondition.Geofence -> {
                if (condition.queryText.isNotBlank()) add(condition.queryText)
                add(condition.presence.storageKey.replace('_', ' '))
            }
            is AutomationCondition.UiState -> {
                add(condition.state.storageKey.replace('_', ' '))
            }
            is AutomationCondition.TriggerWidget -> add(condition.triggerId)
            is AutomationCondition.AutomationEnabled -> add(condition.automationId)
            is AutomationCondition.AdbTcp -> addAll(listOf("adb", "tcp", "5555"))
        }
    }

    private fun MutableList<String>.addAction(action: AutomationAction) {
        add(AutomationDisplayFormat.actionKindLabel(action))
        add(AutomationDisplayFormat.actionSummary(action))
        when (action) {
            is AutomationAction.Delay -> Unit
            is AutomationAction.IfThenElse -> {
                addCondition(action.condition)
                action.thenActions.forEach { addAction(it) }
                action.elseActions.forEach { addAction(it) }
            }
            is AutomationAction.CanCommand -> {
                val entry = AutomationCanCatalog.get(action.bus, action.propertyId)
                if (entry != null) {
                    add(entry.label)
                    add(entry.group.label)
                }
                addAll(canActionKeywords(action.bus, action.propertyId))
                action.valueKey?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            is AutomationAction.LaunchApplication -> {
                add(action.packageName)
                addAll(listOf("приложение", "app", "launch", "запуск"))
            }
            is AutomationAction.OpenMainScreen -> {
                add(action.target.storageKey.replace('_', ' '))
            }
            is AutomationAction.HttpRequest -> add("http")
            is AutomationAction.Builtin -> {
                addAll(builtinActionKeywords(action.type))
                add(builtinActionGroup(action.type).label)
                add(action.type.storageKey.replace('_', ' '))
                if (action.stringValue.isNotBlank()) add(action.stringValue)
            }
        }
    }

    private fun MutableList<String>.addSignal(signal: AutomationSignalId) {
        runCatching { AutomationSignalCatalog.get(signal) }
            .onSuccess { descriptor ->
                add(descriptor.label)
                add(descriptor.group.label)
            }
            .onFailure {
                add(AutomationDisplayFormat.signalLabel(signal))
            }
        addAll(AutomationSignalCatalog.signalKeywords(signal))
        add(signal.storageKey.replace('_', ' '))
    }

    /** Keep stable `uds:…` / Mode 01 ids searchable after summaries show [pid.name]. */
    private fun MutableList<String>.addElmPid(signal: AutomationSignalId, elmPidId: String) {
        if (signal != AutomationSignalId.ELM327_METRIC) return
        val key = elmPidId.trim()
        if (key.isEmpty()) return
        add(key)
        val label = AutomationDisplayFormat.elmMetricLabel(key)
        if (label != key) add(label)
    }
}
