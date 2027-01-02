package vad.dashing.tbox.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.FLOATING_SCREEN_WIDGET_DATA_KEY
import vad.dashing.tbox.FloatingDashboardWidgetConfig
import vad.dashing.tbox.FloatingScreenController
import vad.dashing.tbox.FloatingScreenOp
import vad.dashing.tbox.FloatingScreens
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.errorMessage
import vad.dashing.tbox.label

internal fun performFloatingScreenTileClick(context: Context, cfg: FloatingDashboardWidgetConfig) {
    val message = if (FloatingScreens.isKnownId(cfg.floatingScreenId)) {
        FloatingScreenController.apply(cfg.floatingScreenId, cfg.floatingScreenOp).errorMessage()
    } else {
        context.getString(R.string.floating_screen_choose)
    } ?: return
    Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
}

private data class FloatingScreenOption<T>(val value: T, val label: String) {
    override fun toString(): String = label
}

@Composable
internal fun FloatingScreenWidgetSettingsSection(
    state: WidgetSelectionDialogState,
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    if (state.selectedDataKey != FLOATING_SCREEN_WIDGET_DATA_KEY) return
    val screens by settingsViewModel.floatingScreens.screens.collectAsStateWithLifecycle()
    val options = screens.map { FloatingScreenOption(it.id, it.displayName) }
    val selected = options.firstOrNull { it.value == state.floatingScreenId }
        ?: FloatingScreenOption("", stringResource(R.string.floating_screen_choose))
    val ops = FloatingScreenOp.entries.map { FloatingScreenOption(it, it.label()) }
    Column(modifier = modifier.fillMaxWidth()) {
        SettingDropdownGeneric(
            selectedValue = selected,
            onValueChange = { state.floatingScreenId = it.value },
            text = stringResource(R.string.widget_floating_screen_target),
            description = stringResource(R.string.widget_floating_screen_target_hint),
            enabled = state.togglesEnabled,
            options = options,
            selectorWidth = WidgetDialogDropdownSelectorWidth,
        )
        SettingDropdownGeneric(
            selectedValue = ops.first { it.value == state.floatingScreenOp },
            onValueChange = { state.floatingScreenOp = it.value },
            text = stringResource(R.string.widget_floating_screen_action),
            description = "",
            enabled = state.togglesEnabled,
            options = ops,
            selectorWidth = WidgetDialogDropdownSelectorWidth,
        )
    }
}
