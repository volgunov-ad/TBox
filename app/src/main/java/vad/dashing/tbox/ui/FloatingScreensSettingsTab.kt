package vad.dashing.tbox.ui

import vad.dashing.tbox.errorMessage
import android.content.Context
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.FloatingScreenCommandResult
import vad.dashing.tbox.FloatingScreenConfig
import vad.dashing.tbox.FloatingScreenController
import vad.dashing.tbox.FloatingScreenGeometry
import vad.dashing.tbox.FloatingScreenOp
import vad.dashing.tbox.FloatingScreens
import vad.dashing.tbox.PanelPxBounds
import vad.dashing.tbox.R
import vad.dashing.tbox.ScreenBackgroundMode
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.LeftMenuTabField
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxTitle

/** Parts of [ScreenSettingsContent] that exist only for a floating screen. */
internal class FloatingScreenSettingsSlots(
    val sectionIndex: MutableIntState,
    val mode: ScreenBackgroundMode,
    val commonTop: @Composable () -> Unit,
    val geometry: @Composable () -> Unit,
    val backgroundMode: @Composable () -> Unit,
    val commonBottom: @Composable () -> Unit,
    val buttonsTop: @Composable () -> Unit,
)

internal fun floatingScreenStateRes(config: FloatingScreenConfig, visible: Boolean): List<Int> = buildList {
    add(if (config.enabled) R.string.floating_screen_state_enabled else R.string.floating_screen_state_disabled)
    if (visible) {
        add(R.string.floating_screen_state_visible)
    } else if (config.enabled) {
        add(R.string.floating_screen_state_hidden)
    }
    if (config.panels.isEmpty()) add(R.string.floating_screen_state_empty)
}

private fun applyFromSettings(context: Context, id: String, op: FloatingScreenOp) {
    val result = FloatingScreenController.apply(id, op)
    if (result == FloatingScreenCommandResult.NO_PERMISSION) {
        showOverlayRequirementsDialog(context)
        return
    }
    result.errorMessage()?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
}

@Composable
fun FloatingScreensSettingsTab(
    settingsViewModel: SettingsViewModel,
    currentTheme: Int,
    modifier: Modifier = Modifier,
    onRequestWallpaperStorageAccess: ((() -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = settingsViewModel.floatingScreens
    val screens by store.screens.collectAsStateWithLifecycle()
    val policy by FloatingScreenController.policy.collectAsStateWithLifecycle()
    val tabKey = LeftMenuTabField.FLOATING_SCREENS_SETTINGS.id
    var selectedIndex by rememberPersistedHorizontalSectionIndex(
        tabKey = "$tabKey.screen",
        sectionKeys = FloatingScreens.IDS,
        settingsViewModel = settingsViewModel,
    )
    val sectionIndex = rememberPersistedHorizontalSectionIndex(
        tabKey = tabKey,
        sectionKeys = remember { MainScreenSettingsSection.entries.map { it.name } },
        settingsViewModel = settingsViewModel,
    )
    val id = FloatingScreens.IDS[selectedIndex.coerceIn(0, FloatingScreens.COUNT - 1)]
    val config = screens.firstOrNull { it.id == id } ?: FloatingScreenConfig(id)
    val visible = policy.isRequested(id)
    var dialog by remember(id) { mutableStateOf<FloatingScreenDialog?>(null) }

    fun edit(transform: (FloatingScreenConfig) -> FloatingScreenConfig) = store.update(id, transform)

    Column(modifier = modifier.fillMaxSize().padding(18.dp)) {
        Text(
            text = stringResource(R.string.tab_floating_screens_settings),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            screens.forEachIndexed { index, screen ->
                FloatingScreenChoice(
                    title = screen.displayName,
                    state = floatingScreenStateRes(screen, policy.isRequested(screen.id))
                        .map { stringResource(it) }
                        .joinToString(", "),
                    selected = screen.id == id,
                    onClick = { selectedIndex = index },
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedButton(onClick = rememberWrappedOnClick { dialog = FloatingScreenDialog.RENAME }) {
                AppAlertDialogButtonLabel(stringResource(R.string.floating_screen_rename))
            }
        }

        key(id) {
            CompositionLocalProvider(LocalScreenSource provides store.source(id)) {
                ScreenSettingsContent(
                    settingsViewModel = settingsViewModel,
                    currentTheme = currentTheme,
                    modifier = Modifier.weight(1f),
                    onRequestWallpaperStorageAccess = onRequestWallpaperStorageAccess,
                    floating = FloatingScreenSettingsSlots(
                        sectionIndex = sectionIndex,
                        mode = config.backgroundMode,
                        commonTop = {
                            val onToggle: (Boolean) -> Unit = { enabled ->
                                if (enabled && !Settings.canDrawOverlays(context)) {
                                    showOverlayRequirementsDialog(context)
                                } else {
                                    edit { it.copy(enabled = enabled) }
                                }
                            }
                            val title = stringResource(R.string.floating_screen_enabled_title)
                            val desc = stringResource(R.string.floating_screen_enabled_desc)
                            if (config.enabled != visible) {
                                SettingSwitchWithAction(
                                    isChecked = config.enabled,
                                    onCheckedChange = onToggle,
                                    text = title,
                                    description = desc,
                                    enabled = true,
                                    actionText = stringResource(
                                        if (visible) R.string.floating_screen_hide_now else R.string.floating_screen_show_now,
                                    ),
                                    onActionClick = {
                                        applyFromSettings(
                                            context,
                                            id,
                                            if (visible) FloatingScreenOp.HIDE else FloatingScreenOp.SHOW,
                                        )
                                    },
                                )
                            } else {
                                SettingSwitch(config.enabled, onToggle, title, desc, true)
                            }
                        },
                        geometry = {
                            FloatingScreenGeometrySettings(config, ::edit)
                            OutlinedButton(
                                onClick = rememberWrappedOnClick { FloatingScreenController.requestFrameEdit(id) },
                                enabled = visible,
                                modifier = Modifier.padding(vertical = 8.dp),
                            ) {
                                AppAlertDialogButtonLabel(stringResource(R.string.floating_screen_edit_on_screen))
                            }
                            SettingsCaption(stringResource(R.string.floating_screen_edit_on_screen_desc))
                        },
                        backgroundMode = {
                            SettingsCaption(stringResource(R.string.floating_screen_bg_mode_title))
                            HorizontalSectionTabRow(
                                tabs = ScreenBackgroundMode.entries.map { stringResource(it.labelRes()) },
                                selectedIndex = config.backgroundMode.ordinal,
                                onTabSelected = { index ->
                                    edit { it.copy(backgroundMode = ScreenBackgroundMode.entries[index]) }
                                },
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            if (config.backgroundMode == ScreenBackgroundMode.TRANSPARENT) {
                                SettingsCaption(stringResource(R.string.floating_screen_bg_transparent_desc))
                            }
                        },
                        commonBottom = {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            OutlinedButton(
                                onClick = rememberWrappedOnClick { dialog = FloatingScreenDialog.RESET },
                                modifier = Modifier.padding(vertical = 8.dp),
                            ) {
                                AppAlertDialogButtonLabel(stringResource(R.string.floating_screen_reset))
                            }
                        },
                        buttonsTop = {
                            SettingSwitch(
                                config.showClose,
                                { show ->
                                    if (show) {
                                        edit { it.copy(showClose = true) }
                                    } else {
                                        dialog = FloatingScreenDialog.HIDE_CLOSE
                                    }
                                },
                                stringResource(R.string.floating_screen_show_close_title),
                                stringResource(R.string.floating_screen_show_close_desc),
                                true,
                            )
                        },
                    ),
                )
            }
        }
    }

    val dismiss = { dialog = null }
    when (dialog) {
        null -> Unit
        FloatingScreenDialog.RENAME -> {
            var draft by remember(id) { mutableStateOf(config.name) }
            FloatingScreenConfirmDialog(
                title = stringResource(R.string.floating_screen_rename),
                confirm = stringResource(R.string.action_save),
                onDismiss = dismiss,
                onConfirm = {
                    val name = draft.trim()
                    edit { it.copy(name = name) }
                },
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(FloatingScreens.MAX_NAME_LENGTH) },
                    label = { Text(stringResource(R.string.floating_screen_name_label)) },
                    placeholder = { Text(FloatingScreens.defaultName(config.number)) },
                    textStyle = MaterialTheme.typography.tboxBody,
                    singleLine = true,
                    modifier = Modifier.widthIn(min = 360.dp),
                )
            }
        }
        FloatingScreenDialog.RESET -> FloatingScreenConfirmDialog(
            title = stringResource(R.string.floating_screen_reset),
            confirm = stringResource(R.string.floating_screen_reset_confirm),
            onDismiss = dismiss,
            onConfirm = { store.reset(context, id) },
        ) {
            AppAlertDialogText(stringResource(R.string.floating_screen_reset_message, config.displayName))
        }
        FloatingScreenDialog.HIDE_CLOSE -> FloatingScreenConfirmDialog(
            title = stringResource(R.string.floating_screen_hide_close_title),
            confirm = stringResource(R.string.floating_screen_hide_close_confirm),
            onDismiss = dismiss,
            onConfirm = { edit { it.copy(showClose = false) } },
        ) {
            AppAlertDialogText(stringResource(R.string.floating_screen_hide_close_message))
        }
    }
}

private enum class FloatingScreenDialog { RENAME, RESET, HIDE_CLOSE }

private fun ScreenBackgroundMode.labelRes(): Int = when (this) {
    ScreenBackgroundMode.WALLPAPER -> R.string.floating_screen_bg_wallpaper
    ScreenBackgroundMode.COLOR -> R.string.floating_screen_bg_color
    ScreenBackgroundMode.TRANSPARENT -> R.string.floating_screen_bg_transparent
}

@Composable
private fun SettingsCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun FloatingScreenChoice(
    title: String,
    state: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = rememberWrappedOnClick(onClick),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.primaryContainer else colors.surface,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outline),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(title, style = MaterialTheme.typography.tboxTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(state, style = MaterialTheme.typography.tboxCaption, minLines = 2, maxLines = 2)
        }
    }
}

@Composable
private fun FloatingScreenGeometrySettings(
    config: FloatingScreenConfig,
    edit: ((FloatingScreenConfig) -> FloatingScreenConfig) -> Unit,
) {
    val context = LocalContext.current
    val (displayW, displayH) = remember(context) { defaultDisplaySizePx(context) }
    SettingsTitle(stringResource(R.string.floating_screen_geometry_title))
    SettingSwitch(
        config.fullscreen,
        { fullscreen -> edit { it.copy(fullscreen = fullscreen) } },
        stringResource(R.string.floating_screen_fullscreen_title),
        stringResource(R.string.floating_screen_fullscreen_desc),
        true,
    )
    if (config.fullscreen) return
    val bounds = FloatingScreenGeometry.resolveWindow(config, displayW, displayH)
    val minW = minOf(FloatingScreenGeometry.MIN_WIDTH, displayW)
    val minH = minOf(FloatingScreenGeometry.MIN_HEIGHT, displayH)
    SettingsCaption(stringResource(R.string.floating_screen_geometry_hint, displayW, displayH, minW, minH))
    GeometryWhxyCommitBlock(
        widthLabel = stringResource(R.string.settings_main_screen_window_mode_width),
        heightLabel = stringResource(R.string.settings_main_screen_window_mode_height),
        xLabel = stringResource(R.string.settings_main_screen_window_mode_x),
        yLabel = stringResource(R.string.settings_main_screen_window_mode_y),
        savedWidth = bounds.width,
        savedHeight = bounds.height,
        savedX = bounds.x,
        savedY = bounds.y,
        minWidth = minW,
        minHeight = minH,
        maxWidth = displayW,
        maxHeight = displayH,
        maxX = displayW - minW,
        maxY = displayH - minH,
        resetKey = config.id,
        onCommit = { w, h, x, y ->
            val next = FloatingScreenGeometry.clamp(PanelPxBounds(x, y, w, h), displayW, displayH)
            edit { it.withBounds(next) }
        },
    )
}

@Composable
private fun FloatingScreenConfirmDialog(
    title: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { AppAlertDialogTitle(title) },
        text = content,
        confirmButton = {
            Button(
                onClick = rememberWrappedOnClick {
                    onConfirm()
                    onDismiss()
                },
            ) { AppAlertDialogButtonLabel(confirm) }
        },
        dismissButton = {
            OutlinedButton(onClick = rememberWrappedOnClick(onDismiss)) {
                AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
            }
        },
    )
}
