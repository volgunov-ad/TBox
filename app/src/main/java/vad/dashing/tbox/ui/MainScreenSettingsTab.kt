package vad.dashing.tbox.ui

import vad.dashing.tbox.FloatingScreenSource
import vad.dashing.tbox.ScreenBackgroundMode
import vad.dashing.tbox.LeftMenuTabField
import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.ui.theme.tboxTabLabel
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.TboxTextStyles
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.DEFAULT_WIDGET_TEXT_COLOR_DARK
import vad.dashing.tbox.DEFAULT_WIDGET_TEXT_COLOR_LIGHT
import vad.dashing.tbox.MIN_PANEL_GRID_SPACING_DP
import vad.dashing.tbox.MAX_PANEL_GRID_SPACING_DP
import vad.dashing.tbox.MIN_PANEL_LAYOUT_SNAP_DP
import vad.dashing.tbox.MAX_PANEL_LAYOUT_SNAP_DP
import vad.dashing.tbox.MainScreenWindowModeGeometry
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.displayWallpaperFolderSummary
import vad.dashing.tbox.hasManageAllFilesAccess
import vad.dashing.tbox.normalizeFilesystemWallpaperFolderPath
import java.io.File
import kotlin.math.roundToInt
import vad.dashing.tbox.ui.theme.DARK_THEME_BACKGROUND_COLOR_PRESET_2_INT
import vad.dashing.tbox.ui.theme.LIGHT_THEME_BACKGROUND_COLOR_PRESET_2_INT

@Composable
fun MainScreenSettingsTab(
    settingsViewModel: SettingsViewModel,
    currentTheme: Int,
    modifier: Modifier = Modifier,
    onRequestWallpaperStorageAccess: ((() -> Unit) -> Unit)? = null,
) {
    ScreenSettingsContent(settingsViewModel, currentTheme, modifier, onRequestWallpaperStorageAccess, null)
}

/** Settings shared by the main screen and, with [floating], by one floating screen. */
@Composable
internal fun ScreenSettingsContent(
    settingsViewModel: SettingsViewModel,
    currentTheme: Int,
    modifier: Modifier,
    onRequestWallpaperStorageAccess: ((() -> Unit) -> Unit)?,
    floating: FloatingScreenSettingsSlots?,
) {
    val screenSource = currentScreenSource(settingsViewModel)
    val context = LocalContext.current
    val mainScreenPanelsList by screenSource.mainScreenDashboards.collectAsStateWithLifecycle()
    val hasMainScreenPanels = mainScreenPanelsList.isNotEmpty()
    val activeMainScreenPanelId by screenSource.activeMainScreenPanelId.collectAsStateWithLifecycle()
    val mainScreenPanelDeleteInProgressId by
        screenSource.mainScreenPanelDeleteInProgressId.collectAsStateWithLifecycle()
    val isMainScreenPanelEnabled by screenSource.isMainScreenPanelEnabled.collectAsStateWithLifecycle()
    val isMainScreenPanelClickAction by
        screenSource.isMainScreenPanelClickAction.collectAsStateWithLifecycle()
    val isMainScreenPanelShowTboxDisconnectIndicator by
        screenSource.isMainScreenPanelShowTboxDisconnectIndicator.collectAsStateWithLifecycle()
    val mainScreenPanelRows by screenSource.mainScreenPanelRows.collectAsStateWithLifecycle()
    val mainScreenPanelCols by screenSource.mainScreenPanelCols.collectAsStateWithLifecycle()
    val mainScreenPanelGridSpacingDp by
        screenSource.mainScreenPanelGridSpacingDp.collectAsStateWithLifecycle()
    val mainScreenPanelsLayoutSnapDp by
        screenSource.mainScreenPanelsLayoutSnapDp.collectAsStateWithLifecycle()
    val mainScreenPanelsLayoutSnapEnabled by
        screenSource.mainScreenPanelsLayoutSnapEnabled.collectAsStateWithLifecycle()
    val mainScreenShowLayoutGrid by
        screenSource.mainScreenShowLayoutGrid.collectAsStateWithLifecycle()
    val mainScreenPanelsLiveEditEnabled by
        screenSource.mainScreenPanelsLiveEditEnabled.collectAsStateWithLifecycle()
    val isMainScreenOpenOnBootEnabled by
        screenSource.isMainScreenOpenOnBootEnabled.collectAsStateWithLifecycle()
    val mainScreenOpenOnBootDelaySeconds by
        screenSource.mainScreenOpenOnBootDelaySeconds.collectAsStateWithLifecycle()
    val mainScreenWindowModeGeometry by
        settingsViewModel.mainScreenWindowModeGeometry.collectAsStateWithLifecycle()
    val mainScreenWallpaperLightFolderUri by
        screenSource.mainScreenWallpaperLightFolderUri.collectAsStateWithLifecycle()
    val mainScreenWallpaperDarkFolderUri by
        screenSource.mainScreenWallpaperDarkFolderUri.collectAsStateWithLifecycle()
    val isMainScreenWallpaperCrop by
        screenSource.isMainScreenWallpaperCrop.collectAsStateWithLifecycle()
    val mainScreenCornerButtonSizeDp by
        screenSource.mainScreenCornerButtonSizeDp.collectAsStateWithLifecycle()
    val mainScreenCornerBtnBgLight by
        screenSource.mainScreenCornerButtonBackgroundLight.collectAsStateWithLifecycle()
    val mainScreenCornerBtnBgDark by
        screenSource.mainScreenCornerButtonBackgroundDark.collectAsStateWithLifecycle()
    val mainScreenCornerBtnIconLight by
        screenSource.mainScreenCornerButtonIconLight.collectAsStateWithLifecycle()
    val mainScreenCornerBtnIconDark by
        screenSource.mainScreenCornerButtonIconDark.collectAsStateWithLifecycle()
    val mainScreenPageCount by screenSource.mainScreenPageCount.collectAsStateWithLifecycle()
    val mainScreenPanelPageNumber by screenSource.mainScreenPanelPageNumber.collectAsStateWithLifecycle()
    val mainScreenCanvasBgLight by
        screenSource.mainScreenCanvasBackgroundLight.collectAsStateWithLifecycle()
    val mainScreenCanvasBgDark by
        screenSource.mainScreenCanvasBackgroundDark.collectAsStateWithLifecycle()
    val widgetColorPresetSlots by settingsViewModel.widgetColorPresetSlots.collectAsStateWithLifecycle()
    var cornerColorSegment by remember { mutableIntStateOf(0) }
    var mainScreenBgSegment by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val segment = colorThemeSegmentFor(currentTheme)
        cornerColorSegment = segment
        mainScreenBgSegment = segment
    }
    var lightFolderPathInput by remember { mutableStateOf("") }
    var darkFolderPathInput by remember { mutableStateOf("") }
    var showMainScreenPanelOrderDialog by remember { mutableStateOf(false) }

    LaunchedEffect(mainScreenWallpaperLightFolderUri) {
        val u = mainScreenWallpaperLightFolderUri
        lightFolderPathInput = if (u.startsWith("file://", ignoreCase = true)) {
            runCatching { File(u.toUri().path ?: "").absolutePath }.getOrDefault("")
        } else {
            ""
        }
    }
    LaunchedEffect(mainScreenWallpaperDarkFolderUri) {
        val u = mainScreenWallpaperDarkFolderUri
        darkFolderPathInput = if (u.startsWith("file://", ignoreCase = true)) {
            runCatching { File(u.toUri().path ?: "").absolutePath }.getOrDefault("")
        } else {
            ""
        }
    }

    var allFilesAccess by remember { mutableStateOf(hasManageAllFilesAccess()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allFilesAccess = hasManageAllFilesAccess()
    }
    fun openManageAllFilesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = "package:${context.packageName}".toUri()
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    val pickWallpaperLightFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            screenSource.saveMainScreenWallpaperLightFolderUri(uri.toString())
        }
    }
    val pickWallpaperDarkFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            screenSource.saveMainScreenWallpaperDarkFolderUri(uri.toString())
        }
    }
    val pickWallpaperLightImage = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            screenSource.applyMainScreenWallpaperFromPickedImage(context, uri, forLightTheme = true)
        }
    }
    val pickWallpaperDarkImage = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            screenSource.applyMainScreenWallpaperFromPickedImage(context, uri, forLightTheme = false)
        }
    }
    val openDocumentTreeIntent = remember {
        Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
    }
    val canOpenDocumentTree = remember {
        openDocumentTreeIntent.resolveActivity(context.packageManager) != null
    }
    val wallpaperNoPickerToast = stringResource(R.string.settings_main_screen_wallpaper_no_picker)
    val wallpaperPathInvalidToast =
        stringResource(R.string.settings_main_screen_wallpaper_path_invalid)
    fun launchLightWallpaperPicker() {
        if (canOpenDocumentTree) {
            pickWallpaperLightFolder.launch(null)
        } else {
            val getContent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
            if (getContent.resolveActivity(context.packageManager) != null) {
                val open = { pickWallpaperLightImage.launch("image/*") }
                if (onRequestWallpaperStorageAccess != null) {
                    onRequestWallpaperStorageAccess(open)
                } else {
                    open()
                }
            } else {
                Toast.makeText(
                    context,
                    wallpaperNoPickerToast,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    fun launchDarkWallpaperPicker() {
        if (canOpenDocumentTree) {
            pickWallpaperDarkFolder.launch(null)
        } else {
            val getContent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
            if (getContent.resolveActivity(context.packageManager) != null) {
                val open = { pickWallpaperDarkImage.launch("image/*") }
                if (onRequestWallpaperStorageAccess != null) {
                    onRequestWallpaperStorageAccess(open)
                } else {
                    open()
                }
            } else {
                Toast.makeText(
                    context,
                    wallpaperNoPickerToast,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val newMainPanelDefaultName = stringResource(R.string.floating_dashboard_new_panel_default)
    val scrollState = rememberScrollState()

    val sections = MainScreenSettingsSection.entries
    val sectionKeys = remember(sections) { sections.map { it.name } }
    var selectedSectionIndex by floating?.sectionIndex ?: rememberPersistedHorizontalSectionIndex(
        tabKey = LeftMenuTabField.MAIN_SCREEN_SETTINGS.id,
        sectionKeys = sectionKeys,
        settingsViewModel = settingsViewModel,
    )
    val selectedSection = sections[selectedSectionIndex.coerceIn(0, sections.lastIndex)]

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(if (floating != null) 0.dp else 18.dp)
    ) {
        if (floating == null) {
        Text(
            text = stringResource(R.string.tab_main_screen_settings),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        }
        HorizontalSectionTabRow(
            tabs = sections.map { section ->
                stringResource(
                    when (section) {
                        MainScreenSettingsSection.COMMON -> R.string.settings_tab_common
                        MainScreenSettingsSection.PANELS -> R.string.settings_tab_panels
                        MainScreenSettingsSection.BUTTONS -> R.string.settings_tab_buttons
                    },
                )
            },
            selectedIndex = selectedSectionIndex,
            onTabSelected = { selectedSectionIndex = it },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
        ) {
            when (selectedSection) {
                MainScreenSettingsSection.COMMON -> {
        floating?.commonTop?.invoke()
        if (floating != null) {
            val frameSource = LocalScreenSource.current as FloatingScreenSource
            val frameConfig by frameSource.config.collectAsStateWithLifecycle()
            SettingSwitch(
                frameConfig.settings.frameEditEnabled,
                { enabled -> frameSource.saveFrameEditEnabled(enabled) },
                stringResource(R.string.floating_screen_frame_edit_title),
                stringResource(R.string.floating_screen_frame_edit_desc),
                true,
            )
        }
        SettingSwitch(
            mainScreenPanelsLiveEditEnabled,
            { enabled -> screenSource.saveMainScreenPanelsLiveEditEnabled(enabled) },
            stringResource(R.string.settings_panels_live_edit_title),
            stringResource(R.string.settings_panels_live_edit_desc),
            true,
        )
        SettingSwitch(
            isMainScreenOpenOnBootEnabled,
            { enabled ->
                screenSource.saveMainScreenOpenOnBoot(enabled)
            },
            stringResource(if (floating != null) R.string.floating_screen_open_on_boot_title else R.string.settings_main_screen_open_on_boot_title),
            stringResource(if (floating != null) R.string.floating_screen_open_on_boot_desc else R.string.settings_main_screen_open_on_boot_desc),
            true
        )
        var bootOpenDelayDraft by remember {
            mutableStateOf(mainScreenOpenOnBootDelaySeconds.toString())
        }
        LaunchedEffect(mainScreenOpenOnBootDelaySeconds) {
            bootOpenDelayDraft = mainScreenOpenOnBootDelaySeconds.toString()
        }
        CalibrationIntCommitField(
            title = stringResource(if (floating != null) R.string.floating_screen_open_on_boot_delay_title else R.string.settings_main_screen_open_on_boot_delay_title),
            description = stringResource(if (floating != null) R.string.floating_screen_open_on_boot_delay_desc else R.string.settings_main_screen_open_on_boot_delay_desc),
            draft = bootOpenDelayDraft,
            onDraftChange = { bootOpenDelayDraft = it },
            savedValue = mainScreenOpenOnBootDelaySeconds,
            minValue = SettingsManager.MIN_MAIN_SCREEN_OPEN_ON_BOOT_DELAY_SECONDS,
            maxValue = SettingsManager.MAX_MAIN_SCREEN_OPEN_ON_BOOT_DELAY_SECONDS,
            onCommit = { value ->
                screenSource.saveMainScreenOpenOnBootDelaySeconds(value)
            },
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        if (floating != null) {
            floating.geometry()
        } else {
        SettingsTitle(stringResource(R.string.settings_main_screen_window_mode_title))
        Text(
            text = stringResource(R.string.settings_main_screen_window_mode_desc),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        val mainScreenWindowModeAutoGeometry by
            settingsViewModel.mainScreenWindowModeAutoGeometry.collectAsStateWithLifecycle()
        SettingSwitch(
            mainScreenWindowModeAutoGeometry,
            { enabled -> settingsViewModel.saveMainScreenWindowModeAutoGeometry(enabled) },
            stringResource(R.string.settings_main_screen_window_mode_auto_title),
            stringResource(R.string.settings_main_screen_window_mode_auto_desc),
            true,
        )
        if (!mainScreenWindowModeAutoGeometry) {
            val displayMetrics = remember(context) {
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                (context.getSystemService(WindowManager::class.java))
                    .defaultDisplay.getRealMetrics(metrics)
                metrics
            }
            val windowGeom = mainScreenWindowModeGeometry
                ?: MainScreenWindowModeGeometry.defaultForDisplay(
                    displayMetrics.widthPixels,
                    displayMetrics.heightPixels,
                )
            GeometryWhxyCommitBlock(
                widthLabel = stringResource(R.string.settings_main_screen_window_mode_width),
                heightLabel = stringResource(R.string.settings_main_screen_window_mode_height),
                xLabel = stringResource(R.string.settings_main_screen_window_mode_x),
                yLabel = stringResource(R.string.settings_main_screen_window_mode_y),
                savedWidth = windowGeom.width,
                savedHeight = windowGeom.height,
                savedX = windowGeom.startX,
                savedY = windowGeom.startY,
                minWidth = MainScreenWindowModeGeometry.MIN_SIZE,
                minHeight = MainScreenWindowModeGeometry.MIN_SIZE,
                minX = 0,
                minY = 0,
                modifier = Modifier.padding(top = 4.dp),
                onCommit = { w, h, x, y ->
                    settingsViewModel.saveMainScreenWindowModeGeometry(
                        MainScreenWindowModeGeometry(x, y, w, h),
                    )
                },
            )
        }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(R.string.settings_main_screen_page_count_title))
        SettingDropdownGeneric(
            selectedValue = mainScreenPageCount,
            onValueChange = { screenSource.saveMainScreenPageCount(it) },
            text = "",
            description = stringResource(R.string.settings_main_screen_page_count_hint),
            enabled = true,
            options = SettingsManager.MAIN_SCREEN_PAGE_COUNT_OPTIONS,
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingsTitle(stringResource(if (floating != null) R.string.floating_screen_wallpaper_title else R.string.settings_main_screen_wallpaper_title))
        floating?.backgroundMode?.invoke()
        val backgroundMode = floating?.mode ?: ScreenBackgroundMode.WALLPAPER
        if (backgroundMode == ScreenBackgroundMode.WALLPAPER) {
        Text(
            text = stringResource(if (floating != null) R.string.floating_screen_wallpaper_folder_hint else R.string.settings_main_screen_wallpaper_folder_hint),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !allFilesAccess) {
            Text(
                text = stringResource(R.string.settings_main_screen_wallpaper_all_files_hint),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            OutlinedButton(
                onClick = rememberWrappedOnClick { openManageAllFilesSettings() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Text(stringResource(R.string.settings_main_screen_wallpaper_open_all_files_settings), style = MaterialTheme.typography.tboxBody)
            }
        }
        if (allFilesAccess) {
            Text(
                text = stringResource(R.string.settings_main_screen_wallpaper_path_mode_hint),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Text(
            text = stringResource(R.string.settings_main_screen_wallpaper_light),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
        )
        if (mainScreenWallpaperLightFolderUri.isNotBlank()) {
            Text(
                text = stringResource(
                    R.string.settings_main_screen_wallpaper_current_path,
                    displayWallpaperFolderSummary(mainScreenWallpaperLightFolderUri)
                ),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = rememberWrappedOnClick { launchLightWallpaperPicker() },
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.settings_main_screen_wallpaper_pick_source), style = MaterialTheme.typography.tboxButton)
            }
            OutlinedButton(
                onClick = rememberWrappedOnClick { screenSource.saveMainScreenWallpaperLightFolderUri(null) },
                enabled = mainScreenWallpaperLightFolderUri.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.action_delete), style = MaterialTheme.typography.tboxButton)
            }
        }
        if (allFilesAccess) {
            OutlinedTextField(
                value = lightFolderPathInput,
                onValueChange = { lightFolderPathInput = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                label = {
                    Text(
                        stringResource(R.string.settings_main_screen_wallpaper_path_label),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
                singleLine = true,
            )
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    if (normalizeFilesystemWallpaperFolderPath(lightFolderPathInput) != null) {
                        screenSource.applyMainScreenWallpaperFilesystemFolderPath(
                            lightFolderPathInput,
                            forLightTheme = true
                        )
                    } else {
                        Toast.makeText(
                            context,
                            wallpaperPathInvalidToast,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Text(stringResource(R.string.settings_main_screen_wallpaper_apply_path), style = MaterialTheme.typography.tboxBody)
            }
        }
        Text(
            text = stringResource(R.string.settings_main_screen_wallpaper_dark),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        if (mainScreenWallpaperDarkFolderUri.isNotBlank()) {
            Text(
                text = stringResource(
                    R.string.settings_main_screen_wallpaper_current_path,
                    displayWallpaperFolderSummary(mainScreenWallpaperDarkFolderUri)
                ),
                style = MaterialTheme.typography.tboxCaption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = rememberWrappedOnClick { launchDarkWallpaperPicker() },
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.settings_main_screen_wallpaper_pick_source), style = MaterialTheme.typography.tboxButton)
            }
            OutlinedButton(
                onClick = rememberWrappedOnClick { screenSource.saveMainScreenWallpaperDarkFolderUri(null) },
                enabled = mainScreenWallpaperDarkFolderUri.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.action_delete), style = MaterialTheme.typography.tboxButton)
            }
        }
        if (allFilesAccess) {
            OutlinedTextField(
                value = darkFolderPathInput,
                onValueChange = { darkFolderPathInput = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                label = {
                    Text(
                        stringResource(R.string.settings_main_screen_wallpaper_path_label),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
                singleLine = true,
            )
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    if (normalizeFilesystemWallpaperFolderPath(darkFolderPathInput) != null) {
                        screenSource.applyMainScreenWallpaperFilesystemFolderPath(
                            darkFolderPathInput,
                            forLightTheme = false
                        )
                    } else {
                        Toast.makeText(
                            context,
                            wallpaperPathInvalidToast,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(stringResource(R.string.settings_main_screen_wallpaper_apply_path), style = MaterialTheme.typography.tboxBody)
            }
        }
        SettingSwitch(
            isMainScreenWallpaperCrop,
            { crop -> screenSource.saveMainScreenWallpaperCrop(crop) },
            stringResource(R.string.settings_main_screen_wallpaper_scale_crop_title),
            stringResource(R.string.settings_main_screen_wallpaper_scale_crop_desc),
            true
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        }
        if (backgroundMode != ScreenBackgroundMode.TRANSPARENT) {
        SettingsTitle(stringResource(if (floating != null) R.string.floating_screen_canvas_bg_title else R.string.settings_main_screen_canvas_bg_title))
        Text(
            text = stringResource(R.string.settings_main_screen_canvas_bg_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        WidgetColorThemeSegmentRow(
            selectedSegment = mainScreenBgSegment,
            onSegmentSelected = { mainScreenBgSegment = it },
            enabled = true
        )
        if (mainScreenBgSegment == 0) {
            WidgetColorSetting(
                title = stringResource(R.string.settings_main_screen_canvas_bg_light),
                colorValue = mainScreenCanvasBgLight,
                enabled = true,
                onColorChange = { screenSource.saveMainScreenCanvasBackgroundLight(it) },
                presetSlots = widgetColorPresetSlots,
                onPresetSlotColorSave = settingsViewModel::saveWidgetColorPresetSlot,
            )
        } else {
            WidgetColorSetting(
                title = stringResource(R.string.settings_main_screen_canvas_bg_dark),
                colorValue = mainScreenCanvasBgDark,
                enabled = true,
                onColorChange = { screenSource.saveMainScreenCanvasBackgroundDark(it) },
                presetSlots = widgetColorPresetSlots,
                onPresetSlotColorSave = settingsViewModel::saveWidgetColorPresetSlot,
            )
        }
        OutlinedButton(
            onClick = rememberWrappedOnClick {
                screenSource.saveMainScreenCanvasBackgroundLight(LIGHT_THEME_BACKGROUND_COLOR_PRESET_2_INT)
                screenSource.saveMainScreenCanvasBackgroundDark(DARK_THEME_BACKGROUND_COLOR_PRESET_2_INT)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Text(stringResource(R.string.settings_main_screen_canvas_bg_reset), style = MaterialTheme.typography.tboxBody)
        }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SettingSliderInt(
            value = mainScreenPanelsLayoutSnapDp,
            onValueChange = { screenSource.saveMainScreenPanelsLayoutSnapDp(it) },
            text = stringResource(
                R.string.settings_main_screen_layout_snap_step_title,
                mainScreenPanelsLayoutSnapDp,
            ),
            description = stringResource(R.string.settings_main_screen_layout_snap_step_desc),
            minValue = MIN_PANEL_LAYOUT_SNAP_DP,
            maxValue = MAX_PANEL_LAYOUT_SNAP_DP,
        )
        SettingSwitch(
            mainScreenPanelsLayoutSnapEnabled,
            { enabled -> screenSource.saveMainScreenPanelsLayoutSnapEnabled(enabled) },
            stringResource(R.string.settings_main_screen_layout_snap_enabled_title),
            stringResource(R.string.settings_main_screen_layout_snap_enabled_desc),
            true,
        )
        SettingSwitch(
            mainScreenShowLayoutGrid,
            { enabled -> screenSource.saveMainScreenShowLayoutGrid(enabled) },
            stringResource(R.string.settings_main_screen_show_layout_grid_title),
            stringResource(if (floating != null) R.string.floating_screen_show_layout_grid_desc else R.string.settings_main_screen_show_layout_grid_desc),
            true,
        )
        floating?.commonBottom?.invoke()
                }

                MainScreenSettingsSection.PANELS -> {
        SettingsTitle(stringResource(if (floating != null) R.string.floating_screen_panels_title else R.string.settings_main_screen_panels_title))
        if (hasMainScreenPanels) {
            MainScreenPanelEditor(
                panels = mainScreenPanelsList,
                selectedPanelId = activeMainScreenPanelId,
                onSelectPanelId = { panelId ->
                    screenSource.saveSelectedMainScreenPanelId(panelId)
                },
                onRenamePanel = { panelId, name ->
                    screenSource.saveMainScreenPanelName(panelId, name)
                },
                onAddPanel = {
                    screenSource.addMainScreenDashboard(newMainPanelDefaultName)
                },
                onDeletePanel = { panelId ->
                    screenSource.deleteMainScreenPanelFromSettings(panelId)
                },
                deleteInProgressPanelId = mainScreenPanelDeleteInProgressId,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            OutlinedButton(
                onClick = rememberWrappedOnClick { showMainScreenPanelOrderDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.settings_panels_order_button),
                    style = MaterialTheme.typography.tboxButton,
                )
            }
        } else {
            Button(
                onClick = rememberWrappedOnClick {
                    screenSource.addMainScreenDashboard(newMainPanelDefaultName)
                },
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Text(stringResource(R.string.action_add), style = MaterialTheme.typography.tboxButton)
            }
        }
        SettingSwitch(
            isMainScreenPanelEnabled,
            { enabled ->
                screenSource.saveMainScreenPanelSetting(enabled)
            },
            stringResource(if (floating != null) R.string.floating_screen_show_panel_title else R.string.settings_show_main_screen_panel_title),
            "",
            hasMainScreenPanels
        )
        SettingSwitch(
            isMainScreenPanelClickAction,
            { enabled ->
                screenSource.saveMainScreenPanelClickAction(enabled)
            },
            stringResource(if (floating != null) R.string.floating_screen_open_app_on_click_title else R.string.settings_open_app_on_main_screen_panel_click_title),
            "",
            hasMainScreenPanels
        )
        SettingSwitch(
            isMainScreenPanelShowTboxDisconnectIndicator,
            { enabled ->
                screenSource.saveMainScreenPanelShowTboxDisconnectIndicator(enabled)
            },
            stringResource(R.string.settings_floating_tbox_disconnect_indicator_title),
            "",
            hasMainScreenPanels
        )
        SettingDropdownGeneric(
            mainScreenPanelRows,
            { rows ->
                screenSource.saveMainScreenPanelRows(rows)
            },
            stringResource(if (floating != null) R.string.floating_screen_panel_rows_title else R.string.settings_main_screen_panel_rows_title),
            "",
            hasMainScreenPanels,
            SettingsManager.DASHBOARD_PANEL_GRID_OPTIONS
        )
        SettingDropdownGeneric(
            mainScreenPanelCols,
            { cols ->
                screenSource.saveMainScreenPanelCols(cols)
            },
            stringResource(if (floating != null) R.string.floating_screen_panel_cols_title else R.string.settings_main_screen_panel_cols_title),
            "",
            hasMainScreenPanels,
            SettingsManager.DASHBOARD_PANEL_GRID_OPTIONS
        )
        SettingSliderInt(
            value = mainScreenPanelGridSpacingDp,
            onValueChange = { screenSource.saveMainScreenPanelGridSpacingDp(it) },
            text = stringResource(
                R.string.settings_panel_grid_spacing_title,
                mainScreenPanelGridSpacingDp,
            ),
            description = stringResource(R.string.settings_panel_grid_spacing_desc),
            minValue = MIN_PANEL_GRID_SPACING_DP,
            maxValue = MAX_PANEL_GRID_SPACING_DP,
            enabled = hasMainScreenPanels,
        )
        val selectedMainPanel = remember(mainScreenPanelsList, activeMainScreenPanelId) {
            mainScreenPanelsList.firstOrNull { it.id == activeMainScreenPanelId }
                ?: mainScreenPanelsList.firstOrNull()
        }
        if (selectedMainPanel != null) {
            key(selectedMainPanel.id) {
                var panelBgThemeSegment by remember { mutableIntStateOf(0) }
                PanelBackgroundAppearanceSettingsSection(
                    panelStorageId = selectedMainPanel.id,
                    enabled = hasMainScreenPanels,
                    colorThemeSegment = panelBgThemeSegment,
                    onColorThemeSegmentChange = { panelBgThemeSegment = it },
                    backgroundColorLight = selectedMainPanel.panelBackgroundColorLight,
                    backgroundColorDark = selectedMainPanel.panelBackgroundColorDark,
                    onBackgroundColorLightChange = { color ->
                        screenSource.saveMainScreenPanelBackgroundStyle(
                            backgroundColorLight = color,
                            backgroundColorDark = selectedMainPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = selectedMainPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = selectedMainPanel.panelBackgroundImageRelPathDark,
                            panelShape = selectedMainPanel.panelShape,
                            panelId = selectedMainPanel.id,
                        )
                    },
                    onBackgroundColorDarkChange = { color ->
                        screenSource.saveMainScreenPanelBackgroundStyle(
                            backgroundColorLight = selectedMainPanel.panelBackgroundColorLight,
                            backgroundColorDark = color,
                            backgroundImageRelPathLight = selectedMainPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = selectedMainPanel.panelBackgroundImageRelPathDark,
                            panelShape = selectedMainPanel.panelShape,
                            panelId = selectedMainPanel.id,
                        )
                    },
                    backgroundImageRelPathLight = selectedMainPanel.panelBackgroundImageRelPathLight,
                    backgroundImageRelPathDark = selectedMainPanel.panelBackgroundImageRelPathDark,
                    onBackgroundImageRelPathLightChange = { path ->
                        screenSource.saveMainScreenPanelBackgroundStyle(
                            backgroundColorLight = selectedMainPanel.panelBackgroundColorLight,
                            backgroundColorDark = selectedMainPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = path,
                            backgroundImageRelPathDark = selectedMainPanel.panelBackgroundImageRelPathDark,
                            panelShape = selectedMainPanel.panelShape,
                            panelId = selectedMainPanel.id,
                        )
                    },
                    onBackgroundImageRelPathDarkChange = { path ->
                        screenSource.saveMainScreenPanelBackgroundStyle(
                            backgroundColorLight = selectedMainPanel.panelBackgroundColorLight,
                            backgroundColorDark = selectedMainPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = selectedMainPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = path,
                            panelShape = selectedMainPanel.panelShape,
                            panelId = selectedMainPanel.id,
                        )
                    },
                    panelShape = selectedMainPanel.panelShape,
                    onPanelShapeChange = { shape ->
                        screenSource.saveMainScreenPanelBackgroundStyle(
                            backgroundColorLight = selectedMainPanel.panelBackgroundColorLight,
                            backgroundColorDark = selectedMainPanel.panelBackgroundColorDark,
                            backgroundImageRelPathLight = selectedMainPanel.panelBackgroundImageRelPathLight,
                            backgroundImageRelPathDark = selectedMainPanel.panelBackgroundImageRelPathDark,
                            panelShape = shape,
                            panelId = selectedMainPanel.id,
                        )
                    },
                    settingsViewModel = settingsViewModel,
                    presetSlots = widgetColorPresetSlots,
                )
            }
        }
        SettingDropdownGeneric(
            mainScreenPanelPageNumber,
            { page -> screenSource.saveMainScreenPanelPageNumber(page) },
            stringResource(R.string.settings_main_screen_panel_page_title),
            stringResource(R.string.settings_main_screen_panel_page_desc),
            hasMainScreenPanels,
            (1..mainScreenPageCount).toList(),
        )
        MainScreenPanelRelativeLayoutSettings(
            screenSource = screenSource,
            modifier = Modifier.padding(top = 8.dp),
            enabled = hasMainScreenPanels
        )
                }

                MainScreenSettingsSection.BUTTONS -> {
        floating?.buttonsTop?.invoke()
        Text(
            text = stringResource(R.string.settings_main_screen_corner_buttons_size, mainScreenCornerButtonSizeDp),
            style = MaterialTheme.typography.tboxTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
        )
        Text(
            text = stringResource(if (floating != null) R.string.floating_screen_corner_buttons_size_hint else R.string.settings_main_screen_corner_buttons_size_hint),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Text(
            text = stringResource(if (floating != null) R.string.floating_screen_corner_buttons_applies_desc else R.string.settings_main_screen_corner_buttons_applies_desc),
            style = MaterialTheme.typography.tboxBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Slider(
            value = mainScreenCornerButtonSizeDp.toFloat(),
            onValueChange = { v ->
                screenSource.saveMainScreenCornerButtonSizeDp(v.roundToInt().coerceIn(10, 100))
            },
            valueRange = 10f..100f,
            steps = 89,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        WidgetColorThemeSegmentRow(
            selectedSegment = cornerColorSegment,
            onSegmentSelected = { cornerColorSegment = it },
            enabled = true
        )
        if (cornerColorSegment == 0) {
            WidgetColorSetting(
                title = stringResource(R.string.settings_main_screen_corner_buttons_bg_light),
                colorValue = mainScreenCornerBtnBgLight,
                enabled = true,
                onColorChange = { screenSource.saveMainScreenCornerButtonBackgroundLight(it) },
                presetSlots = widgetColorPresetSlots,
                onPresetSlotColorSave = settingsViewModel::saveWidgetColorPresetSlot,
            )
            WidgetColorSetting(
                title = stringResource(R.string.settings_main_screen_corner_buttons_icon_light),
                colorValue = mainScreenCornerBtnIconLight,
                enabled = true,
                onColorChange = { screenSource.saveMainScreenCornerButtonIconLight(it) },
                presetSlots = widgetColorPresetSlots,
                onPresetSlotColorSave = settingsViewModel::saveWidgetColorPresetSlot,
            )
        } else {
            WidgetColorSetting(
                title = stringResource(R.string.settings_main_screen_corner_buttons_bg_dark),
                colorValue = mainScreenCornerBtnBgDark,
                enabled = true,
                onColorChange = { screenSource.saveMainScreenCornerButtonBackgroundDark(it) },
                presetSlots = widgetColorPresetSlots,
                onPresetSlotColorSave = settingsViewModel::saveWidgetColorPresetSlot,
            )
            WidgetColorSetting(
                title = stringResource(R.string.settings_main_screen_corner_buttons_icon_dark),
                colorValue = mainScreenCornerBtnIconDark,
                enabled = true,
                onColorChange = { screenSource.saveMainScreenCornerButtonIconDark(it) },
                presetSlots = widgetColorPresetSlots,
                onPresetSlotColorSave = settingsViewModel::saveWidgetColorPresetSlot,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = rememberWrappedOnClick {
                    screenSource.saveMainScreenCornerButtonSizeDp(32)
                    screenSource.saveMainScreenCornerButtonBackgroundLight(0x00000000)
                    screenSource.saveMainScreenCornerButtonBackgroundDark(0x00000000)
                    screenSource.saveMainScreenCornerButtonIconLight(
                        DEFAULT_WIDGET_TEXT_COLOR_LIGHT
                    )
                    screenSource.saveMainScreenCornerButtonIconDark(
                        DEFAULT_WIDGET_TEXT_COLOR_DARK
                    )
                },
                modifier = Modifier.weight(1f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text(
                    stringResource(R.string.settings_main_screen_corner_buttons_reset),
                    style = MaterialTheme.typography.tboxBody,
                    maxLines = 2
                )
            }
        }
                }
            }
        }
    }

        if (showMainScreenPanelOrderDialog) {
            PanelOrderConfigDialog(
                visible = true,
                title = stringResource(if (floating != null) R.string.floating_screen_panels_order_dialog_title else R.string.settings_main_screen_panels_order_dialog_title),
                hint = stringResource(R.string.settings_panels_order_dialog_hint),
                items = mainScreenPanelsList.map { panel ->
                    PanelOrderItem(
                        id = panel.id,
                        name = panel.name.ifBlank { panel.id },
                    )
                },
                onDismiss = { showMainScreenPanelOrderDialog = false },
                onSave = { orderedIds ->
                    val byId = mainScreenPanelsList.associateBy { it.id }
                    val reordered = buildList {
                        orderedIds.forEach { panelId ->
                            byId[panelId]?.let { add(it) }
                        }
                        mainScreenPanelsList.forEach { panel ->
                            if (orderedIds.none { it == panel.id }) add(panel)
                        }
                    }
                    screenSource.saveMainScreenDashboards(reordered)
                },
            )
        }
}
