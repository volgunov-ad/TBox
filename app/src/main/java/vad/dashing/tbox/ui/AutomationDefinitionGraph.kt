package vad.dashing.tbox.ui

import vad.dashing.tbox.ruEn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import vad.dashing.tbox.automation.AutomationAction
import vad.dashing.tbox.automation.AutomationDefinition
import vad.dashing.tbox.automation.AutomationRunTraceCapture
import vad.dashing.tbox.automation.AutomationTrigger
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxTitle

/**
 * View-only graph of an automation: triggers (OR) → conditions (AND) → actions.
 * Replaces the form in the editor when Graph mode is selected.
 */
@Composable
internal fun AutomationDefinitionGraph(
    definition: AutomationDefinition,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = ruEn("Только просмотр", "View only"),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            GraphSectionTitle(ruEn("Триггеры (ИЛИ)", "Triggers (OR)"))
        }
        if (definition.triggers.isEmpty()) {
            item {
                GraphNode(
                    title = ruEn("Нет триггеров", "No triggers"),
                    body = "",
                    accent = MaterialTheme.colorScheme.outline,
                )
            }
        } else {
            itemsIndexed(definition.triggers) { index, trigger ->
                GraphNode(
                    title = ruEn("Триггер #${trigger.id}", "Trigger #${trigger.id}"),
                    body = triggerGraphBody(trigger),
                    accent = MaterialTheme.colorScheme.primary,
                )
                if (index < definition.triggers.lastIndex) {
                    GraphConnector(ruEn("или", "or"))
                }
            }
        }
        item { GraphConnector("↓") }
        item {
            GraphSectionTitle(ruEn("Условия (И)", "Conditions (AND)"))
        }
        item {
            Text(
                text = ruEn(
                    "Ожидание условия: ${definition.conditionWaitMillis} мс",
                    "Condition wait: ${definition.conditionWaitMillis} ms",
                ),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (definition.conditions.isEmpty()) {
            item {
                GraphNode(
                    title = ruEn("Без условий", "No conditions"),
                    body = ruEn("Всегда переходить к действиям", "Always continue to actions"),
                    accent = MaterialTheme.colorScheme.tertiary,
                )
            }
        } else {
            itemsIndexed(definition.conditions) { index, condition ->
                GraphNode(
                    title = ruEn("Условие ${index + 1}", "Condition ${index + 1}"),
                    body = AutomationRunTraceCapture.conditionSummary(condition),
                    accent = MaterialTheme.colorScheme.tertiary,
                )
                if (index < definition.conditions.lastIndex) {
                    GraphConnector(ruEn("и", "and"))
                }
            }
        }
        item { GraphConnector("↓") }
        item {
            GraphSectionTitle(ruEn("Действия", "Actions"))
        }
        if (definition.actions.isEmpty()) {
            item {
                GraphNode(
                    title = ruEn("Нет действий", "No actions"),
                    body = "",
                    accent = MaterialTheme.colorScheme.outline,
                )
            }
        } else {
            itemsIndexed(definition.actions) { index, action ->
                ActionGraphNodes(index = index, action = action, depth = 0)
            }
        }
        item {
            androidx.compose.foundation.layout.Spacer(
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun ActionGraphNodes(index: Int, action: AutomationAction, depth: Int) {
    when (action) {
        is AutomationAction.IfThenElse -> {
            GraphNode(
                title = ruEn("Если ${index + 1}", "If ${index + 1}"),
                body = AutomationRunTraceCapture.conditionSummary(action.condition),
                accent = MaterialTheme.colorScheme.secondary,
            )
            GraphConnector(ruEn("то", "then"))
            action.thenActions.forEachIndexed { nestedIndex, nested ->
                ActionGraphNodes(nestedIndex, nested, depth + 1)
            }
            if (action.elseActions.isNotEmpty()) {
                GraphConnector(ruEn("иначе", "else"))
                action.elseActions.forEachIndexed { nestedIndex, nested ->
                    ActionGraphNodes(nestedIndex, nested, depth + 1)
                }
            }
        }
        else -> {
            GraphNode(
                title = ruEn("Действие ${index + 1}", "Action ${index + 1}"),
                body = AutomationRunTraceCapture.actionSummary(action),
                accent = MaterialTheme.colorScheme.secondary,
                indent = depth,
            )
        }
    }
}

@Composable
private fun GraphSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.tboxTitle,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun GraphConnector(label: String) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GraphNode(
    title: String,
    body: String,
    accent: androidx.compose.ui.graphics.Color,
    indent: Int = 0,
) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (indent * 12).dp)
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), shape)
            .padding(12.dp)
            .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (body.isNotBlank()) {
            Text(
                text = body,
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun triggerGraphBody(trigger: AutomationTrigger): String {
    val kind = AutomationRunTraceCapture.triggerKind(trigger)
    val configured = AutomationRunTraceCapture.triggerConfigured(trigger)
    return "$kind · $configured"
}
