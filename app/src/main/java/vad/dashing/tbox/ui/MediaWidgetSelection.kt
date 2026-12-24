package vad.dashing.tbox.ui

import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.ui.theme.tboxTabLabel
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.TboxTextStyles
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.R
import vad.dashing.tbox.SetLauncherAppCustomIconResult
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.SupportedMediaPlayer
import vad.dashing.tbox.canonicalMediaPlayerPackage
import vad.dashing.tbox.defaultMediaPlayerPackages
import vad.dashing.tbox.normalizeMediaPlayerPackages
import vad.dashing.tbox.orderedMediaPlayerPackages

fun normalizeMediaPlayersSelection(rawPackages: Collection<String>): Set<String> {
    val normalized = normalizeMediaPlayerPackages(rawPackages)
    return if (normalized.isEmpty()) {
        defaultMediaPlayerPackages()
    } else {
        normalized
    }
}

@Composable
fun MediaPlayersInlineSelection(
    settingsViewModel: SettingsViewModel,
    selectedPlayers: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val iconRevision by settingsViewModel.launcherAppIconRevision.collectAsStateWithLifecycle()
    val apps = rememberLaunchableAppEntries(settingsViewModel, iconRevision)
    var pendingIconPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val iconSavedToast = stringResource(R.string.widget_app_launcher_icon_saved)
    val iconTooLargeToast = stringResource(R.string.widget_app_launcher_icon_too_large)
    val iconInvalidToast = stringResource(R.string.widget_app_launcher_icon_invalid)
    val iconCopyFailedToast = stringResource(R.string.widget_app_launcher_icon_copy_failed)
    val canPickImage = remember(context) { canOpenCustomIconPicker(context) }
    val wallpaperNoPickerToast = stringResource(R.string.settings_main_screen_wallpaper_no_picker)
    val pickCustomIcon = rememberLauncherForActivityResult(
        contract = CustomIconPickerContract()
    ) { uri: Uri? ->
        val pkg = pendingIconPackage ?: return@rememberLauncherForActivityResult
        pendingIconPackage = null
        if (uri == null) return@rememberLauncherForActivityResult
        settingsViewModel.setCustomLauncherAppIconFromUri(pkg, uri) { result ->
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
    val appPackageSet = remember(apps) { apps.mapTo(mutableSetOf()) { it.packageName } }
    val extraSupportedPlayers = remember(appPackageSet) {
        SupportedMediaPlayer.entries.filter { it.packageName !in appPackageSet }
    }
    val extraPlayerTitles = extraSupportedPlayers.associateWith { stringResource(it.titleRes) }
    var filterText by rememberSaveable { mutableStateOf("") }
    val needle = filterText.trim().lowercase()
    val filtered = remember(apps, needle) {
        if (needle.isEmpty()) {
            apps
        } else {
            apps.filter {
                it.label.lowercase().contains(needle) ||
                    it.packageName.lowercase().contains(needle)
            }
        }
    }
    val filteredExtraPlayers = remember(needle, extraSupportedPlayers, extraPlayerTitles) {
        if (needle.isEmpty()) {
            extraSupportedPlayers
        } else {
            extraSupportedPlayers.filter { player ->
                extraPlayerTitles[player].orEmpty().lowercase().contains(needle) ||
                    player.packageName.lowercase().contains(needle)
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(R.string.widget_music_players),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.widget_music_players_hint),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = filterText,
            onValueChange = { filterText = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp),
            label = {
                Text(
                    text = stringResource(R.string.widget_app_launcher_search),
                    style = MaterialTheme.typography.tboxCaption
                )
            },
            singleLine = true,
            enabled = enabled
        )
        filteredExtraPlayers.forEach { player ->
            val pkg = player.packageName
            val isChecked = pkg in selectedPlayers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickableWithSound(enabled = enabled) {
                        val updated = selectedPlayers.toMutableSet()
                        if (isChecked) {
                            updated.remove(pkg)
                        } else {
                            updated.add(pkg)
                        }
                        onSelectionChange(normalizeMediaPlayerPackages(updated))
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = rememberWrappedOnCheckedChange { checked ->
                        val updated = selectedPlayers.toMutableSet()
                        if (checked) {
                            updated.add(pkg)
                        } else {
                            updated.remove(pkg)
                        }
                        onSelectionChange(normalizeMediaPlayerPackages(updated))
                    },
                    enabled = enabled
                )
                Icon(
                    painter = painterResource(id = player.iconRes),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(40.dp)
                )
                Row(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(player.titleRes),
                        style = MaterialTheme.typography.tboxBody,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (isChecked) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = rememberWrappedOnClick {
                                    if (canPickImage) {
                                        pendingIconPackage = pkg
                                        if (!launchCustomIconPicker(context, pickCustomIcon)) {
                                            pendingIconPackage = null
                                            Toast.makeText(
                                                context,
                                                wallpaperNoPickerToast,
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    } else {
                                        Toast.makeText(
                                            context,
                                            wallpaperNoPickerToast,
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                                enabled = enabled,
                            ) {
                                Text(
                                    stringResource(R.string.widget_app_launcher_change_icon),
                                    style = MaterialTheme.typography.tboxCaption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            MusicPlayerIconDeleteButton(
                                packageName = pkg,
                                enabled = enabled,
                                settingsViewModel = settingsViewModel,
                            )
                        }
                    }
                }
            }
        }
        filtered.forEach { app ->
            val pkg = canonicalMediaPlayerPackage(app.packageName) ?: return@forEach
            val isChecked = pkg in selectedPlayers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickableWithSound(enabled = enabled) {
                        val updated = selectedPlayers.toMutableSet()
                        if (isChecked) {
                            updated.remove(pkg)
                        } else {
                            updated.add(pkg)
                        }
                        onSelectionChange(normalizeMediaPlayerPackages(updated))
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = rememberWrappedOnCheckedChange { checked ->
                        val updated = selectedPlayers.toMutableSet()
                        if (checked) {
                            updated.add(pkg)
                        } else {
                            updated.remove(pkg)
                        }
                        onSelectionChange(normalizeMediaPlayerPackages(updated))
                    },
                    enabled = enabled
                )
                if (app.icon != null) {
                    Image(
                        bitmap = app.icon,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(40.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text(
                        text = stringResource(R.string.widget_app_launcher_no_icon),
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(40.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.tboxBody,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (isChecked) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = rememberWrappedOnClick {
                                    if (canPickImage) {
                                        pendingIconPackage = pkg
                                        if (!launchCustomIconPicker(context, pickCustomIcon)) {
                                            pendingIconPackage = null
                                            Toast.makeText(
                                                context,
                                                wallpaperNoPickerToast,
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    } else {
                                        Toast.makeText(
                                            context,
                                            wallpaperNoPickerToast,
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                                enabled = enabled,
                            ) {
                                Text(
                                    stringResource(R.string.widget_app_launcher_change_icon),
                                    style = MaterialTheme.typography.tboxCaption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            MusicPlayerIconDeleteButton(
                                packageName = pkg,
                                enabled = enabled,
                                settingsViewModel = settingsViewModel,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicPlayerIconDeleteButton(
    packageName: String,
    enabled: Boolean,
    settingsViewModel: SettingsViewModel,
) {
    val context = LocalContext.current
    val iconLookup = rememberLauncherAppIconLookup(settingsViewModel)
    var hasCustom by remember(packageName) { mutableStateOf(false) }
    var removeIconLabel by remember(packageName) { mutableIntStateOf(R.string.widget_app_launcher_remove_icon) }
    val iconRevision by settingsViewModel.launcherAppIconRevision.collectAsStateWithLifecycle()
    LaunchedEffect(packageName, iconRevision, iconLookup) {
        hasCustom = settingsViewModel.hasCustomLauncherAppIcon(packageName)
        removeIconLabel = launcherAppIconRemoveLabelRes(context.filesDir, packageName, iconLookup)
    }
    OutlinedButton(
        onClick = rememberWrappedOnClick { settingsViewModel.clearCustomLauncherAppIcon(packageName) },
        enabled = enabled && hasCustom,
    ) {
        Text(
            stringResource(removeIconLabel),
            style = MaterialTheme.typography.tboxCaption,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun orderedMediaPlayersForStorage(selectedPlayers: Set<String>): List<String> {
    return orderedMediaPlayerPackages(selectedPlayers)
}
