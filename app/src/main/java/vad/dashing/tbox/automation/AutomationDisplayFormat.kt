package vad.dashing.tbox.automation

import vad.dashing.tbox.FloatingScreenOp
import vad.dashing.tbox.FloatingScreens
import vad.dashing.tbox.label
import vad.dashing.tbox.ambientEffectTransparencyPercent
import vad.dashing.tbox.obd.ElmMetric
import vad.dashing.tbox.obd.ElmMetricCatalog
import vad.dashing.tbox.obd.JetourUdsNameCatalog
import vad.dashing.tbox.parseAmbientEffectAutomationString
import vad.dashing.tbox.ruEn
/**
 * Human-readable labels for automation log / graph — same wording as the editor (RU/EN by flavor).
 * Reuses catalog labels and editor helpers; no raw storage keys for signals or comparators.
 */
object AutomationDisplayFormat {
    fun signalLabel(signal: AutomationSignalId): String =
        runCatching { AutomationSignalCatalog.get(signal).label }
            .getOrElse { AutomationParameterLabels.signalLabel(signal) }

    fun comparisonLabel(comparison: AutomationComparison): String = when (comparison) {
        AutomationComparison.ABOVE -> ">"
        AutomationComparison.BELOW -> "<"
        AutomationComparison.AT_LEAST -> "≥"
        AutomationComparison.AT_MOST -> "≤"
        AutomationComparison.EQUAL -> "="
        AutomationComparison.NOT_EQUAL -> "≠"
    }

    fun sourceLabel(source: AutomationSignalSource): String = when (source) {
        AutomationSignalSource.TBOX -> "TBox"
        AutomationSignalSource.HEAD_UNIT -> "mbCAN/VHAL"
        AutomationSignalSource.APP -> ruEn("Приложение", "App")
    }

    fun thresholdDirectionLabel(direction: AutomationThresholdDirection): String = when (direction) {
        AutomationThresholdDirection.ABOVE -> ruEn("стало больше", "became greater")
        AutomationThresholdDirection.BELOW -> ruEn("стало меньше", "became less")
    }

    fun stateValueLabel(signal: AutomationSignalId, value: String): String =
        AutomationSignalCatalog.stateOptionLabel(signal, value)

    fun triggerKindLabel(trigger: AutomationTrigger): String = when (trigger) {
        is AutomationTrigger.SystemEvent -> ruEn("Событие программы", "App event")
        is AutomationTrigger.WidgetPressed ->
            ruEn("Нажатие виджета-триггера", "Widget-trigger press")
        is AutomationTrigger.HardKey ->
            ruEn("Кнопка на руле / двери", "Steering-wheel / door button")
        is AutomationTrigger.EspBleBtn ->
            ruEn("Кнопка Shelly Blu (компаньон)", "Shelly Blu button (companion)")
        is AutomationTrigger.EspGpioBtn ->
            ruEn("ESP-вход (компаньон)", "ESP input (companion)")
        is AutomationTrigger.Interval -> ruEn("Периодически", "Periodically")
        is AutomationTrigger.NumericThreshold -> ruEn("Числовой порог", "Numeric threshold")
        is AutomationTrigger.StateEquals -> ruEn("Состояние", "State")
        is AutomationTrigger.Geofence -> ruEn("Геопозиция", "Location")
        is AutomationTrigger.Time -> ruEn("Время", "Time")
        is AutomationTrigger.Solar -> ruEn("Восход / закат", "Sunrise / sunset")
    }

    fun triggerConfiguredLabel(trigger: AutomationTrigger): String = when (trigger) {
        is AutomationTrigger.SystemEvent -> systemEventLabel(trigger.event)
        is AutomationTrigger.WidgetPressed ->
            ruEn(
                "виджет ${trigger.triggerId}, ${pressKindLabel(trigger.pressKind)}",
                "widget ${trigger.triggerId}, ${pressKindLabel(trigger.pressKind)}",
            )
        is AutomationTrigger.HardKey ->
            ruEn(
                "код ${trigger.keyCode}, ${hardKeyStatusLabel(trigger.keyStatus)}",
                "code ${trigger.keyCode}, ${hardKeyStatusLabel(trigger.keyStatus)}",
            )
        is AutomationTrigger.EspBleBtn ->
            "MAC ${trigger.mac}, btn ${trigger.btn}, ${espBleActLabel(trigger.act)}"
        is AutomationTrigger.EspGpioBtn ->
            ruEn(
                "канал ${trigger.channel}, ${hardKeyStatusLabel(trigger.status)}",
                "channel ${trigger.channel}, ${hardKeyStatusLabel(trigger.status)}",
            )
        is AutomationTrigger.Interval ->
            ruEn(
                "каждые ${formatDurationMillis(trigger.intervalMillis)}",
                "every ${formatDurationMillis(trigger.intervalMillis)}",
            )
        is AutomationTrigger.NumericThreshold -> {
            val elm = elmMetricSuffix(trigger.signal, trigger.elmPidId)
            "${signalLabel(trigger.signal)}$elm ${thresholdDirectionLabel(trigger.direction)} " +
                "${formatNumber(trigger.threshold)} (${sourceLabel(trigger.source)})"
        }
        is AutomationTrigger.StateEquals -> {
            val op = if (trigger.negate) "≠" else "="
            "${signalLabel(trigger.signal)} $op ${stateValueLabel(trigger.signal, trigger.expectedState)}" +
                " (${sourceLabel(trigger.source)})"
        }
        is AutomationTrigger.Geofence ->
            "${geofenceDirectionLabel(trigger.direction)} " +
                ruEn("радиус", "radius") +
                " ${formatNumber(trigger.zoneRadiusMeters)} м @ " +
                "${formatNumber(trigger.latitude)}, ${formatNumber(trigger.longitude)}"
        is AutomationTrigger.Time ->
            "%02d:%02d".format(trigger.at.hour, trigger.at.minute)
        is AutomationTrigger.Solar ->
            "${solarEventLabel(trigger.event)} ${solarOffsetLabel(trigger.offsetDirection, trigger.offsetMinutes)}"
                .trim()
    }

    fun conditionSummary(condition: AutomationCondition): String = when (condition) {
        AutomationCondition.Always -> ruEn("Всегда", "Always")
        is AutomationCondition.Numeric -> {
            val elm = elmMetricSuffix(condition.signal, condition.elmPidId)
            "${signalLabel(condition.signal)}$elm ${comparisonLabel(condition.comparison)} " +
                formatNumber(condition.expectedValue)
        }
        is AutomationCondition.State -> {
            val op = if (condition.negate) "≠" else "="
            "${signalLabel(condition.signal)} $op ${stateValueLabel(condition.signal, condition.expectedState)}"
        }
        is AutomationCondition.TriggeredBy ->
            ruEn(
                "Сработал триггер: ${condition.triggerIds.sorted().joinToString(", ")}",
                "Trigger fired: ${condition.triggerIds.sorted().joinToString(", ")}",
            )
        is AutomationCondition.All ->
            ruEn("И — все (${condition.conditions.size})", "AND — all (${condition.conditions.size})")
        is AutomationCondition.Any ->
            ruEn("ИЛИ — любое (${condition.conditions.size})", "OR — any (${condition.conditions.size})")
        is AutomationCondition.Not -> ruEn("НЕ", "NOT")
        is AutomationCondition.Time -> formatTimeCondition(condition)
        is AutomationCondition.Solar -> ruEn("Восход / закат", "Sunrise / sunset")
        is AutomationCondition.Geofence ->
            when (condition.presence) {
                AutomationGeofencePresence.INSIDE -> ruEn("Внутри зоны", "Inside the zone")
                AutomationGeofencePresence.OUTSIDE -> ruEn("Снаружи зоны", "Outside the zone")
            }
        is AutomationCondition.UiState -> uiStateLabel(condition.state)
        is AutomationCondition.TriggerWidget ->
            ruEn(
                "Виджет ${condition.triggerId}: ${if (condition.active) "активен" else "неактивен"}",
                "Widget ${condition.triggerId}: ${if (condition.active) "active" else "inactive"}",
            )
        is AutomationCondition.AutomationEnabled ->
            ruEn(
                "Автоматизация ${condition.automationId}: ${if (condition.enabled) "вкл" else "выкл"}",
                "Automation ${condition.automationId}: ${if (condition.enabled) "on" else "off"}",
            )
        is AutomationCondition.AdbTcp ->
            if (condition.listening) {
                ruEn("ADB TCP слушает", "ADB TCP listening")
            } else {
                ruEn("ADB TCP не слушает", "ADB TCP not listening")
            }
    }

    fun actionKindLabel(action: AutomationAction): String = when (action) {
        is AutomationAction.Delay -> ruEn("Задержка", "Delay")
        is AutomationAction.IfThenElse -> ruEn("Если — То — Иначе", "If — Then — Else")
        is AutomationAction.CanCommand ->
            AutomationCanCatalog.get(action.bus, action.propertyId)?.label ?: "CAN"
        is AutomationAction.LaunchApplication -> ruEn("Запустить приложение", "Launch app")
        is AutomationAction.OpenMainScreen -> ruEn("Открыть главный экран", "Open home screen")
        is AutomationAction.HttpRequest -> "HTTP"
        is AutomationAction.Builtin -> builtinActionLabel(action.type)
    }

    fun actionSummary(action: AutomationAction): String = when (action) {
        is AutomationAction.Delay ->
            ruEn(
                "Задержка ${formatDurationMillis(action.durationMillis)}",
                "Delay ${formatDurationMillis(action.durationMillis)}",
            )
        is AutomationAction.IfThenElse ->
            ruEn("Если ${conditionSummary(action.condition)}", "If ${conditionSummary(action.condition)}")
        is AutomationAction.CanCommand -> {
            val entry = AutomationCanCatalog.get(action.bus, action.propertyId)
            val name = entry?.label ?: "CAN ${action.propertyId}"
            val op = when (action.operation) {
                AutomationCanOperation.SET -> ruEn("установить", "set")
                AutomationCanOperation.TOGGLE -> ruEn("переключить", "toggle")
                AutomationCanOperation.TRUNK_PULSE -> ruEn("импульс багажника", "trunk pulse")
            }
            val setValueLabel = when (action.operation) {
                AutomationCanOperation.TOGGLE -> null
                AutomationCanOperation.SET,
                AutomationCanOperation.TRUNK_PULSE,
                -> canCommandSetValueLabel(action, entry)
            }
            if (setValueLabel.isNullOrBlank()) {
                "$name · $op"
            } else {
                "$name · $op · $setValueLabel"
            }
        }
        is AutomationAction.LaunchApplication ->
            ruEn("Запустить ${action.packageName}", "Launch ${action.packageName}")
        is AutomationAction.OpenMainScreen ->
            ruEn(
                "Главный экран, стр. ${action.page}",
                "Home screen, page ${action.page}",
            )
        is AutomationAction.HttpRequest -> "HTTP"
        is AutomationAction.Builtin -> {
            val base = builtinActionLabel(action.type)
            val extras = buildList {
                if (action.type == AutomationBuiltinActionType.SET_FLOATING_SCREEN_VISIBILITY) {
                    val number = FloatingScreens.numberOf(action.stringValue.trim())
                    if (number > 0) add(FloatingScreens.defaultName(number))
                    FloatingScreenOp.fromCode(action.intValue)?.let { add(it.label()) }
                }
                if (action.type == AutomationBuiltinActionType.AMBIENT_EFFECT_START) {
                    val snap = parseAmbientEffectAutomationString(action.stringValue)
                    if (snap != null) {
                        add(snap.effect.storageKey)
                        add("${ambientEffectTransparencyPercent(snap.opacity)}%")
                        add("${snap.densityPercent}%")
                        add("${snap.fps} fps")
                        add(ruEn("скор. ${snap.speedPercent}%", "spd ${snap.speedPercent}%"))
                        add(ruEn("разм. ${snap.sizePercent}%", "size ${snap.sizePercent}%"))
                    } else if (action.stringValue.isBlank()) {
                        add(ruEn("как у плитки", "tile settings"))
                    } else {
                        add(action.stringValue)
                    }
                } else {
                    if (action.stringValue.isNotBlank()) add(action.stringValue)
                    if (action.intValue != 0) add(action.intValue.toString())
                    if (action.boolValue) add(ruEn("да", "yes"))
                }
            }
            if (extras.isEmpty()) base else "$base (${extras.joinToString(", ")})"
        }
    }

    /**
     * Display label for an ELM metric id in automation summaries.
     * Jetour UDS uses [ElmMetric.JetourUds.pid].name (RU overlay via [JetourUdsNameCatalog]
     * when the catalog is loaded) — same primary text as the OBD widget / picker.
     * Falls back to the raw id only when the metric is still unknown.
     */
    fun elmMetricLabel(elmPidId: String): String {
        val key = elmPidId.trim()
        if (key.isEmpty()) return key
        return when (val metric = ElmMetricCatalog.fromId(key)) {
            is ElmMetric.JetourUds -> metric.pid.name
            is ElmMetric.Mode01 -> metric.displayNameFallback
            null -> JetourUdsNameCatalog.name(key) ?: key
        }
    }

    private fun elmMetricSuffix(signal: AutomationSignalId, elmPidId: String): String {
        if (signal != AutomationSignalId.ELM327_METRIC) return ""
        val key = elmPidId.trim()
        if (key.isEmpty()) return ""
        return " · ${elmMetricLabel(key)}"
    }

    private fun pressKindLabel(kind: AutomationWidgetPressKind): String = when (kind) {
        AutomationWidgetPressKind.SINGLE -> ruEn("одиночное", "single")
        AutomationWidgetPressKind.DOUBLE -> ruEn("двойное", "double")
    }

    private fun hardKeyStatusLabel(status: AutomationHardKeyStatus): String = when (status) {
        AutomationHardKeyStatus.PRESSED -> ruEn("нажатие", "pressed")
        AutomationHardKeyStatus.RELEASED -> ruEn("отпускание", "released")
        AutomationHardKeyStatus.SINGLE -> ruEn("одиночное", "single")
        AutomationHardKeyStatus.DOUBLE -> ruEn("двойное", "double")
        AutomationHardKeyStatus.LONG -> ruEn("долгое", "long")
    }

    private fun espBleActLabel(act: AutomationEspBleBtnAction): String = when (act) {
        AutomationEspBleBtnAction.PRESS -> ruEn("нажатие", "press")
        AutomationEspBleBtnAction.DOUBLE -> ruEn("двойное", "double")
        AutomationEspBleBtnAction.TRIPLE -> ruEn("тройное", "triple")
        AutomationEspBleBtnAction.LONG -> ruEn("долгое", "long")
        AutomationEspBleBtnAction.HOLD -> ruEn("удержание", "hold")
    }

    private fun geofenceDirectionLabel(direction: AutomationGeofenceDirection): String = when (direction) {
        AutomationGeofenceDirection.ENTER -> ruEn("Вошёл в зону", "Entered the zone")
        AutomationGeofenceDirection.EXIT -> ruEn("Выехал из зоны", "Left the zone")
    }

    private fun solarEventLabel(event: AutomationSolarEvent): String = when (event) {
        AutomationSolarEvent.SUNRISE -> ruEn("восход", "sunrise")
        AutomationSolarEvent.SUNSET -> ruEn("закат", "sunset")
    }

    private fun solarOffsetLabel(
        direction: AutomationSolarOffsetDirection,
        minutes: Int,
    ): String {
        if (minutes == 0) return ""
        val abs = kotlin.math.abs(minutes)
        return when (direction) {
            AutomationSolarOffsetDirection.BEFORE ->
                ruEn("за $abs мин", "${abs}m before")
            AutomationSolarOffsetDirection.AFTER ->
                ruEn("через $abs мин", "${abs}m after")
        }
    }

    private fun uiStateLabel(state: AutomationUiState): String = when (state) {
        AutomationUiState.SERVICE_RUNNING ->
            ruEn("Фоновая служба запущена", "Background service started")
        AutomationUiState.MAIN_SCREEN_OPEN ->
            ruEn("Открыт главный экран", "Home screen opened")
        AutomationUiState.MENU_OPEN ->
            ruEn("Открыто меню", "Menu is open")
    }

    private fun formatTimeCondition(condition: AutomationCondition.Time): String {
        val parts = buildList {
            condition.after?.let {
                add(
                    ruEn(
                        "после %02d:%02d".format(it.hour, it.minute),
                        "after %02d:%02d".format(it.hour, it.minute),
                    ),
                )
            }
            condition.before?.let {
                add(
                    ruEn(
                        "до %02d:%02d".format(it.hour, it.minute),
                        "before %02d:%02d".format(it.hour, it.minute),
                    ),
                )
            }
        }
        return parts.joinToString(", ").ifBlank { ruEn("Время", "Time") }
    }

    private fun formatDurationMillis(ms: Long): String = when {
        ms >= 3_600_000L && ms % 3_600_000L == 0L ->
            ruEn("${ms / 3_600_000L} ч", "${ms / 3_600_000L} h")
        ms >= 60_000L && ms % 60_000L == 0L ->
            ruEn("${ms / 60_000L} мин", "${ms / 60_000L} min")
        ms >= 1_000L && ms % 1_000L == 0L ->
            ruEn("${ms / 1_000L} с", "${ms / 1_000L} s")
        else -> ruEn("$ms мс", "$ms ms")
    }

    private fun formatNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    /**
     * Label for the target of SET / TRUNK_PULSE (e.g. drive-mode ECO/NOR/SPT).
     * Uses the same [AutomationCanCatalogEntry.valueLabel] wording as the editor dropdown.
     */
    private fun canCommandSetValueLabel(
        action: AutomationAction.CanCommand,
        entry: AutomationCanCatalogEntry?,
    ): String {
        val displayValue = action.value
        return entry?.valueLabel(displayValue) ?: displayValue.toString()
    }
}
