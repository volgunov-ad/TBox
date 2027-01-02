package vad.dashing.tbox.ui

import vad.dashing.tbox.ruEn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import vad.dashing.tbox.AUTOMATION_TRIGGER_ID_MAX_CHARS
import vad.dashing.tbox.R
import vad.dashing.tbox.location.GeoCoordinateParse
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.automation.AutomationComparison
import vad.dashing.tbox.automation.AutomationCondition
import vad.dashing.tbox.automation.AutomationDefinition
import vad.dashing.tbox.automation.AutomationGeofencePresence
import vad.dashing.tbox.automation.AutomationUiState
import vad.dashing.tbox.automation.AUTOMATION_MAX_CONDITION_DEPTH
import vad.dashing.tbox.automation.AutomationSignalCatalog
import vad.dashing.tbox.automation.AutomationSignalId
import vad.dashing.tbox.automation.isBleRelaySignal
import vad.dashing.tbox.automation.AutomationSignalSource
import vad.dashing.tbox.automation.AutomationSignalValueType
import vad.dashing.tbox.automation.AUTOMATION_SOLAR_MAX_OFFSET_MINUTES
import vad.dashing.tbox.automation.AutomationClock
import vad.dashing.tbox.automation.AutomationSolarEvent
import vad.dashing.tbox.automation.AutomationSolarHints
import vad.dashing.tbox.automation.AutomationSolarInstant
import vad.dashing.tbox.automation.AutomationSolarOffsetDirection
import vad.dashing.tbox.automation.AutomationTimeOfDay
import vad.dashing.tbox.automation.AutomationWeekday
import vad.dashing.tbox.automation.automationWeekdayShortLabel
import vad.dashing.tbox.automation.WifiStaController
import vad.dashing.tbox.automation.WifiStaSsid
import vad.dashing.tbox.automation.sortedByAutomationLabel
import vad.dashing.tbox.esp.EspBleDeviceNamesCodec
import vad.dashing.tbox.esp.EspCompanionRepository
import vad.dashing.tbox.esp.normalizeEspBleMac
import vad.dashing.tbox.location.GeoDisplayRepository
import vad.dashing.tbox.obd.ElmMetric
import vad.dashing.tbox.obd.ElmMetricCatalog
import vad.dashing.tbox.obd.ElmMetricPickerOptions
import vad.dashing.tbox.obd.ObdPid
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun <T> AutomationDropdown(
    label: String,
    value: T,
    options: List<T>,
    optionLabel: (T) -> String,
    onValueChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    optionSupportingLabel: ((T) -> String)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    var menuWidth by remember { mutableStateOf(0.dp) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val hideIme = remember(focusManager, keyboardController) {
        {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }
    // Popup restores the previous TextField after dismiss, which reopens the IME.
    // Skip the initial expanded=false so a newly composed dropdown does not steal
    // focus from a field the user just tapped.
    var menuHadOpened by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            menuHadOpened = true
            hideIme()
            return@LaunchedEffect
        }
        if (!menuHadOpened) return@LaunchedEffect
        hideIme()
        delay(64)
        hideIme()
    }
    val openMenu = rememberWrappedOnClick {
        hideIme()
        expanded = true
    }
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = openMenu,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        menuWidth = with(density) { size.width.toDp() }
                    },
            ) {
                Text(
                    text = optionLabel(value),
                    style = MaterialTheme.typography.tboxTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Start,
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = {
                    hideIme()
                    expanded = false
                },
                modifier = Modifier.width(menuWidth.coerceAtLeast(280.dp)),
            ) {
                options.forEach { option ->
                    key(option) {
                        val menuItemClick = rememberWrappedOnClick {
                            hideIme()
                            expanded = false
                            onValueChange(option)
                        }
                        DropdownMenuItem(
                            text = {
                                val supporting = optionSupportingLabel?.invoke(option).orEmpty()
                                if (supporting.isBlank()) {
                                    Text(
                                        text = optionLabel(option),
                                        style = MaterialTheme.typography.tboxTitle,
                                    )
                                } else {
                                    Column {
                                        Text(
                                            text = optionLabel(option),
                                            style = MaterialTheme.typography.tboxTitle,
                                        )
                                        Text(
                                            text = supporting,
                                            style = MaterialTheme.typography.tboxCaption,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                            onClick = menuItemClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AutomationCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
internal fun AutomationButtonLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.tboxButton)
}

@Composable
internal fun AutomationBodyText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.tboxBody,
        color = color,
    )
}

@Composable
internal fun AutomationTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.tboxCaption,
            )
        },
        singleLine = singleLine,
        minLines = minLines,
        trailingIcon = trailingIcon,
        textStyle = MaterialTheme.typography.tboxTitle.copy(
            color = MaterialTheme.colorScheme.onSurface,
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedBorderColor = MaterialTheme.colorScheme.outline,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            cursorColor = MaterialTheme.colorScheme.primary,
        ),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    )
}

@Composable
internal fun AutomationDoubleField(
    label: String,
    value: Double,
    onValueChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf(formatAutomationNumber(value)) }
    LaunchedEffect(value) {
        if (value.isFinite() && draft.replace(',', '.').toDoubleOrNull() != value) {
            draft = formatAutomationNumber(value)
        }
    }
    AutomationTextField(
        value = draft,
        onValueChange = { next ->
            draft = next
            onValueChange(
                next.replace(',', '.').toDoubleOrNull()?.takeIf(Double::isFinite)
                    ?: Double.NaN,
            )
        },
        label = label,
        modifier = modifier,
    )
}

@Composable
internal fun AutomationIntField(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) {
        if (value != Int.MIN_VALUE && draft.toIntOrNull() != value) {
            draft = value.toString()
        }
    }
    AutomationTextField(
        value = draft,
        onValueChange = { next ->
            draft = next
            onValueChange(next.toIntOrNull() ?: Int.MIN_VALUE)
        },
        label = label,
        modifier = modifier,
    )
}

@Composable
internal fun AutomationSecondsField(
    label: String,
    valueMillis: Long,
    onValueChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seconds = valueMillis / 1_000.0
    var draft by remember { mutableStateOf(formatAutomationNumber(seconds)) }
    LaunchedEffect(valueMillis) {
        if (valueMillis >= 0L) {
            val parsed = draft.replace(',', '.').toDoubleOrNull()
            if (parsed == null || (parsed * 1_000.0).toLong() != valueMillis) {
                draft = formatAutomationNumber(seconds)
            }
        }
    }
    AutomationTextField(
        value = draft,
        onValueChange = { next ->
            draft = next
            val millis = next.replace(',', '.').toDoubleOrNull()
                ?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { (it * 1_000.0).toLong() }
                ?: -1L
            onValueChange(millis)
        },
        label = label,
        modifier = modifier,
    )
}

@Composable
internal fun AutomationConditionEditor(
    condition: AutomationCondition,
    triggerIds: List<String>,
    apps: List<LaunchableAppEntry>,
    onChange: (AutomationCondition) -> Unit,
    modifier: Modifier = Modifier,
    depth: Int = 0,
    peerAutomations: List<AutomationDefinition> = emptyList(),
) {
    val kind = conditionKind(condition)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AutomationDropdown(
            label = ruEn("Тип условия", "Condition type"),
            value = kind,
            options = ConditionUiKind.entries.sortedByAutomationLabel { it.label() },
            optionLabel = ConditionUiKind::label,
            onValueChange = { selected ->
                onChange(defaultCondition(selected, triggerIds, peerAutomations))
            },
        )
        when (condition) {
            AutomationCondition.Always -> AutomationBodyText(ruEn("Всегда истинно", "Always true"))
            is AutomationCondition.Numeric -> NumericConditionFields(condition, onChange)
            is AutomationCondition.State -> StateConditionFields(condition, apps, onChange)
            is AutomationCondition.Time -> TimeConditionFields(condition, onChange)
            is AutomationCondition.Solar -> SolarConditionFields(condition, onChange)
            is AutomationCondition.TriggeredBy -> {
                if (triggerIds.isEmpty()) {
                    AutomationBodyText(ruEn("Нет триггеров", "No triggers"))
                } else {
                    Text(
                        text = ruEn("Подходящие ID триггеров", "Matching trigger IDs"),
                        style = MaterialTheme.typography.tboxTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    triggerIds.forEach { triggerId ->
                        key(triggerId) {
                            val selected = triggerId in condition.triggerIds
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = selected,
                                    onCheckedChange = rememberWrappedOnCheckedChange { checked ->
                                        val ids = if (checked) {
                                            condition.triggerIds + triggerId
                                        } else {
                                            condition.triggerIds - triggerId
                                        }
                                        onChange(AutomationCondition.TriggeredBy(ids))
                                    },
                                )
                                AutomationBodyText(triggerId)
                            }
                        }
                    }
                }
            }

            is AutomationCondition.All -> ConditionGroupFields(
                title = ruEn("Все условия", "All conditions"),
                conditions = condition.conditions,
                triggerIds = triggerIds,
                apps = apps,
                peerAutomations = peerAutomations,
                onChange = { onChange(AutomationCondition.All(it)) },
                depth = depth,
            )

            is AutomationCondition.Any -> ConditionGroupFields(
                title = ruEn("Любое условие", "Any condition"),
                conditions = condition.conditions,
                triggerIds = triggerIds,
                apps = apps,
                peerAutomations = peerAutomations,
                onChange = { onChange(AutomationCondition.Any(it)) },
                depth = depth,
            )

            is AutomationCondition.Not -> {
                if (depth < AUTOMATION_MAX_CONDITION_DEPTH) {
                    AutomationConditionEditor(
                        condition = condition.condition,
                        triggerIds = triggerIds,
                        apps = apps,
                        peerAutomations = peerAutomations,
                        onChange = { onChange(AutomationCondition.Not(it)) },
                        modifier = Modifier.padding(start = 12.dp),
                        depth = depth + 1,
                    )
                }
            }

            is AutomationCondition.Geofence -> GeofenceConditionFields(condition, onChange)
            is AutomationCondition.UiState -> UiStateConditionFields(condition, onChange)
            is AutomationCondition.TriggerWidget -> TriggerWidgetConditionFields(condition, onChange)
            is AutomationCondition.AutomationEnabled ->
                AutomationEnabledConditionFields(condition, peerAutomations, onChange)
            is AutomationCondition.AdbTcp -> AdbTcpConditionFields(condition, onChange)
        }
    }
}

@Composable
private fun NumericConditionFields(
    condition: AutomationCondition.Numeric,
    onChange: (AutomationCondition) -> Unit,
) {
    val signals = AutomationSignalCatalog.pickerSignalsOfType(AutomationSignalValueType.NUMBER)
    val signalOptions = remember(signals) { signals.toAutomationSignalOptions() }
    AutomationSearchablePickerField(
        label = ruEn("Сигнал", "Signal"),
        value = condition.signal,
        options = signalOptions,
        optionLabel = { AutomationSignalCatalog.get(it).label },
        onValueChange = { signal ->
            onChange(
                condition.copy(
                    signal = signal,
                    source = AutomationSignalCatalog.resolveSource(signal, condition.source),
                    mac = if (signal == AutomationSignalId.ESP_BLE_BATTERY) {
                        condition.mac.ifBlank {
                            EspCompanionRepository.bleMacs.value.firstOrNull().orEmpty()
                        }
                    } else {
                        ""
                    },
                    elmPidId = if (signal == AutomationSignalId.ELM327_METRIC) {
                        condition.elmPidId.ifBlank { ObdPid.RPM.id }
                    } else {
                        ""
                    },
                ),
            )
        },
    )
    AutomationSignalValueHint(condition.signal)
    if (condition.signal == AutomationSignalId.ESP_BLE_BATTERY) {
        AutomationEspBleDevicePicker(
            label = ruEn("Устройство", "Device"),
            mac = condition.mac,
            onValueChange = { onChange(condition.copy(mac = it)) },
        )
    }
    if (condition.signal == AutomationSignalId.ELM327_METRIC) {
        val elmParamLabel = stringResource(R.string.obd_metric_pid_title)
        AutomationElmMetricPicker(
            label = elmParamLabel,
            elmPidId = condition.elmPidId,
            onValueChange = { onChange(condition.copy(elmPidId = it)) },
            dialogTitle = elmParamLabel,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AutomationDropdown(
            label = ruEn("Источник", "Source"),
            value = AutomationSignalCatalog.resolveSource(condition.signal, condition.source),
            options = AutomationSignalCatalog.sourcesForUi(condition.signal),
            optionLabel = ::automationSourceLabel,
            onValueChange = { onChange(condition.copy(source = it)) },
            modifier = Modifier.weight(1f),
        )
        AutomationDropdown(
            label = ruEn("Сравнение", "Comparison"),
            value = condition.comparison,
            options = AutomationComparison.entries,
            optionLabel = ::automationComparisonLabel,
            onValueChange = { onChange(condition.copy(comparison = it)) },
            modifier = Modifier.weight(1f),
        )
        AutomationDoubleField(
            label = ruEn("Значение", "Value"),
            value = condition.expectedValue,
            onValueChange = { onChange(condition.copy(expectedValue = it)) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StateConditionFields(
    condition: AutomationCondition.State,
    apps: List<LaunchableAppEntry>,
    onChange: (AutomationCondition) -> Unit,
) {
    val signals = AutomationSignalCatalog.pickerSignalsOfType(AutomationSignalValueType.STATE)
    val signalOptions = remember(signals) { signals.toAutomationSignalOptions() }
    AutomationSearchablePickerField(
        label = ruEn("Сигнал", "Signal"),
        value = condition.signal,
        options = signalOptions,
        optionLabel = { AutomationSignalCatalog.get(it).label },
        onValueChange = { signal ->
            val descriptor = AutomationSignalCatalog.get(signal)
            onChange(
                condition.copy(
                    signal = signal,
                    source = AutomationSignalCatalog.resolveSource(signal, condition.source),
                    expectedState = automationExpectedStateForSignal(
                        signal,
                        condition.expectedState,
                    ),
                    relayId = if (isBleRelaySignal(signal)) condition.relayId else "",
                    relayChannel = if (isBleRelaySignal(signal)) condition.relayChannel else 0,
                ),
            )
        },
    )
    AutomationSignalValueHint(condition.signal)
    if (isBleRelaySignal(condition.signal)) {
        BleRelaySignalTargetFields(
            relayId = condition.relayId,
            relayChannel = condition.relayChannel,
            legacyIndex = if (condition.signal == AutomationSignalId.ESP_BLE_RELAY_1) 1 else 0,
        ) { id, channel ->
            onChange(condition.copy(relayId = id, relayChannel = channel))
        }
    }
    val descriptor = AutomationSignalCatalog.get(condition.signal)
    val isForegroundApp = condition.signal == AutomationSignalId.FOREGROUND_APP
    val isWifiSsid = condition.signal == AutomationSignalId.WIFI_SSID
    val isBluetoothDevice = condition.signal == AutomationSignalId.BLUETOOTH_DEVICE
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AutomationDropdown(
            label = ruEn("Сравнение", "Match"),
            value = condition.negate,
            options = listOf(false, true),
            optionLabel = { negated ->
                if (negated) ruEn("не равно", "is not") else ruEn("равно", "equals")
            },
            onValueChange = { onChange(condition.copy(negate = it)) },
            modifier = Modifier.weight(1f),
        )
        AutomationDropdown(
            label = ruEn("Источник", "Source"),
            value = AutomationSignalCatalog.resolveSource(condition.signal, condition.source),
            options = AutomationSignalCatalog.sourcesForUi(descriptor.id),
            optionLabel = ::automationSourceLabel,
            onValueChange = { onChange(condition.copy(source = it)) },
            modifier = Modifier.weight(1f),
        )
        if (!isForegroundApp && !isWifiSsid && !isBluetoothDevice) {
            if (descriptor.stateOptions.isNotEmpty()) {
                AutomationDropdown(
                    label = ruEn("Состояние", "State"),
                    value = condition.expectedState,
                    options = stateOptionsWithCurrent(descriptor.stateOptions, condition.expectedState),
                    optionLabel = { automationStateLabel(condition.signal, it) },
                    onValueChange = { onChange(condition.copy(expectedState = it)) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                AutomationTextField(
                    value = condition.expectedState,
                    onValueChange = { onChange(condition.copy(expectedState = it)) },
                    label = ruEn("Состояние", "State"),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    if (isForegroundApp) {
        AutomationPackagePicker(
            label = ruEn("Приложение", "App"),
            packageName = condition.expectedState,
            apps = apps,
            onValueChange = { onChange(condition.copy(expectedState = it)) },
        )
    }
    if (isWifiSsid) {
        AutomationWifiSsidPicker(
            label = ruEn("Точка доступа", "Hotspot"),
            ssid = condition.expectedState,
            includeNone = true,
            onValueChange = { onChange(condition.copy(expectedState = it)) },
        )
    }
    if (isBluetoothDevice) {
        AutomationBluetoothDevicePicker(
            label = ruEn("Устройство", "Device"),
            address = condition.expectedState,
            includeNone = true,
            onValueChange = { onChange(condition.copy(expectedState = it)) },
        )
    }
}

@Composable
private fun TimeConditionFields(
    condition: AutomationCondition.Time,
    onChange: (AutomationCondition) -> Unit,
) {
    SettingSwitch(
        isChecked = condition.after != null,
        onCheckedChange = { enabled ->
            onChange(
                condition.copy(
                    after = if (enabled) {
                        condition.after ?: AutomationTimeOfDay.DEFAULT
                    } else {
                        null
                    },
                ),
            )
        },
        text = ruEn("После", "After"),
        description = "",
        enabled = true,
    )
    if (condition.after != null) {
        AutomationTimeOfDayPicker(
            label = ruEn("После", "After"),
            value = condition.after,
            onValueChange = { onChange(condition.copy(after = it)) },
        )
    }
    SettingSwitch(
        isChecked = condition.before != null,
        onCheckedChange = { enabled ->
            onChange(
                condition.copy(
                    before = if (enabled) {
                        condition.before ?: AutomationTimeOfDay(6, 0)
                    } else {
                        null
                    },
                ),
            )
        },
        text = ruEn("До", "Before"),
        description = "",
        enabled = true,
    )
    if (condition.before != null) {
        AutomationTimeOfDayPicker(
            label = ruEn("До", "Before"),
            value = condition.before,
            onValueChange = { onChange(condition.copy(before = it)) },
        )
    }
    AutomationWeekdayPicker(
        selected = condition.weekdays,
        onChange = { onChange(condition.copy(weekdays = it)) },
        caption = ruEn("Ничего не отмечено — любой день. Если «после» позже «до», окно идёт через полночь.", "Nothing selected — any day. If “after” is later than “before”, the window runs through midnight."),
    )
}

@Composable
private fun SolarConditionFields(
    condition: AutomationCondition.Solar,
    onChange: (AutomationCondition) -> Unit,
) {
    SettingSwitch(
        isChecked = condition.after != null,
        onCheckedChange = { enabled ->
            onChange(
                condition.copy(
                    after = if (enabled) {
                        condition.after ?: AutomationSolarInstant()
                    } else {
                        null
                    },
                ),
            )
        },
        text = ruEn("После", "After"),
        description = "",
        enabled = true,
    )
    condition.after?.let { after ->
        AutomationSolarInstantFields(
            instant = after,
            onChange = { onChange(condition.copy(after = it)) },
        )
    }
    SettingSwitch(
        isChecked = condition.before != null,
        onCheckedChange = { enabled ->
            onChange(
                condition.copy(
                    before = if (enabled) {
                        condition.before ?: AutomationSolarInstant(
                            event = AutomationSolarEvent.SUNRISE,
                        )
                    } else {
                        null
                    },
                ),
            )
        },
        text = ruEn("До", "Before"),
        description = "",
        enabled = true,
    )
    condition.before?.let { before ->
        AutomationSolarInstantFields(
            instant = before,
            onChange = { onChange(condition.copy(before = it)) },
        )
    }
    AutomationWeekdayPicker(
        selected = condition.weekdays,
        onChange = { onChange(condition.copy(weekdays = it)) },
        caption = ruEn("Ничего не отмечено — любой день. Если «после» позже «до», окно идёт через полночь. ", "Nothing selected — any day. If “after” is later than “before”, the window runs through midnight. ") +
            ruEn("Нет геопозиции или нет восхода/заката — условие ложно.", "No location, or no sunrise/sunset — the condition is false."),
    )
}

@Composable
internal fun AutomationSolarInstantFields(
    instant: AutomationSolarInstant,
    onChange: (AutomationSolarInstant) -> Unit,
) {
    val geo by GeoDisplayRepository.state.collectAsStateWithLifecycle()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AutomationDropdown(
            label = ruEn("Событие", "Event"),
            value = instant.event,
            options = AutomationSolarEvent.entries,
            optionLabel = { event ->
                when (event) {
                    AutomationSolarEvent.SUNRISE -> ruEn("Восход", "Sunrise")
                    AutomationSolarEvent.SUNSET -> ruEn("Закат", "Sunset")
                }
            },
            onValueChange = { onChange(instant.copy(event = it)) },
            modifier = Modifier.weight(1f),
        )
        AutomationDropdown(
            label = ruEn("Смещение", "Offset"),
            value = instant.offsetDirection,
            options = AutomationSolarOffsetDirection.entries,
            optionLabel = { direction ->
                when (direction) {
                    AutomationSolarOffsetDirection.BEFORE -> ruEn("До", "Before")
                    AutomationSolarOffsetDirection.AFTER -> ruEn("После", "After")
                }
            },
            onValueChange = { onChange(instant.copy(offsetDirection = it)) },
            modifier = Modifier.weight(1f),
        )
        AutomationIntField(
            label = ruEn("Минуты, 0–$AUTOMATION_SOLAR_MAX_OFFSET_MINUTES", "Minutes, 0–$AUTOMATION_SOLAR_MAX_OFFSET_MINUTES"),
            value = instant.offsetMinutes,
            onValueChange = { raw ->
                // Skip empty draft; do not clamp here or the field fights typing.
                if (raw == Int.MIN_VALUE) return@AutomationIntField
                onChange(instant.copy(offsetMinutes = raw))
            },
            modifier = Modifier.weight(1f),
        )
    }
    val hint = solarInstantHint(instant, geo.latitude, geo.longitude)
    Text(
        text = hint,
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun solarInstantHint(
    instant: AutomationSolarInstant,
    latitude: Double,
    longitude: Double,
): String = AutomationSolarHints.todayCaption(
    instant = instant,
    latitude = latitude,
    longitude = longitude,
    wall = AutomationClock.System.wallTime(),
)

@Composable
private fun ConditionGroupFields(
    title: String,
    conditions: List<AutomationCondition>,
    triggerIds: List<String>,
    apps: List<LaunchableAppEntry>,
    peerAutomations: List<AutomationDefinition>,
    onChange: (List<AutomationCondition>) -> Unit,
    depth: Int,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.tboxTitle,
        color = MaterialTheme.colorScheme.onSurface,
    )
    if (depth >= AUTOMATION_MAX_CONDITION_DEPTH) {
        AutomationBodyText(ruEn("Достигнута максимальная вложенность", "Maximum nesting reached"))
        return
    }
    conditions.forEachIndexed { index, nested ->
        key(index) {
            AutomationConditionEditor(
                condition = nested,
                triggerIds = triggerIds,
                apps = apps,
                peerAutomations = peerAutomations,
                onChange = { changed ->
                    onChange(conditions.toMutableList().also { it[index] = changed })
                },
                modifier = Modifier.padding(start = 12.dp),
                depth = depth + 1,
            )
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    onChange(conditions.filterIndexed { i, _ -> i != index })
                },
            ) {
                AutomationButtonLabel(ruEn("Удалить условие", "Delete condition"))
            }
        }
    }
    OutlinedButton(
        onClick = rememberWrappedOnClick { onChange(conditions + defaultNumericCondition()) },
    ) {
        AutomationButtonLabel(ruEn("Добавить условие", "Add condition"))
    }
}

internal fun defaultNumericCondition(): AutomationCondition.Numeric {
    val signal = AutomationSignalId.ENGINE_RPM
    return AutomationCondition.Numeric(
        signal = signal,
        source = AutomationSignalCatalog.preferredSource(signal),
        comparison = AutomationComparison.ABOVE,
        expectedValue = 1_000.0,
    )
}

private enum class ConditionUiKind {
    ALWAYS,
    NUMERIC,
    STATE,
    GEOFENCE,
    UI_STATE,
    TRIGGER_WIDGET,
    AUTOMATION_ENABLED,
    ADB_TCP,
    TRIGGERED_BY,
    TIME,
    SOLAR,
    ALL,
    ANY,
    NOT;

    fun label(): String = when (this) {
        ALWAYS -> ruEn("Всегда", "Always")
        NUMERIC -> ruEn("Числовое сравнение", "Numeric comparison")
        STATE -> ruEn("Состояние", "State")
        GEOFENCE -> ruEn("Геозона", "Geofence")
        UI_STATE -> ruEn("Состояние приложения", "App state")
        TRIGGER_WIDGET -> ruEn("Виджет-триггер", "Widget trigger")
        AUTOMATION_ENABLED -> ruEn("Автоматизация включена", "Automation on")
        ADB_TCP -> "ADB TCP"
        TRIGGERED_BY -> ruEn("Сработал триггер", "Trigger fired")
        TIME -> ruEn("Время", "Time")
        SOLAR -> ruEn("Восход / закат", "Sunrise / sunset")
        ALL -> ruEn("И — все", "AND — all")
        ANY -> ruEn("ИЛИ — любое", "OR — any")
        NOT -> ruEn("НЕ", "NOT")
    }
}

private fun conditionKind(condition: AutomationCondition): ConditionUiKind = when (condition) {
    AutomationCondition.Always -> ConditionUiKind.ALWAYS
    is AutomationCondition.Numeric -> ConditionUiKind.NUMERIC
    is AutomationCondition.State -> ConditionUiKind.STATE
    is AutomationCondition.Geofence -> ConditionUiKind.GEOFENCE
    is AutomationCondition.UiState -> ConditionUiKind.UI_STATE
    is AutomationCondition.TriggerWidget -> ConditionUiKind.TRIGGER_WIDGET
    is AutomationCondition.AutomationEnabled -> ConditionUiKind.AUTOMATION_ENABLED
    is AutomationCondition.AdbTcp -> ConditionUiKind.ADB_TCP
    is AutomationCondition.TriggeredBy -> ConditionUiKind.TRIGGERED_BY
    is AutomationCondition.Time -> ConditionUiKind.TIME
    is AutomationCondition.Solar -> ConditionUiKind.SOLAR
    is AutomationCondition.All -> ConditionUiKind.ALL
    is AutomationCondition.Any -> ConditionUiKind.ANY
    is AutomationCondition.Not -> ConditionUiKind.NOT
}

private fun defaultCondition(
    kind: ConditionUiKind,
    triggerIds: List<String>,
    peerAutomations: List<AutomationDefinition>,
): AutomationCondition = when (kind) {
    ConditionUiKind.ALWAYS -> AutomationCondition.Always
    ConditionUiKind.NUMERIC -> defaultNumericCondition()
    ConditionUiKind.STATE -> {
        val signal = AutomationSignalId.GEAR_MODE
        AutomationCondition.State(
            signal = signal,
            source = AutomationSignalCatalog.preferredSource(signal),
            expectedState = "P",
        )
    }

    ConditionUiKind.GEOFENCE -> AutomationCondition.Geofence()
    ConditionUiKind.UI_STATE -> AutomationCondition.UiState(
        state = AutomationUiState.SERVICE_RUNNING,
    )

    ConditionUiKind.TRIGGER_WIDGET -> AutomationCondition.TriggerWidget(
        triggerId = "",
        active = true,
    )

    ConditionUiKind.AUTOMATION_ENABLED -> AutomationCondition.AutomationEnabled(
        automationId = peerAutomations.firstOrNull()?.id.orEmpty(),
        enabled = true,
    )

    ConditionUiKind.ADB_TCP -> AutomationCondition.AdbTcp(listening = true)

    ConditionUiKind.TRIGGERED_BY ->
        AutomationCondition.TriggeredBy(triggerIds.firstOrNull()?.let(::setOf).orEmpty())

    ConditionUiKind.TIME -> AutomationCondition.Time(
        after = AutomationTimeOfDay(22, 0),
        before = AutomationTimeOfDay(6, 0),
    )

    ConditionUiKind.SOLAR -> AutomationCondition.Solar(
        after = AutomationSolarInstant(event = AutomationSolarEvent.SUNSET),
        before = AutomationSolarInstant(event = AutomationSolarEvent.SUNRISE),
    )

    ConditionUiKind.ALL -> AutomationCondition.All(listOf(defaultNumericCondition()))
    ConditionUiKind.ANY -> AutomationCondition.Any(listOf(defaultNumericCondition()))
    ConditionUiKind.NOT -> AutomationCondition.Not(defaultNumericCondition())
}

internal fun automationSourceLabel(source: AutomationSignalSource): String =
    vad.dashing.tbox.automation.AutomationDisplayFormat.sourceLabel(source)

internal fun automationComparisonLabel(comparison: AutomationComparison): String =
    vad.dashing.tbox.automation.AutomationDisplayFormat.comparisonLabel(comparison)

internal fun automationStateLabel(value: String): String =
    AutomationSignalCatalog.stateOptionLabel(value)

internal fun automationStateLabel(signal: AutomationSignalId, value: String): String =
    AutomationSignalCatalog.stateOptionLabel(signal, value)

internal fun automationTriggerStateLabel(signal: AutomationSignalId, value: String): String =
    AutomationSignalCatalog.triggerStateOptionLabel(signal, value)

@Composable
private fun GeofenceConditionFields(
    condition: AutomationCondition.Geofence,
    onChange: (AutomationCondition) -> Unit,
) {
    val parsed = GeoCoordinateParse.parse(condition.queryText)
    AutomationTextField(
        value = condition.queryText,
        onValueChange = { text ->
            val point = GeoCoordinateParse.parse(text)
            onChange(
                condition.copy(
                    queryText = text,
                    latitude = point?.lat ?: Double.NaN,
                    longitude = point?.lon ?: Double.NaN,
                ),
            )
        },
        label = ruEn("Координаты или ссылка на точку", "Coordinates or a link to a point"),
        singleLine = false,
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = when {
            parsed != null ->
                ruEn("Распознано: ${formatAutomationGeofenceCoord(parsed.lat)}, ", "Recognized: ${formatAutomationGeofenceCoord(parsed.lat)}, ") +
                    formatAutomationGeofenceCoord(parsed.lon)
            condition.queryText.isBlank() ->
                ruEn("Текущая геопозиция сравнивается с этой точкой и радиусом.", "The current location is compared with this point and radius.")
            else -> ruEn("Строка не распознана", "The line was not recognized")
        },
        style = MaterialTheme.typography.tboxCaption,
        color = if (parsed != null || condition.queryText.isBlank()) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.error
        },
        modifier = Modifier.fillMaxWidth(),
    )
    AutomationDropdown(
        label = ruEn("Положение", "Position"),
        value = condition.presence,
        options = AutomationGeofencePresence.entries,
        optionLabel = {
            when (it) {
                AutomationGeofencePresence.INSIDE -> ruEn("Внутри зоны", "Inside the zone")
                AutomationGeofencePresence.OUTSIDE -> ruEn("Снаружи зоны", "Outside the zone")
            }
        },
        onValueChange = { onChange(condition.copy(presence = it)) },
    )
    AutomationDoubleField(
        label = ruEn("Радиус зоны, м", "Zone radius, m"),
        value = condition.zoneRadiusMeters,
        onValueChange = { onChange(condition.copy(zoneRadiusMeters = it)) },
    )
}

@Composable
private fun UiStateConditionFields(
    condition: AutomationCondition.UiState,
    onChange: (AutomationCondition) -> Unit,
) {
    AutomationDropdown(
        label = ruEn("Состояние приложения", "App state"),
        value = condition.state,
        options = AutomationUiState.entries,
        optionLabel = {
            when (it) {
                AutomationUiState.SERVICE_RUNNING -> ruEn("Фоновая служба запущена", "Background service started")
                AutomationUiState.MAIN_SCREEN_OPEN -> ruEn("Открыт главный экран", "Home screen opened")
                AutomationUiState.MENU_OPEN -> ruEn("Открыто меню", "Menu is open")
            }
        },
        onValueChange = { onChange(condition.copy(state = it)) },
    )
}

@Composable
private fun AdbTcpConditionFields(
    condition: AutomationCondition.AdbTcp,
    onChange: (AutomationCondition) -> Unit,
) {
    val onLabel = stringResource(R.string.automation_adb_tcp_condition_listening_on)
    val offLabel = stringResource(R.string.automation_adb_tcp_condition_listening_off)
    AutomationDropdown(
        label = stringResource(R.string.automation_adb_tcp_condition_state_label),
        value = condition.listening,
        options = listOf(true, false),
        optionLabel = { listening -> if (listening) onLabel else offLabel },
        onValueChange = { onChange(condition.copy(listening = it)) },
    )
    Text(
        text = stringResource(R.string.automation_adb_tcp_condition_hint),
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TriggerWidgetConditionFields(
    condition: AutomationCondition.TriggerWidget,
    onChange: (AutomationCondition) -> Unit,
) {
    AutomationTextField(
        value = condition.triggerId,
        onValueChange = { raw ->
            onChange(condition.copy(triggerId = raw.take(AUTOMATION_TRIGGER_ID_MAX_CHARS)))
        },
        label = ruEn("ID триггера виджета", "Widget trigger ID"),
        modifier = Modifier.fillMaxWidth(),
    )
    AutomationDropdown(
        label = ruEn("Состояние", "State"),
        value = condition.active,
        options = listOf(true, false),
        optionLabel = { if (it) ruEn("Активен", "Active") else ruEn("Не активен", "Inactive") },
        onValueChange = { onChange(condition.copy(active = it)) },
    )
    Text(
        text = ruEn("Тот же ID, что у плитки «Триггер автоматизации» и действия «Триггер виджета».", "The same ID as the “Automation trigger” tile and the “Widget trigger” action."),
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AutomationEnabledConditionFields(
    condition: AutomationCondition.AutomationEnabled,
    peerAutomations: List<AutomationDefinition>,
    onChange: (AutomationCondition) -> Unit,
) {
    AutomationRulePicker(
        label = ruEn("Автоматизация", "Automation"),
        selectedId = condition.automationId,
        peerAutomations = peerAutomations,
        onIdChange = { onChange(condition.copy(automationId = it)) },
    )
    AutomationDropdown(
        label = ruEn("Состояние", "State"),
        value = condition.enabled,
        options = listOf(true, false),
        optionLabel = { if (it) ruEn("Включена", "On") else ruEn("Выключена", "Off") },
        onValueChange = { onChange(condition.copy(enabled = it)) },
    )
    Text(
        text = ruEn("Проверяет флаг enabled правила (не «сейчас выполняется»). ", "Checks the rule’s enabled flag (not “running now”). ") +
            ruEn("Неизвестные id считаются выключенными. Взаимные A↔B петли — ответственность автора.", "Unknown ids are treated as off. Mutual A↔B loops are the author’s responsibility."),
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun AutomationRulePicker(
    label: String,
    selectedId: String,
    peerAutomations: List<AutomationDefinition>,
    onIdChange: (String) -> Unit,
) {
    if (peerAutomations.isEmpty()) {
        AutomationTextField(
            value = selectedId,
            onValueChange = onIdChange,
            label = "$label (id)",
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = ruEn("Список правил пуст — введите id вручную.", "The rule list is empty — enter the id manually."),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    val selected = peerAutomations.firstOrNull { it.id == selectedId }
        ?: peerAutomations.first()
    AutomationDropdown(
        label = label,
        value = selected,
        options = peerAutomations,
        optionLabel = { def ->
            val name = def.name.trim().ifEmpty { ruEn("Без названия", "Untitled") }
            "$name (${def.id.take(8)})"
        },
        onValueChange = { onIdChange(it.id) },
    )
}

private fun formatAutomationGeofenceCoord(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

@Composable
internal fun AutomationTimeOfDayPicker(
    label: String,
    value: AutomationTimeOfDay,
    onValueChange: (AutomationTimeOfDay) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hours = (0..23).toList()
    val minutes = (0..59).toList()
    val safe = if (value.isValid()) value else AutomationTimeOfDay.DEFAULT
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        AutomationDropdown(
            label = ruEn("$label, ч", "$label, h"),
            value = safe.hour,
            options = hours,
            optionLabel = { it.toString().padStart(2, '0') },
            onValueChange = { onValueChange(AutomationTimeOfDay(it, safe.minute)) },
            modifier = Modifier.weight(1f),
        )
        AutomationDropdown(
            label = ruEn("мин", "min"),
            value = safe.minute,
            options = minutes,
            optionLabel = { it.toString().padStart(2, '0') },
            onValueChange = { onValueChange(AutomationTimeOfDay(safe.hour, it)) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun AutomationWeekdayPicker(
    selected: Set<AutomationWeekday>,
    onChange: (Set<AutomationWeekday>) -> Unit,
    caption: String,
) {
    Text(
        text = ruEn("Дни недели", "Days of the week"),
        style = MaterialTheme.typography.tboxTitle,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        AutomationWeekday.entries.forEach { day ->
            val checked = day in selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = rememberWrappedOnCheckedChange { enabled ->
                        onChange(if (enabled) selected + day else selected - day)
                    },
                )
                Text(
                    text = automationWeekdayShortLabel(day),
                    style = MaterialTheme.typography.tboxCaption,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    Text(
        text = caption,
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun AutomationSignalValueHint(signal: AutomationSignalId) {
    val text = AutomationSignalCatalog.get(signal).valueHint()
    if (text.isBlank()) return
    Text(
        text = text,
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal fun stateOptionsWithCurrent(options: List<String>, current: String): List<String> {
    if (current.isBlank()) return options
    return if (options.any { it.equals(current, ignoreCase = true) }) {
        options
    } else {
        listOf(current) + options
    }
}

internal fun automationExpectedStateForSignal(
    signal: AutomationSignalId,
    previous: String,
): String {
    if (signal == AutomationSignalId.FOREGROUND_APP) return ""
    if (signal == AutomationSignalId.WIFI_SSID) return WifiStaSsid.NONE
    if (signal == AutomationSignalId.BLUETOOTH_DEVICE) {
        return vad.dashing.tbox.bluetooth.BluetoothDeviceAddress.NONE
    }
    return AutomationSignalCatalog.get(signal).stateOptions.firstOrNull() ?: previous
}

internal fun automationTriggerExpectedStateForSignal(
    signal: AutomationSignalId,
    previous: String,
): String {
    if (signal == AutomationSignalId.FOREGROUND_APP) return ""
    if (signal == AutomationSignalId.WIFI_SSID) return WifiStaSsid.NONE
    if (signal == AutomationSignalId.BLUETOOTH_DEVICE) {
        return vad.dashing.tbox.bluetooth.BluetoothDeviceAddress.NONE
    }
    return AutomationSignalCatalog.defaultTriggerStateOption(signal) ?: previous
}

@Composable
internal fun AutomationWifiSsidPicker(
    label: String,
    ssid: String,
    includeNone: Boolean,
    onValueChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val saved = remember(context) { WifiStaController.savedSsids(context) }
    val options = buildList {
        if (includeNone) add(WifiStaSsid.NONE)
        add("")
        if (
            ssid.isNotBlank() &&
            !ssid.equals(WifiStaSsid.NONE, ignoreCase = true) &&
            saved.none { it.equals(ssid, ignoreCase = true) }
        ) {
            add(ssid)
        }
        addAll(saved)
    }.distinct()
    AutomationDropdown(
        label = label,
        value = ssid,
        options = options,
        optionLabel = { value ->
            when {
                value.isBlank() -> ruEn("Выберите…", "Choose…")
                value.equals(WifiStaSsid.NONE, ignoreCase = true) -> ruEn("Нет сети", "No network")
                else -> value
            }
        },
        onValueChange = onValueChange,
    )
}

@Composable
internal fun AutomationBluetoothDevicePicker(
    label: String,
    address: String,
    includeNone: Boolean,
    onValueChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val bonded = remember(context) {
        vad.dashing.tbox.bluetooth.BluetoothController.start(context)
        vad.dashing.tbox.bluetooth.BluetoothController.bondedDevices()
    }
    val none = vad.dashing.tbox.bluetooth.BluetoothDeviceAddress.NONE
    val options = buildList {
        if (includeNone) add(none)
        add("")
        if (
            address.isNotBlank() &&
            !address.equals(none, ignoreCase = true) &&
            bonded.none { vad.dashing.tbox.bluetooth.BluetoothDeviceAddress.matches(it.address, address) }
        ) {
            add(address)
        }
        addAll(bonded.map { it.address })
    }.distinct()
    AutomationDropdown(
        label = label,
        value = address,
        options = options,
        optionLabel = { value ->
            when {
                value.isBlank() -> ruEn("Выберите…", "Choose…")
                value.equals(none, ignoreCase = true) -> ruEn("Нет устройства", "No device")
                else -> {
                    val known = bonded.firstOrNull {
                        vad.dashing.tbox.bluetooth.BluetoothDeviceAddress.matches(it.address, value)
                    }
                    if (known == null) {
                        ruEn("Нет среди сопряжённых: $value", "Not among paired devices: $value")
                    } else {
                        known.name.ifBlank { known.address }
                    }
                }
            }
        },
        onValueChange = onValueChange,
    )
}

@Composable
internal fun AutomationPackagePicker(
    label: String,
    packageName: String,
    apps: List<LaunchableAppEntry>,
    onValueChange: (String) -> Unit,
    blankLabel: String = ruEn("Выберите…", "Choose…"),
) {
    val known = apps
        .filter { it.packageName.isNotBlank() }
        .distinctBy { it.packageName }
        .sortedByAutomationLabel { it.label }
        .map { it.packageName }
    val options = buildList {
        add("")
        if (packageName.isNotBlank() && packageName !in known) add(packageName)
        addAll(known)
    }
    AutomationDropdown(
        label = label,
        value = packageName,
        options = options,
        optionLabel = { pkg ->
            when {
                pkg.isBlank() -> blankLabel
                else -> apps.firstOrNull { it.packageName == pkg }?.label
                    ?.let { "$it ($pkg)" } ?: pkg
            }
        },
        onValueChange = onValueChange,
    )
    AutomationTextField(
        value = packageName,
        onValueChange = onValueChange,
        label = ruEn("Пакет приложения", "App package"),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Searchable ELM parameter picker (Mode 01 / ATRV + Jetour UDS).
 * Same dialog pattern as the automation action picker; used by automations and
 * the OBD widget editor.
 */
@Composable
internal fun AutomationElmMetricPicker(
    label: String,
    elmPidId: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    description: String = "",
    unsupportedMode01Pids: Set<Int> = emptySet(),
    unsupportedHint: String = "",
    dialogTitle: String = label,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var catalogReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { ElmMetricCatalog.ensureLoaded(context) }
        catalogReady = true
    }
    val metrics = remember(catalogReady) { ElmMetricCatalog.all() }
    val mode01Group = ruEn("Mode 01 / ATRV", "Mode 01 / ATRV")
    val jetourGroup = ruEn("Jetour UDS", "Jetour UDS")
    val rows = remember(metrics, unsupportedMode01Pids, unsupportedHint, mode01Group, jetourGroup, resources) {
        ElmMetricPickerOptions.build(
            metrics = metrics,
            labelOf = { metric ->
                when (metric) {
                    is ElmMetric.Mode01 -> resources.getString(metric.labelRes)
                    is ElmMetric.JetourUds -> metric.pid.name
                }
            },
            mode01Group = mode01Group,
            jetourGroup = jetourGroup,
            unsupportedMode01Pids = unsupportedMode01Pids,
            unsupportedHint = unsupportedHint,
        )
    }
    val options = remember(rows) {
        rows.map { row ->
            AutomationPickerOption(
                value = row.id,
                label = row.label,
                supportingText = row.supportingText,
                group = row.group,
                keywords = row.keywords,
                key = row.id,
            )
        }
    }
    val resolved = ElmMetricCatalog.fromId(elmPidId)
    val selected = ElmMetricPickerOptions.closedFieldSelectedId(
        elmPidId = elmPidId,
        resolvedId = resolved?.id,
        firstOptionId = options.firstOrNull()?.value.orEmpty(),
    )
    // Dialog filter must go through ElmMetricPickerOptions.filter (same as JVM tests).
    val elmFilter = remember(rows) {
        { query: String, opts: List<AutomationPickerOption<String>> ->
            val byId = rows.associateBy { it.id }
            val filteredRows = ElmMetricPickerOptions.filter(
                rows = opts.mapNotNull { byId[it.value] },
                query = query,
            )
            val order = filteredRows.withIndex().associate { (i, row) -> row.id to i }
            opts.filter { it.value in order }.sortedBy { order.getValue(it.value) }
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        AutomationSearchablePickerField(
            label = label,
            value = selected,
            options = options,
            optionLabel = { id ->
                ElmMetricPickerOptions.closedFieldLabel(
                    selectedId = id,
                    optionLabel = options.firstOrNull { it.value == id }?.label,
                )
            },
            onValueChange = onValueChange,
            enabled = enabled,
            dialogTitle = dialogTitle,
            modifier = Modifier.fillMaxWidth(),
            filterOptions = elmFilter,
        )
        if (description.isNotEmpty()) {
            Text(
                text = description,
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
    }
}

@Composable
internal fun AutomationEspBleDevicePicker(
    label: String,
    mac: String,
    onValueChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val bleMacs by EspCompanionRepository.bleMacs.collectAsStateWithLifecycle()
    val names by EspBleDeviceNamesCodec.flow(context)
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    val selected = normalizeEspBleMac(mac)
    val options = buildList {
        add("")
        if (selected.isNotEmpty() && selected !in bleMacs) add(selected)
        addAll(bleMacs)
    }.distinct()
    AutomationDropdown(
        label = label,
        value = selected,
        options = options,
        optionLabel = { value ->
            when {
                value.isBlank() -> ruEn("Выберите…", "Choose…")
                else -> EspBleDeviceNamesCodec.label(value, names)
            }
        },
        onValueChange = { onValueChange(normalizeEspBleMac(it)) },
    )
    if (selected.isNotEmpty() && selected !in bleMacs) {
        Text(
            text = ruEn("MAC не в allowlist компаньона — обучите пульт снова или выберите другое устройство", "MAC is not in the companion allowlist — teach the remote again or choose another device"),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun formatAutomationNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
