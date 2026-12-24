package vad.dashing.tbox.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.DEFAULT_HTTP_REQUEST_WIDGET_YAML
import vad.dashing.tbox.HttpRequestIconPaths
import vad.dashing.tbox.HttpRequestYandexNaviKind
import vad.dashing.tbox.httpRequestYamlFromClipboardCoordinates
import vad.dashing.tbox.httpRequestYamlNeedsOverwriteConfirm
import vad.dashing.tbox.MAX_HTTP_LAUNCH_APP_DELAY_SEC
import vad.dashing.tbox.MIN_HTTP_LAUNCH_APP_DELAY_SEC
import vad.dashing.tbox.R
import vad.dashing.tbox.SetLauncherAppCustomIconResult
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.normalizeHttpLaunchAppDelaySec
import vad.dashing.tbox.parseHttpRequestWidgetYaml
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption

@Composable
internal fun HttpRequestWidgetSettingsSection(
    state: WidgetSelectionDialogState,
    settingsViewModel: SettingsViewModel,
    panelStorageId: String,
    widgetIndex: Int,
    modifier: Modifier = Modifier,
) {
    if (!state.isHttpRequestWidgetSelected) return
    val context = LocalContext.current
    val iconKey = remember(panelStorageId, widgetIndex) {
        HttpRequestIconPaths.iconKey(panelStorageId, widgetIndex)
    }
    val iconRevision by settingsViewModel.httpRequestIconRevision.collectAsStateWithLifecycle()
    var selectedHasCustomIcon by remember { mutableStateOf(false) }
    LaunchedEffect(iconKey, iconRevision) {
        selectedHasCustomIcon = settingsViewModel.hasCustomHttpRequestIcon(iconKey)
    }
    val canPickImage = remember(context) { canOpenCustomIconPicker(context) }
    var pendingIconKey by rememberSaveable { mutableStateOf<String?>(null) }
    val iconSavedToast = stringResource(R.string.widget_app_launcher_icon_saved)
    val iconTooLargeToast = stringResource(R.string.widget_app_launcher_icon_too_large)
    val iconInvalidToast = stringResource(R.string.widget_app_launcher_icon_invalid)
    val iconCopyFailedToast = stringResource(R.string.widget_app_launcher_icon_copy_failed)
    val wallpaperNoPickerToast = stringResource(R.string.settings_main_screen_wallpaper_no_picker)
    val pickCustomIcon = rememberLauncherForActivityResult(
        contract = CustomIconPickerContract()
    ) { uri: Uri? ->
        val key = pendingIconKey ?: iconKey
        pendingIconKey = null
        if (uri == null) return@rememberLauncherForActivityResult
        settingsViewModel.setCustomHttpRequestIconFromUri(key, uri) { result ->
            val msg = when (result) {
                SetLauncherAppCustomIconResult.Success -> iconSavedToast
                SetLauncherAppCustomIconResult.DimensionsTooLarge -> iconTooLargeToast
                SetLauncherAppCustomIconResult.NotImageOrUnreadable -> iconInvalidToast
                SetLauncherAppCustomIconResult.CopyFailed -> iconCopyFailedToast
                SetLauncherAppCustomIconResult.InvalidPackage -> null
            }
            if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    val parseError = remember(state.httpRequestYaml) {
        parseHttpRequestWidgetYaml(state.httpRequestYaml).exceptionOrNull()?.message.orEmpty()
    }
    var yamlFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                text = state.httpRequestYaml,
                selection = TextRange(state.httpRequestYaml.length)
            )
        )
    }
    LaunchedEffect(state.httpRequestYaml) {
        if (state.httpRequestYaml != yamlFieldValue.text) {
            yamlFieldValue = TextFieldValue(
                text = state.httpRequestYaml,
                selection = TextRange(state.httpRequestYaml.length)
            )
        }
    }
    fun insertYamlNewLine(): Boolean {
        val current = yamlFieldValue
        val start = minOf(current.selection.start, current.selection.end).coerceIn(0, current.text.length)
        val end = maxOf(current.selection.start, current.selection.end).coerceIn(0, current.text.length)
        val newText = current.text.replaceRange(start, end, "\n")
        val updated = TextFieldValue(
            text = newText,
            selection = TextRange(start + 1)
        )
        yamlFieldValue = updated
        state.httpRequestYaml = newText
        return true
    }
    fun resetYamlToDefault() {
        val updated = TextFieldValue(
            text = DEFAULT_HTTP_REQUEST_WIDGET_YAML,
            selection = TextRange(DEFAULT_HTTP_REQUEST_WIDGET_YAML.length)
        )
        yamlFieldValue = updated
        state.httpRequestYaml = DEFAULT_HTTP_REQUEST_WIDGET_YAML
    }
    fun applyYamlText(text: String) {
        yamlFieldValue = TextFieldValue(
            text = text,
            selection = TextRange(text.length),
        )
        state.httpRequestYaml = text
    }
    val clipboardEmptyToast = stringResource(R.string.widget_http_request_clipboard_empty)
    val clipboardCoordsErrorToast = stringResource(R.string.widget_http_request_clipboard_coords_error)
    fun pasteClipboardYamlAsIs() {
        val clip = httpRequestClipboardText(context)
        if (clip.isNullOrEmpty()) {
            Toast.makeText(context, clipboardEmptyToast, Toast.LENGTH_SHORT).show()
            return
        }
        applyYamlText(clip)
    }
    var pendingYandexYaml by rememberSaveable { mutableStateOf<String?>(null) }
    fun rewriteYamlFromClipboard(kind: HttpRequestYandexNaviKind) {
        val yaml = httpRequestYamlFromClipboardCoordinates(httpRequestClipboardText(context), kind)
        if (yaml == null) {
            Toast.makeText(context, clipboardCoordsErrorToast, Toast.LENGTH_SHORT).show()
            return
        }
        if (httpRequestYamlNeedsOverwriteConfirm(yamlFieldValue.text)) {
            pendingYandexYaml = yaml
            return
        }
        applyYamlText(yaml)
    }
    pendingYandexYaml?.let { yaml ->
        AlertDialog(
            onDismissRequest = { pendingYandexYaml = null },
            title = {
                AppAlertDialogTitle(stringResource(R.string.widget_http_request_yandex_overwrite_title))
            },
            text = {
                AppAlertDialogText(stringResource(R.string.widget_http_request_yandex_overwrite_message))
            },
            confirmButton = {
                Button(
                    onClick = rememberWrappedOnClick {
                        pendingYandexYaml = null
                        applyYamlText(yaml)
                    },
                ) {
                    AppAlertDialogButtonLabel(
                        stringResource(R.string.widget_http_request_yandex_overwrite_confirm),
                    )
                }
            },
            dismissButton = {
                OutlinedButton(onClick = rememberWrappedOnClick { pendingYandexYaml = null }) {
                    AppAlertDialogButtonLabel(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
        ) {
            Text(
                text = stringResource(R.string.widget_http_request_settings_title),
                style = MaterialTheme.typography.tboxButton,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = rememberWrappedOnClick { resetYamlToDefault() },
                enabled = state.togglesEnabled,
            ) {
                Text(
                    text = stringResource(R.string.widget_http_request_reset_yaml),
                    style = MaterialTheme.typography.tboxCaption
                )
            }
            OutlinedButton(
                onClick = rememberWrappedOnClick { pasteClipboardYamlAsIs() },
                enabled = state.togglesEnabled,
            ) {
                Text(
                    text = stringResource(R.string.widget_http_request_paste_clipboard),
                    style = MaterialTheme.typography.tboxCaption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = rememberWrappedOnClick { insertYamlNewLine() },
                enabled = state.togglesEnabled,
            ) {
                Text(
                    text = stringResource(R.string.widget_http_request_insert_new_line),
                    style = MaterialTheme.typography.tboxCaption
                )
            }
        }
        OutlinedTextField(
            value = yamlFieldValue,
            onValueChange = {
                yamlFieldValue = it
                state.httpRequestYaml = it.text
            },
            enabled = state.togglesEnabled,
            textStyle = MaterialTheme.typography.tboxBody,
            singleLine = false,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.None
            ),
            keyboardActions = KeyboardActions(
                onDone = { insertYamlNewLine() },
                onGo = { insertYamlNewLine() },
                onNext = { insertYamlNewLine() },
                onPrevious = { insertYamlNewLine() },
                onSearch = { insertYamlNewLine() },
                onSend = { insertYamlNewLine() },
            ),
            label = {
                Text(
                    stringResource(R.string.widget_http_request_yaml_label),
                    style = MaterialTheme.typography.tboxCaption
                )
            },
            minLines = 6,
            maxLines = 14,
            isError = parseError.isNotBlank(),
            supportingText = {
                Text(
                    text = parseError.ifBlank {
                        stringResource(R.string.widget_http_request_yaml_hint)
                    },
                    style = MaterialTheme.typography.tboxCaption
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
                .onPreviewKeyEvent { event ->
                    if (
                        event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Enter || event.key == Key.NumPadEnter)
                    ) {
                        insertYamlNewLine()
                    } else {
                        false
                    }
                }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    rewriteYamlFromClipboard(HttpRequestYandexNaviKind.BUILD_ROUTE)
                },
                enabled = state.togglesEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.widget_http_request_yandex_route),
                    style = MaterialTheme.typography.tboxCaption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    rewriteYamlFromClipboard(HttpRequestYandexNaviKind.SHOW_POINT)
                },
                enabled = state.togglesEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.widget_http_request_yandex_show_point),
                    style = MaterialTheme.typography.tboxCaption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SettingSwitch(
            state.httpOpenBrowser,
            {
                state.httpOpenBrowser = it
                if (it) {
                    state.httpLaunchAppBeforeRequest = false
                }
            },
            stringResource(R.string.widget_http_request_open_browser),
            stringResource(R.string.widget_http_request_open_browser_desc),
            state.togglesEnabled
        )
        SettingSwitch(
            state.httpLaunchAppBeforeRequest,
            { state.httpLaunchAppBeforeRequest = it },
            stringResource(R.string.widget_http_request_launch_app_before),
            stringResource(R.string.widget_http_request_launch_app_before_desc),
            state.togglesEnabled && !state.httpOpenBrowser,
        )
        if (state.httpLaunchAppBeforeRequest && !state.httpOpenBrowser) {
            SettingInt(
                value = normalizeHttpLaunchAppDelaySec(state.httpLaunchAppDelaySec),
                onValueChange = { state.httpLaunchAppDelaySec = it },
                text = stringResource(R.string.widget_http_request_launch_app_delay),
                description = stringResource(R.string.widget_http_request_launch_app_delay_desc),
                minValue = MIN_HTTP_LAUNCH_APP_DELAY_SEC,
                maxValue = MAX_HTTP_LAUNCH_APP_DELAY_SEC,
            )
            AppLauncherLaunchSettingsContent(
                state = state,
                settingsViewModel = settingsViewModel,
                showDoubleTapForceStopHint = false,
                requirePackageSelected = true,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
        }
        Text(
            text = stringResource(R.string.widget_http_request_secret_warning),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    if (canPickImage) {
                        pendingIconKey = iconKey
                        if (!launchCustomIconPicker(context, pickCustomIcon)) {
                            pendingIconKey = null
                            Toast.makeText(
                                context,
                                wallpaperNoPickerToast,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } else {
                        Toast.makeText(
                            context,
                            wallpaperNoPickerToast,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                enabled = state.togglesEnabled,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.widget_app_launcher_change_icon),
                    style = MaterialTheme.typography.tboxCaption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    settingsViewModel.clearCustomHttpRequestIcon(iconKey)
                },
                enabled = state.togglesEnabled && selectedHasCustomIcon,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.widget_app_launcher_remove_icon),
                    style = MaterialTheme.typography.tboxCaption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun httpRequestClipboardText(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}
