package vad.dashing.tbox.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.R
import vad.dashing.tbox.ScreensaverClockMode
import vad.dashing.tbox.ScreensaverDismissMode
import vad.dashing.tbox.SetTileBackgroundImageResult
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.normalizeScreensaverClockSizeScale
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScreensaverWidgetSettingsSection(
    state: WidgetSelectionDialogState,
    settingsViewModel: SettingsViewModel,
    panelStorageId: String,
    widgetIndex: Int,
    modifier: Modifier = Modifier,
) {
    if (!state.isScreensaverWidgetSelected) return
    val context = LocalContext.current
    val toastImageTooLarge = stringResource(R.string.widget_tile_background_image_too_large)
    val toastImageInvalid = stringResource(R.string.widget_tile_background_image_invalid)
    val toastImageCopyFailed = stringResource(R.string.widget_tile_background_image_copy_failed)
    val presetSlots by settingsViewModel.widgetColorPresetSlots.collectAsStateWithLifecycle()
    val pickImage = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        settingsViewModel.setScreensaverBackgroundImageFromUri(
            panelStorageId = panelStorageId,
            widgetIndex = widgetIndex,
            sourceUri = uri,
        ) { result, path ->
            when (result) {
                SetTileBackgroundImageResult.Success -> {
                    state.screensaverBgImageRelPath = path
                }
                SetTileBackgroundImageResult.DimensionsTooLarge ->
                    Toast.makeText(context, toastImageTooLarge, Toast.LENGTH_LONG).show()
                SetTileBackgroundImageResult.NotImageOrUnreadable ->
                    Toast.makeText(context, toastImageInvalid, Toast.LENGTH_LONG).show()
                SetTileBackgroundImageResult.CopyFailed ->
                    Toast.makeText(context, toastImageCopyFailed, Toast.LENGTH_LONG).show()
            }
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.widget_screensaver_clock_mode),
            style = MaterialTheme.typography.tboxButton,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            FilterChip(
                selected = state.screensaverClockMode == ScreensaverClockMode.NONE,
                onClick = { state.screensaverClockMode = ScreensaverClockMode.NONE },
                enabled = state.togglesEnabled,
                label = {
                    Text(
                        stringResource(R.string.widget_screensaver_clock_none),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
            )
            FilterChip(
                selected = state.screensaverClockMode == ScreensaverClockMode.DIGITAL,
                onClick = { state.screensaverClockMode = ScreensaverClockMode.DIGITAL },
                enabled = state.togglesEnabled,
                label = {
                    Text(
                        stringResource(R.string.widget_screensaver_clock_digital),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
            )
            FilterChip(
                selected = state.screensaverClockMode == ScreensaverClockMode.ANALOG,
                onClick = { state.screensaverClockMode = ScreensaverClockMode.ANALOG },
                enabled = state.togglesEnabled,
                label = {
                    Text(
                        stringResource(R.string.widget_screensaver_clock_analog),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
            )
        }
        if (state.screensaverClockMode != ScreensaverClockMode.NONE) {
            WidgetColorSetting(
                title = stringResource(R.string.widget_screensaver_clock_color),
                colorValue = state.screensaverClockColor,
                enabled = state.togglesEnabled,
                onColorChange = { state.screensaverClockColor = it },
                presetSlots = presetSlots,
                onPresetSlotColorSave = { index, color ->
                    settingsViewModel.saveWidgetColorPresetSlot(index, color)
                },
            )
            EditorScaleStepper(
                label = stringResource(R.string.widget_screensaver_clock_size),
                value = state.screensaverClockSizeScale,
                onValueChange = {
                    state.screensaverClockSizeScale = normalizeScreensaverClockSizeScale(it)
                },
                enabled = state.togglesEnabled,
            )
        }
        Text(
            text = stringResource(R.string.widget_screensaver_dismiss_mode),
            style = MaterialTheme.typography.tboxButton,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp, top = 8.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            FilterChip(
                selected = state.screensaverDismissMode == ScreensaverDismissMode.SINGLE,
                onClick = { state.screensaverDismissMode = ScreensaverDismissMode.SINGLE },
                enabled = state.togglesEnabled,
                label = {
                    Text(
                        stringResource(R.string.widget_screensaver_dismiss_single),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
            )
            FilterChip(
                selected = state.screensaverDismissMode == ScreensaverDismissMode.DOUBLE,
                onClick = { state.screensaverDismissMode = ScreensaverDismissMode.DOUBLE },
                enabled = state.togglesEnabled,
                label = {
                    Text(
                        stringResource(R.string.widget_screensaver_dismiss_double),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
            )
            FilterChip(
                selected = state.screensaverDismissMode == ScreensaverDismissMode.LONG_PRESS,
                onClick = { state.screensaverDismissMode = ScreensaverDismissMode.LONG_PRESS },
                enabled = state.togglesEnabled,
                label = {
                    Text(
                        stringResource(R.string.widget_screensaver_dismiss_long),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
            )
        }
        WidgetColorSetting(
            title = stringResource(R.string.widget_screensaver_bg_color),
            colorValue = state.screensaverBgColor,
            enabled = state.togglesEnabled,
            onColorChange = { state.screensaverBgColor = it },
            presetSlots = presetSlots,
            onPresetSlotColorSave = { index, color ->
                settingsViewModel.saveWidgetColorPresetSlot(index, color)
            },
        )
        Text(
            text = stringResource(R.string.widget_screensaver_bg_image),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(
                onClick = { pickImage.launch("image/*") },
                enabled = state.togglesEnabled,
            ) {
                Text(stringResource(R.string.widget_screensaver_bg_image_pick))
            }
            if (!state.screensaverBgImageRelPath.isNullOrBlank()) {
                TextButton(
                    onClick = {
                        settingsViewModel.setScreensaverBackgroundImageFromUri(
                            panelStorageId = panelStorageId,
                            widgetIndex = widgetIndex,
                            sourceUri = null,
                        ) { result, path ->
                            if (result == SetTileBackgroundImageResult.Success) {
                                state.screensaverBgImageRelPath = path
                            }
                        }
                    },
                    enabled = state.togglesEnabled,
                ) {
                    Text(stringResource(R.string.widget_screensaver_bg_image_clear))
                }
            }
        }
    }
}
