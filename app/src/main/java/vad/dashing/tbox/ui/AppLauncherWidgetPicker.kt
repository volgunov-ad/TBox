package vad.dashing.tbox.ui

import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.ui.theme.tboxTabLabel
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.TboxTextStyles
import android.content.Context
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vad.dashing.tbox.AdayoStockAppWindow
import vad.dashing.tbox.AppLauncherLaunchMode
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.R
import vad.dashing.tbox.SetLauncherAppCustomIconResult
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.freeform.FreeformLaunchBounds
import vad.dashing.tbox.freeform.FreeformLaunchSide

private data class FreeformOverlayPageDropdownOption(
    val page: Int?,
    private val label: String,
) {
    override fun toString(): String = label
}

private val appLauncherIconCacheHosts = AtomicInteger(0)

/**
 * Keeps decoded picker icons while any host Compose tree (Activity or floating panel) is alive;
 * the last one to leave drops them.
 */
@Composable
internal fun AppLauncherPickerIconCacheHostEffect(key: Any) {
    DisposableEffect(key) {
        appLauncherIconCacheHosts.incrementAndGet()
        onDispose {
            if (appLauncherIconCacheHosts.decrementAndGet() <= 0) {
                appLauncherIconCacheHosts.set(0)
                LaunchableAppsCatalog.clearIcons()
            }
        }
    }
}

@Composable
internal fun rememberLaunchableAppEntries(
    settingsViewModel: SettingsViewModel,
    launcherIconRevision: Int = 0,
): List<LaunchableAppEntry> {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val iconLookup = rememberLauncherAppIconLookup(settingsViewModel)
    val iconSizePx = remember(appContext) {
        (48f * appContext.resources.displayMetrics.density).toInt().coerceIn(32, 96)
    }
    val packagesRevision by LaunchableAppsCatalog.packagesRevision.collectAsStateWithLifecycle()
    WatchLaunchablePackageChanges(appContext)
    val entries by produceState(
        initialValue = LaunchableAppsCatalog.peek(
            iconSizePx,
            launcherIconRevision,
            packagesRevision,
            iconLookup,
        ) ?: emptyList(),
        appContext,
        iconSizePx,
        launcherIconRevision,
        iconLookup,
        packagesRevision,
    ) {
        value = withContext(Dispatchers.IO) {
            LaunchableAppsCatalog.getOrLoad(
                iconSizePx,
                launcherIconRevision,
                packagesRevision,
                iconLookup,
            ) {
                loadLaunchableAppEntries(appContext, iconSizePx, iconLookup, launcherIconRevision)
            }
        }
    }
    return entries
}

/** Package-change receiver plus an off-main launcher re-query on every resume. */
@Composable
internal fun WatchLaunchablePackageChanges(appContext: Context) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    DisposableEffect(appContext, lifecycleOwner) {
        LaunchableAppsCatalog.ensurePackageChangeWatcher(appContext)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch(Dispatchers.IO) {
                    runCatching { LaunchableAppsCatalog.refreshIfLaunchablePackagesChanged(appContext) }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}

/**
 * Shared launch-mode picker (ordinary / DCL fullscreen / freeform / stock / virtual display).
 * Used by App Shortcut and music-control widget settings.
 *
 * @param showDoubleTapForceStopHint App Shortcut double-tap force-stop caption; omit for music.
 */
@Composable
internal fun AppLauncherLaunchModeSettings(
    state: WidgetSelectionDialogState,
    settingsViewModel: SettingsViewModel,
    showDoubleTapForceStopHint: Boolean = true,
) {
    val context = LocalContext.current
    val mainScreenPageCount by
        settingsViewModel.mainScreenPageCount.collectAsStateWithLifecycle()
    val stockWindowAvailable = remember(context) {
        AdayoStockAppWindow.isAvailable(context)
    }
    val headUnitCanMode by settingsViewModel.headUnitCanMode.collectAsStateWithLifecycle()
    val dclEnvEnabled by
        settingsViewModel.dclLauncherEnvironmentEnabled.collectAsStateWithLifecycle()
    val showStockWindowMode = stockWindowAvailable ||
        headUnitCanMode == HeadUnitCanMode.Android10Vhal
    val launchModeOptions = remember(
        showStockWindowMode,
        dclEnvEnabled,
        state.launcherLaunchMode,
    ) {
        vad.dashing.tbox.dcl.DclLauncherEnvironmentRouting.selectableLaunchModes(
            envEnabled = dclEnvEnabled,
            currentMode = state.launcherLaunchMode,
            showStockWindowMode = showStockWindowMode,
        )
    }
    LaunchedEffect(showStockWindowMode, dclEnvEnabled, state.launcherLaunchMode) {
        if (!dclEnvEnabled &&
            !showStockWindowMode &&
            state.launcherLaunchMode == AppLauncherLaunchMode.STOCK_WINDOW
        ) {
            state.launcherLaunchMode = AppLauncherLaunchMode.FULLSCREEN
        }
    }
    val localizedLaunchModes = launchModeOptions.map { mode ->
        AppLauncherLaunchModeDropdownOption(mode, stringResource(mode.labelRes))
    }
    val selectedLaunchMode = localizedLaunchModes.firstOrNull {
        it.mode == state.launcherLaunchMode
    } ?: localizedLaunchModes.first()
    SettingDropdownGeneric(
        selectedValue = selectedLaunchMode,
        onValueChange = { state.launcherLaunchMode = it.mode },
        text = stringResource(R.string.widget_app_launcher_launch_mode),
        description = stringResource(
            when {
                dclEnvEnabled -> R.string.widget_app_launcher_launch_mode_desc_dcl
                showStockWindowMode -> R.string.widget_app_launcher_launch_mode_desc_a10
                else -> R.string.widget_app_launcher_launch_mode_desc
            },
        ),
        enabled = state.togglesEnabled,
        options = localizedLaunchModes,
        selectorWidth = WidgetDialogDropdownSelectorWidth,
    )
    if (dclEnvEnabled &&
        state.launcherLaunchMode in
        vad.dashing.tbox.dcl.DclLauncherEnvironmentRouting.BULK_REMAP_SOURCE_MODES
    ) {
        Text(
            text = stringResource(R.string.widget_app_launcher_dcl_env_legacy_mode_hint),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
    if (showDoubleTapForceStopHint) {
        Text(
            text = stringResource(R.string.widget_app_launcher_double_tap_force_stop_hint),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        )
    }
    if (state.launcherLaunchMode == AppLauncherLaunchMode.FREEFORM) {
        LaunchedEffect(mainScreenPageCount) {
            state.launcherFreeformOverlayPage =
                state.launcherFreeformOverlayPage?.coerceIn(1, mainScreenPageCount)
        }
        val localizedSideOptions = FreeformLaunchSide.entries.map { side ->
            FreeformSideDropdownOption(side, stringResource(side.labelRes))
        }
        SettingDropdownGeneric(
            selectedValue = localizedSideOptions.first {
                it.side == state.launcherFreeformSide
            },
            onValueChange = { state.launcherFreeformSide = it.side },
            text = stringResource(R.string.widget_app_launcher_freeform_side),
            description = "",
            enabled = state.togglesEnabled,
            options = localizedSideOptions,
            selectorWidth = WidgetDialogDropdownSelectorWidth,
        )
        val percentOptions = remember { FreeformLaunchBounds.percentOptions() }
        SettingDropdownGeneric(
            selectedValue = FreeformLaunchBounds.normalizePercent(state.launcherFreeformPercent)
                .let { current ->
                    percentOptions.minByOrNull { kotlin.math.abs(it - current) }
                        ?: FreeformLaunchBounds.DEFAULT_PERCENT
                },
            onValueChange = { state.launcherFreeformPercent = it },
            text = stringResource(R.string.widget_app_launcher_freeform_percent),
            description = stringResource(R.string.widget_app_launcher_freeform_percent_desc),
            enabled = state.togglesEnabled,
            options = percentOptions,
            selectorWidth = WidgetDialogDropdownSelectorWidth,
        )
        val unchangedPageLabel =
            stringResource(R.string.widget_app_launcher_freeform_overlay_page_unchanged)
        val pageLabelFormat =
            stringResource(R.string.widget_app_launcher_freeform_overlay_page_value)
        val overlayPageOptions = listOf(
            FreeformOverlayPageDropdownOption(null, unchangedPageLabel),
        ) + (1..mainScreenPageCount).map { page ->
            FreeformOverlayPageDropdownOption(page, pageLabelFormat.format(page))
        }
        val selectedOverlayPage = overlayPageOptions.first {
            it.page == state.launcherFreeformOverlayPage?.coerceIn(1, mainScreenPageCount)
        }
        SettingDropdownGeneric(
            selectedValue = selectedOverlayPage,
            onValueChange = { state.launcherFreeformOverlayPage = it.page },
            text = stringResource(R.string.widget_app_launcher_freeform_overlay_page),
            description = stringResource(
                R.string.widget_app_launcher_freeform_overlay_page_desc,
            ),
            enabled = state.togglesEnabled,
            options = overlayPageOptions,
            selectorWidth = WidgetDialogDropdownSelectorWidth,
        )
        SettingSwitch(
            isChecked = state.launcherFreeformOverlayCrop,
            onCheckedChange = { state.launcherFreeformOverlayCrop = it },
            text = stringResource(R.string.widget_app_launcher_freeform_overlay_crop),
            description = stringResource(
                R.string.widget_app_launcher_freeform_overlay_crop_desc,
            ),
            enabled = state.togglesEnabled,
        )
        Text(
            text = stringResource(R.string.widget_app_launcher_freeform_hint),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    } else if (state.launcherLaunchMode == AppLauncherLaunchMode.STOCK_WINDOW) {
        Text(
            text = stringResource(R.string.widget_app_launcher_stock_window_hint),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    } else if (state.launcherLaunchMode == AppLauncherLaunchMode.VIRTUAL_DISPLAY) {
        VirtualDisplayLaunchSettings(
            state = state,
            settingsViewModel = settingsViewModel,
        )
    }
}

/**
 * App picker embedded in [WidgetSelectionDialogForm] (same window as overlay / AlertDialog body)
 * so FloatingDashboard overlays are not stacked with a second dialog.
 */
@Composable
internal fun AppLauncherWidgetSettingsSection(
    state: WidgetSelectionDialogState,
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    if (!state.isAppLauncherWidgetSelected) return
    AppLauncherLaunchSettingsContent(
        state = state,
        settingsViewModel = settingsViewModel,
        showDoubleTapForceStopHint = true,
        requirePackageSelected = true,
        modifier = modifier,
    )
}

/**
 * Shared app-shortcut launch-mode + package picker (also used by HTTP tile
 * «launch before request»).
 */
@Composable
internal fun AppLauncherLaunchSettingsContent(
    state: WidgetSelectionDialogState,
    settingsViewModel: SettingsViewModel,
    showDoubleTapForceStopHint: Boolean,
    requirePackageSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val iconLookup = rememberLauncherAppIconLookup(settingsViewModel)
    val iconRevision by settingsViewModel.launcherAppIconRevision.collectAsStateWithLifecycle()
    val apps = rememberLaunchableAppEntries(settingsViewModel, iconRevision)
    val selectedLabel = apps.find { it.packageName == state.launcherAppPackage }?.label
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
    var selectedHasCustomIcon by remember { mutableStateOf(false) }
    var selectedRemoveIconLabel by remember { mutableIntStateOf(R.string.widget_app_launcher_remove_icon) }
    LaunchedEffect(state.launcherAppPackage, iconRevision, iconLookup) {
        selectedHasCustomIcon = if (state.launcherAppPackage.isNotBlank()) {
            settingsViewModel.hasCustomLauncherAppIcon(state.launcherAppPackage)
        } else {
            false
        }
        selectedRemoveIconLabel = if (state.launcherAppPackage.isNotBlank()) {
            launcherAppIconRemoveLabelRes(context.filesDir, state.launcherAppPackage, iconLookup)
        } else {
            R.string.widget_app_launcher_remove_icon
        }
    }
    val canPickImage = remember(context) { canOpenCustomIconPicker(context) }
    var pendingIconPackage by rememberSaveable { mutableStateOf<String?>(null) }
    val iconSavedToast = stringResource(R.string.widget_app_launcher_icon_saved)
    val iconTooLargeToast = stringResource(R.string.widget_app_launcher_icon_too_large)
    val iconInvalidToast = stringResource(R.string.widget_app_launcher_icon_invalid)
    val iconCopyFailedToast = stringResource(R.string.widget_app_launcher_icon_copy_failed)
    val wallpaperNoPickerToast = stringResource(R.string.settings_main_screen_wallpaper_no_picker)
    val pickCustomIcon = rememberLauncherForActivityResult(
        contract = CustomIconPickerContract()
    ) { uri: Uri? ->
        val pkg = pendingIconPackage
            ?: state.launcherAppPackage.takeIf { it.isNotBlank() }
            ?: return@rememberLauncherForActivityResult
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
            if (msg != null) {
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        AppLauncherLaunchModeSettings(
            state = state,
            settingsViewModel = settingsViewModel,
            showDoubleTapForceStopHint = true,
        )
        Text(
            text = if (selectedLabel != null) {
                stringResource(R.string.widget_app_launcher_selected, selectedLabel)
            } else {
                stringResource(R.string.widget_app_launcher_none_selected)
            },
            style = MaterialTheme.typography.tboxButton,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = stringResource(R.string.widget_app_launcher_pick_title),
            style = MaterialTheme.typography.tboxButton,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        OutlinedTextField(
            value = filterText,
            onValueChange = { filterText = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            label = {
                Text(
                    text = stringResource(R.string.widget_app_launcher_search),
                    style = MaterialTheme.typography.tboxCaption
                )
            },
            singleLine = true,
            enabled = state.togglesEnabled
        )
        filtered.forEach { app ->
            val isSelected = state.launcherAppPackage == app.packageName
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickableWithSound(enabled = state.togglesEnabled) {
                        state.launcherAppPackage = app.packageName
                    }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = isSelected,
                    onClick = rememberWrappedOnClick { state.launcherAppPackage = app.packageName },
                    enabled = state.togglesEnabled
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
                    if (isSelected) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = rememberWrappedOnClick {
                                    if (canPickImage) {
                                        pendingIconPackage = app.packageName
                                        if (!launchCustomIconPicker(context, pickCustomIcon)) {
                                            pendingIconPackage = null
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
                                    settingsViewModel.clearCustomLauncherAppIcon(app.packageName)
                                },
                                enabled = state.togglesEnabled && selectedHasCustomIcon
                            ) {
                                Text(
                                    text = stringResource(selectedRemoveIconLabel),
                                    style = MaterialTheme.typography.tboxCaption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
        if (requirePackageSelected && state.launcherAppPackage.isBlank()) {
            Text(
                text = stringResource(R.string.widget_app_launcher_required),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.tboxBody,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

private data class AppLauncherLaunchModeDropdownOption(
    val mode: AppLauncherLaunchMode,
    val label: String,
) {
    override fun toString(): String = label
}

private data class FreeformSideDropdownOption(
    val side: FreeformLaunchSide,
    val label: String,
) {
    override fun toString(): String = label
}

private data class VirtualDisplayDropdownOption(
    val displayId: Int?,
    val widthPx: Int?,
    val heightPx: Int?,
    val label: String,
) {
    override fun toString(): String = label
}

@Composable
private fun VirtualDisplayLaunchSettings(
    state: WidgetSelectionDialogState,
    settingsViewModel: SettingsViewModel,
) {
    val context = LocalContext.current
    val displaysJson by settingsViewModel.huVirtualDisplaysJson.collectAsStateWithLifecycle()
    val refreshing by settingsViewModel.huVirtualDisplaysRefreshing.collectAsStateWithLifecycle()
    val cachedDisplays = remember(displaysJson) {
        vad.dashing.tbox.adb.HuDisplayInfo.listFromJson(displaysJson)
    }
    val pickerDisplays = remember(cachedDisplays) {
        vad.dashing.tbox.adb.VirtualDisplayTargetResolver.forPicker(cachedDisplays)
    }
    val noneLabel = stringResource(R.string.widget_app_launcher_virtual_display_none)
    val unknownDisplayTemplate =
        stringResource(R.string.widget_app_launcher_virtual_display_unknown)
    val refreshOkTemplate =
        stringResource(R.string.widget_app_launcher_virtual_display_refresh_ok)
    val refreshFailTemplate =
        stringResource(R.string.widget_app_launcher_virtual_display_refresh_fail)
    val options = remember(
        pickerDisplays,
        state.launcherVirtualDisplayId,
        noneLabel,
        unknownDisplayTemplate,
    ) {
        buildList {
            add(VirtualDisplayDropdownOption(null, null, null, noneLabel))
            val ids = pickerDisplays.map { it.displayId }.toSet()
            pickerDisplays.forEach { info ->
                add(
                    VirtualDisplayDropdownOption(
                        info.displayId,
                        info.widthPx,
                        info.heightPx,
                        info.label(),
                    ),
                )
            }
            val selected = state.launcherVirtualDisplayId
            if (selected != null && selected > 0 && selected !in ids) {
                val w = state.launcherVirtualDisplayWidthPx
                val h = state.launcherVirtualDisplayHeightPx
                val sizeSuffix = if (w != null && h != null && w > 0 && h > 0) {
                    " · ${w}×${h}"
                } else {
                    ""
                }
                add(
                    VirtualDisplayDropdownOption(
                        selected,
                        w,
                        h,
                        unknownDisplayTemplate.format(selected) + sizeSuffix,
                    ),
                )
            }
        }
    }
    // Remap selected id when cache refreshes and size is known.
    LaunchedEffect(pickerDisplays, state.launcherVirtualDisplayId, state.launcherVirtualDisplayWidthPx) {
        val preferredId = state.launcherVirtualDisplayId ?: return@LaunchedEffect
        val resolved = vad.dashing.tbox.adb.VirtualDisplayTargetResolver.resolve(
            preferredId = preferredId,
            preferredWidth = state.launcherVirtualDisplayWidthPx,
            preferredHeight = state.launcherVirtualDisplayHeightPx,
            catalog = cachedDisplays,
        )
        if (resolved is vad.dashing.tbox.adb.VirtualDisplayTargetResolver.ResolveResult.Matched &&
            resolved.remapped
        ) {
            state.launcherVirtualDisplayId = resolved.display.displayId
            state.launcherVirtualDisplayWidthPx = resolved.display.widthPx
            state.launcherVirtualDisplayHeightPx = resolved.display.heightPx
        }
    }
    val selectedOption = options.firstOrNull { it.displayId == state.launcherVirtualDisplayId }
        ?: options.first()
    SettingDropdownGeneric(
        selectedValue = selectedOption,
        onValueChange = {
            state.launcherVirtualDisplayId = it.displayId
            state.launcherVirtualDisplayWidthPx = it.widthPx
            state.launcherVirtualDisplayHeightPx = it.heightPx
        },
        text = stringResource(R.string.widget_app_launcher_virtual_display),
        description = stringResource(R.string.widget_app_launcher_virtual_display_desc),
        enabled = state.togglesEnabled && !refreshing,
        options = options,
        selectorWidth = WidgetDialogDropdownSelectorWidth,
    )
    OutlinedButton(
        onClick = rememberWrappedOnClick {
            settingsViewModel.refreshHuVirtualDisplays(context) { outcome ->
                val msg = when (outcome) {
                    is vad.dashing.tbox.adb.VirtualDisplayAdb.RefreshOutcome.Success -> {
                        val pickerCount =
                            vad.dashing.tbox.adb.VirtualDisplayTargetResolver
                                .forPicker(outcome.displays)
                                .size
                        refreshOkTemplate.format(pickerCount)
                    }
                    is vad.dashing.tbox.adb.VirtualDisplayAdb.RefreshOutcome.Failed ->
                        refreshFailTemplate.format(
                            vad.dashing.tbox.adb.LocalhostAdbReasons.forVirtualDisplay(
                                context,
                                outcome.reason,
                                outcome.detail,
                            ),
                        )
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        },
        enabled = state.togglesEnabled && !refreshing,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    ) {
        Text(
            text = stringResource(
                if (refreshing) {
                    R.string.widget_app_launcher_virtual_display_refreshing
                } else {
                    R.string.widget_app_launcher_virtual_display_refresh
                },
            ),
            style = MaterialTheme.typography.tboxButton,
        )
    }
    Text(
        text = stringResource(R.string.widget_app_launcher_virtual_display_hint),
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}
