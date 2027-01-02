package vad.dashing.tbox.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.util.Log
import android.widget.Toast
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vad.dashing.tbox.AdayoStockAppWindow
import vad.dashing.tbox.AppContextHolder
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.R
import vad.dashing.tbox.SettingsViewModel
import vad.dashing.tbox.adb.AdbIoErrors
import vad.dashing.tbox.adb.LocalhostAdbReasons
import vad.dashing.tbox.adb.PackageAdbActions
import vad.dashing.tbox.dexopt.AppDexoptCodec
import vad.dashing.tbox.dexopt.AppDexoptCompiler
import vad.dashing.tbox.dexopt.AppDexoptPhase
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxTitle

internal data class AppListRow(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    val hidden: Boolean,
    val canUninstall: Boolean,
    val canOpen: Boolean = true,
    val adbStatus: PackageAdbActions.PackageStatus? = null,
    val apkBytes: Long? = null,
)

internal data class PendingAdbAction(
    val row: AppListRow,
    val action: PackageAdbActions.Action,
    val actionLabel: String,
    val selfPackage: Boolean,
    val homeLauncher: Boolean,
)

internal fun canRequestUninstall(pm: PackageManager, packageName: String): Boolean {
    return runCatching {
        val info = pm.getApplicationInfo(packageName, 0)
        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        !isSystem || isUpdatedSystem
    }.getOrDefault(false)
}

private const val APP_LIST_UNINSTALL_TAG = "AppListUninstall"

/**
 * Builds the system uninstall intent (`ACTION_DELETE` / `package:` URI).
 * Requires [android.Manifest.permission.REQUEST_DELETE_PACKAGES] (declared in the manifest).
 */
internal fun buildSystemUninstallIntent(packageName: String): Intent {
    return Intent(Intent.ACTION_DELETE).apply {
        data = "package:$packageName".toUri()
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/**
 * Opens the system uninstall confirmation UI for [packageName].
 * Keeps the App List dialog open; only the in-app confirm is dismissed by the caller.
 * Returns false if no handler could be started (caller may show a toast).
 */
internal fun requestSystemUninstall(context: Context, packageName: String): Boolean {
    val appContext = context.applicationContext
    val pm = appContext.packageManager
    val primary = buildSystemUninstallIntent(packageName)
    val fallback = Intent(Intent.ACTION_UNINSTALL_PACKAGE).apply {
        data = "package:$packageName".toUri()
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val intent = when {
        primary.resolveActivity(pm) != null -> primary
        fallback.resolveActivity(pm) != null -> fallback
        else -> primary
    }
    return try {
        // Prefer Activity when available so the installer stacks on the same task when possible.
        val launchContext: Context = context as? Activity ?: appContext
        if (launchContext !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        launchContext.startActivity(intent)
        true
    } catch (e: Exception) {
        Log.w(APP_LIST_UNINSTALL_TAG, "Failed to start uninstall for $packageName", e)
        false
    }
}

/**
 * Case-insensitive substring match on app [label] or [packageName].
 * Blank [query] matches everything (full list).
 */
internal fun appListMatchesFilter(label: String, packageName: String, query: String): Boolean {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return true
    return label.lowercase().contains(needle) || packageName.lowercase().contains(needle)
}

/**
 * Exit App List advanced ADB without blocking the caller.
 * [DisposableEffect] runs on the composition thread; [PackageAdbActions.exitAdvancedSession]
 * can wait on [PackageAdbActions] sessionMutex while enter/refresh still holds a live ADB
 * session (connect/session timeouts of several seconds) — [kotlinx.coroutines.runBlocking]
 * there ANRs the HU and can starve [android.app.Service.startForeground].
 */
internal fun scheduleAppListAdvancedSessionExit(
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    isActive: () -> Boolean = { PackageAdbActions.isAdvancedSessionActive() },
    exit: suspend () -> Unit = {
        AppContextHolder.appContextOrNull?.let { PackageAdbActions.exitAdvancedSession(it) }
    },
): Job? {
    if (!isActive()) return null
    return scope.launch {
        try {
            exit()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(APP_LIST_UNINSTALL_TAG, "Failed to exit App List advanced ADB session", e)
        }
    }
}

internal fun formatAppListAdbStatusLine(
    status: PackageAdbActions.PackageStatus?,
    hiddenLabel: String,
    disabledLabel: String,
    runningLabel: String,
    fromApkLabel: String = AppDexoptCodec.STATUS_RUN_FROM_APK,
    compilingLabel: String? = null,
    apkSizeLabel: String? = null,
): String? {
    if (status == null) return null
    val parts = buildList {
        if (status.systemHidden) add(hiddenLabel)
        if (status.disabled) add(disabledLabel)
        if (status.running) add(runningLabel)
        when {
            compilingLabel != null -> add(compilingLabel)
            status.dexoptFilter == AppDexoptCodec.STATUS_RUN_FROM_APK -> add(fromApkLabel)
            status.dexoptFilter != null -> add(status.dexoptFilter)
        }
        if (apkSizeLabel != null) add(apkSizeLabel)
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** Base + split APK bytes; null for packages that are not installed for this user. */
internal fun appApkBytes(pm: PackageManager, packageName: String): Long? = runCatching {
    val info = pm.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES)
    val paths = listOfNotNull(info.sourceDir) + info.splitSourceDirs.orEmpty()
    paths.sumOf { File(it).length() }.takeIf { it > 0L }
}.getOrNull()

internal fun bytesToMb(bytes: Long): Int = ((bytes + 512 * 1024) / (1024 * 1024)).toInt()

internal fun canCompileSpeed(apkBytes: Long?): Boolean =
    apkBytes == null || apkBytes <= AppDexoptCodec.SPEED_MAX_APK_BYTES

internal enum class DexoptWaitResult { Reached, Timeout, Aborted }

/** `verify` lands in seconds, `speed` of a ~70 MB APK in ~1–2 min; dex2oat itself dies at ~570 s. */
private const val DEXOPT_FIRST_POLL_MS = 20_000L
private const val DEXOPT_POLL_INTERVAL_MS = 30_000L
private const val DEXOPT_TIMEOUT_MS = 600_000L

/** Polls [check] until the target filter shows up; stops when the advanced session ends. */
internal suspend fun awaitDexoptFilter(
    check: suspend () -> Boolean?,
    isSessionActive: () -> Boolean,
    delayFn: suspend (Long) -> Unit = { delay(it) },
    firstPollMs: Long = DEXOPT_FIRST_POLL_MS,
    intervalMs: Long = DEXOPT_POLL_INTERVAL_MS,
    timeoutMs: Long = DEXOPT_TIMEOUT_MS,
): DexoptWaitResult {
    var waited = firstPollMs
    delayFn(firstPollMs)
    while (true) {
        if (!isSessionActive()) return DexoptWaitResult.Aborted
        if (check() == true) return DexoptWaitResult.Reached
        if (waited >= timeoutMs) return DexoptWaitResult.Timeout
        delayFn(intervalMs)
        waited += intervalMs
    }
}

internal fun adbActionLabelRes(action: PackageAdbActions.Action, status: PackageAdbActions.PackageStatus?): Int {
    return when (action) {
        PackageAdbActions.Action.Hide,
        PackageAdbActions.Action.Unhide,
        -> if (status?.systemHidden == true) {
            R.string.app_list_adb_unhide
        } else {
            R.string.app_list_adb_hide
        }
        PackageAdbActions.Action.Disable,
        PackageAdbActions.Action.Enable,
        -> if (status?.disabled == true) {
            R.string.app_list_adb_enable
        } else {
            R.string.app_list_adb_disable
        }
        PackageAdbActions.Action.ForceStop -> R.string.app_list_adb_force_stop
        PackageAdbActions.Action.CompileSpeed -> R.string.app_list_adb_compile_speed
        PackageAdbActions.Action.CompileSpeedProfile -> R.string.app_list_adb_compile_speed_profile
        PackageAdbActions.Action.CompileVerify -> R.string.app_list_adb_compile_verify
    }
}

internal fun adbToggleAction(
    hideOrUnhide: Boolean,
    status: PackageAdbActions.PackageStatus?,
): PackageAdbActions.Action {
    return if (hideOrUnhide) {
        if (status?.systemHidden == true) {
            PackageAdbActions.Action.Unhide
        } else {
            PackageAdbActions.Action.Hide
        }
    } else {
        if (status?.disabled == true) {
            PackageAdbActions.Action.Enable
        } else {
            PackageAdbActions.Action.Disable
        }
    }
}

@Composable
internal fun AppListDialog(
    visible: Boolean,
    settingsViewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val uninstallFailedToast = stringResource(R.string.app_list_uninstall_failed)
    val iconRevision by settingsViewModel.launcherAppIconRevision.collectAsStateWithLifecycle()
    val hiddenPackages by settingsViewModel.appListHiddenPackages.collectAsStateWithLifecycle()
    val launchableApps = rememberLaunchableAppEntries(settingsViewModel, iconRevision)
    val installedApps = rememberInstalledAppEntries(settingsViewModel, iconRevision)
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var advancedMode by rememberSaveable { mutableStateOf(false) }
    var filterText by rememberSaveable { mutableStateOf("") }
    var pendingUninstall by remember { mutableStateOf<AppListRow?>(null) }
    var pendingAdb by remember { mutableStateOf<PendingAdbAction?>(null) }
    var adbStatuses by remember { mutableStateOf<Map<String, PackageAdbActions.PackageStatus>>(emptyMap()) }
    var adbBusy by remember { mutableStateOf(false) }
    /** Package → target filter of the background compile this dialog started. */
    var compiling by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val compilePolls = remember { mutableMapOf<String, Job>() }
    var apkSizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    val selfDexopt by AppDexoptCompiler.state.collectAsStateWithLifecycle()
    val compileBusy = compiling.isNotEmpty() || selfDexopt.phase == AppDexoptPhase.Compiling
    val pm = remember(context) { context.packageManager }
    val homePackage = remember(pm) { resolveHomeLauncherPackage(pm) }
    val selfPackage = remember(context) { context.packageName }
    // Same gate as App Shortcut picker for STOCK_WINDOW (A10 / Adayo launcher only).
    val stockWindowAvailable = remember(context) {
        AdayoStockAppWindow.isAvailable(context)
    }
    val headUnitCanMode by settingsViewModel.headUnitCanMode.collectAsStateWithLifecycle()
    val dclEnvEnabled by
        settingsViewModel.dclLauncherEnvironmentEnabled.collectAsStateWithLifecycle()
    // Env ON: App List Open always uses DCL app_area; hide the stock-window twin button.
    val showStockWindowOpen = !dclEnvEnabled && (
        stockWindowAvailable ||
            headUnitCanMode == HeadUnitCanMode.Android10Vhal
        )

    val apps = if (advancedMode) installedApps else launchableApps

    LaunchedEffect(advancedMode, installedApps) {
        if (!advancedMode) return@LaunchedEffect
        apkSizes = withContext(Dispatchers.IO) {
            installedApps.mapNotNull { entry ->
                appApkBytes(pm, entry.packageName)?.let { entry.packageName to it }
            }.toMap()
        }
    }

    val rows = remember(apps, hiddenPackages, showHidden, pm, advancedMode, adbStatuses, apkSizes) {
        apps.map { entry ->
            val hidden = entry.packageName in hiddenPackages
            AppListRow(
                packageName = entry.packageName,
                label = entry.label,
                icon = entry.icon,
                hidden = hidden,
                canUninstall = canRequestUninstall(pm, entry.packageName),
                canOpen = if (advancedMode) {
                    packageHasLaunchIntent(pm, entry.packageName)
                } else {
                    true
                },
                adbStatus = adbStatuses[entry.packageName],
                apkBytes = if (advancedMode) apkSizes[entry.packageName] else null,
            )
        }.filter { showHidden || !it.hidden }
            // Advanced mode keeps ADB-hidden/disabled packages visible even when not launchable.
            .let { list ->
                if (!advancedMode) return@let list
                val known = list.mapTo(linkedSetOf()) { it.packageName }
                val extras = adbStatuses.values
                    .asSequence()
                    .filter { it.packageName !in known && (it.systemHidden || it.disabled) }
                    .map { status ->
                        AppListRow(
                            packageName = status.packageName,
                            label = status.packageName,
                            icon = null,
                            hidden = status.packageName in hiddenPackages,
                            canUninstall = false,
                            canOpen = false,
                            adbStatus = status,
                        )
                    }
                    .filter { showHidden || !it.hidden }
                    .toList()
                if (extras.isEmpty()) list else (list + extras).sortedBy { it.label.lowercase() }
            }
    }
    val filteredRows = remember(rows, filterText) {
        if (filterText.trim().isEmpty()) {
            rows
        } else {
            rows.filter { appListMatchesFilter(it.label, it.packageName, filterText) }
        }
    }
    // Confirm dialogs target a specific package: drop them if that row is filtered away.
    LaunchedEffect(filteredRows, pendingUninstall, pendingAdb) {
        val visible = filteredRows.mapTo(HashSet(filteredRows.size)) { it.packageName }
        val uninstallPkg = pendingUninstall?.packageName
        if (uninstallPkg != null && uninstallPkg !in visible) {
            pendingUninstall = null
        }
        val adbPkg = pendingAdb?.row?.packageName
        if (adbPkg != null && adbPkg !in visible) {
            pendingAdb = null
        }
    }

    fun refreshAdbStatuses() {
        scope.launch {
            when (val refresh = PackageAdbActions.refreshStatuses(context)) {
                is PackageAdbActions.StatusLoadOutcome.Success -> adbStatuses = refresh.statuses
                is PackageAdbActions.StatusLoadOutcome.Failed -> Unit
            }
        }
    }

    fun stopCompilePolls() {
        compilePolls.values.forEach { it.cancel() }
        compilePolls.clear()
        compiling = emptyMap()
        AppDexoptCompiler.setExternalCompileActive(false)
    }

    fun trackCompile(packageName: String, filter: String) {
        compiling = compiling + (packageName to filter)
        AppDexoptCompiler.setExternalCompileActive(true)
        compilePolls.remove(packageName)?.cancel()
        compilePolls[packageName] = scope.launch {
            val result = try {
                awaitDexoptFilter(
                    check = { PackageAdbActions.hasReachedDexoptFilter(context, packageName, filter) },
                    isSessionActive = { PackageAdbActions.isAdvancedSessionActive() },
                )
            } finally {
                compilePolls.remove(packageName)
                compiling = compiling - packageName
                if (compiling.isEmpty()) AppDexoptCompiler.setExternalCompileActive(false)
            }
            when (result) {
                DexoptWaitResult.Reached -> Toast.makeText(
                    context,
                    resources.getString(R.string.app_list_adb_toast_compile_done, packageName, filter),
                    Toast.LENGTH_LONG,
                ).show()
                DexoptWaitResult.Timeout -> Toast.makeText(
                    context,
                    resources.getString(R.string.app_list_adb_toast_compile_timeout, packageName),
                    Toast.LENGTH_LONG,
                ).show()
                DexoptWaitResult.Aborted -> return@launch
            }
            refreshAdbStatuses()
        }
    }

    fun tearDownAdvancedAndDismiss() {
        scope.launch {
            if (PackageAdbActions.isAdvancedSessionActive()) {
                PackageAdbActions.exitAdvancedSession(context)
            }
            adbStatuses = emptyMap()
            advancedMode = false
            onDismiss()
        }
    }

    LaunchedEffect(advancedMode) {
        if (advancedMode) {
            adbBusy = true
            when (val outcome = PackageAdbActions.enterAdvancedSession(context)) {
                is PackageAdbActions.StatusLoadOutcome.Success -> {
                    adbStatuses = outcome.statuses
                }
                is PackageAdbActions.StatusLoadOutcome.Failed -> {
                    val detail = LocalhostAdbReasons.forPackageAdb(
                        context,
                        outcome.reason,
                        outcome.detail,
                    )
                    if (!AdbIoErrors.shouldSuppressUserFacingFailure(
                            detail,
                            context,
                        )
                    ) {
                        Toast.makeText(
                            context,
                            resources.getString(R.string.app_list_adb_session_fail, detail),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    advancedMode = false
                    adbStatuses = emptyMap()
                }
            }
            adbBusy = false
        } else if (PackageAdbActions.isAdvancedSessionActive()) {
            stopCompilePolls()
            PackageAdbActions.exitAdvancedSession(context)
            adbStatuses = emptyMap()
        }
    }

    DisposableEffect(Unit) {
        val appContext = context.applicationContext
        onDispose {
            scheduleAppListAdvancedSessionExit(
                exit = { PackageAdbActions.exitAdvancedSession(appContext) },
            )
        }
    }

    Dialog(
        onDismissRequest = { tearDownAdvancedAndDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.tboxDialogSurfaceFill(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 3.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
            ) {
                AppAlertDialogTitle(stringResource(R.string.app_list_dialog_title))
                Spacer(modifier = Modifier.height(12.dp))
                // Same OutlinedTextField filter pattern as the widget tile-type picker.
                OutlinedTextField(
                    value = filterText,
                    onValueChange = { filterText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    textStyle = MaterialTheme.typography.tboxTitle,
                    label = {
                        Text(
                            text = stringResource(R.string.app_list_search_hint),
                            style = MaterialTheme.typography.tboxBody,
                        )
                    },
                    singleLine = true,
                    trailingIcon = {
                        if (filterText.isNotEmpty()) {
                            IconButton(
                                onClick = rememberWrappedOnClick { filterText = "" },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = stringResource(R.string.action_clear),
                                )
                            }
                        }
                    },
                )
                if (filteredRows.isEmpty()) {
                    Text(
                        text = stringResource(R.string.app_list_empty),
                        style = MaterialTheme.typography.tboxBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                        items(filteredRows, key = { it.packageName }) { row ->
                            AppListDialogRow(
                                row = row,
                                showHidden = showHidden,
                                advancedMode = advancedMode,
                                adbBusy = adbBusy,
                                compileBusy = compileBusy,
                                compilingFilter = compiling[row.packageName],
                                showStockWindowOpen = showStockWindowOpen,
                                onOpen = {
                                    launchAppFromWidget(context, row.packageName)
                                },
                                onOpenInStockWindow = {
                                    launchAppInStockWindow(context, row.packageName)
                                },
                                onToggleHidden = {
                                    settingsViewModel.setAppListPackageHidden(
                                        row.packageName,
                                        hidden = !row.hidden,
                                    )
                                },
                                onDelete = { pendingUninstall = row },
                                onRequestAdbAction = { action, label ->
                                    pendingAdb = PendingAdbAction(
                                        row = row,
                                        action = action,
                                        actionLabel = label,
                                        selfPackage = row.packageName == selfPackage,
                                        homeLauncher = homePackage != null &&
                                            row.packageName == homePackage,
                                    )
                                },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Same Material3 Button / OutlinedButton shape as «Закрыть» (not FilterChip).
                    if (showHidden) {
                        Button(onClick = { showHidden = false }) {
                            AppAlertDialogButtonLabel(stringResource(R.string.app_list_show_hidden))
                        }
                    } else {
                        OutlinedButton(onClick = { showHidden = true }) {
                            AppAlertDialogButtonLabel(stringResource(R.string.app_list_show_hidden))
                        }
                    }
                    if (advancedMode) {
                        Button(
                            onClick = { advancedMode = false },
                            enabled = !adbBusy,
                        ) {
                            AppAlertDialogButtonLabel(stringResource(R.string.app_list_advanced))
                        }
                    } else {
                        OutlinedButton(
                            onClick = { advancedMode = true },
                            enabled = !adbBusy,
                        ) {
                            AppAlertDialogButtonLabel(stringResource(R.string.app_list_advanced))
                        }
                    }
                    Button(onClick = { tearDownAdvancedAndDismiss() }) {
                        AppAlertDialogButtonLabel(stringResource(R.string.app_list_close))
                    }
                }
            }
        }
    }

    pendingUninstall?.let { row ->
        AlertDialog(
            onDismissRequest = { pendingUninstall = null },
            title = { AppAlertDialogTitle(stringResource(R.string.app_list_delete_confirm_title)) },
            text = {
                AppAlertDialogText(
                    stringResource(R.string.app_list_delete_confirm_message, row.label),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val packageName = row.packageName
                        pendingUninstall = null
                        // Keep the App List dialog open; only this confirm closes.
                        if (!requestSystemUninstall(context, packageName)) {
                            Toast.makeText(
                                context,
                                uninstallFailedToast,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.app_list_delete_confirm_yes))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingUninstall = null }) {
                    AppAlertDialogButtonLabel(stringResource(R.string.app_list_delete_confirm_no))
                }
            },
        )
    }

    pendingAdb?.let { pending ->
        val warningExtras = buildString {
            if (pending.selfPackage) {
                append("\n\n")
                append(stringResource(R.string.app_list_adb_confirm_self_warn))
            }
            if (pending.homeLauncher) {
                append("\n\n")
                append(stringResource(R.string.app_list_adb_confirm_home_warn))
            }
            if (PackageAdbActions.compileFilterFor(pending.action) != null) {
                append("\n\n")
                append(stringResource(R.string.app_list_adb_confirm_compile_warn))
            }
        }
        AlertDialog(
            onDismissRequest = { if (!adbBusy) pendingAdb = null },
            title = { AppAlertDialogTitle(stringResource(R.string.app_list_adb_confirm_title)) },
            text = {
                AppAlertDialogText(
                    stringResource(
                        R.string.app_list_adb_confirm_message,
                        pending.actionLabel,
                        pending.row.label,
                        pending.row.packageName,
                    ) + warningExtras,
                )
            },
            confirmButton = {
                Button(
                    enabled = !adbBusy,
                    onClick = {
                        val action = pending.action
                        val pkg = pending.row.packageName
                        pendingAdb = null
                        scope.launch {
                            adbBusy = true
                            val outcome = PackageAdbActions.runAction(context, action, pkg)
                            when (outcome) {
                                is PackageAdbActions.Outcome.Success -> {
                                    val compileFilter = PackageAdbActions.compileFilterFor(action)
                                    if (compileFilter != null) {
                                        Toast.makeText(
                                            context,
                                            resources.getString(
                                                R.string.app_list_adb_toast_compile_started,
                                                pkg,
                                                compileFilter,
                                            ),
                                            Toast.LENGTH_LONG,
                                        ).show()
                                        trackCompile(pkg, compileFilter)
                                    } else {
                                        val toastRes = if (action == PackageAdbActions.Action.ForceStop) {
                                            R.string.app_list_adb_toast_ok_force_stop
                                        } else {
                                            R.string.app_list_adb_toast_ok
                                        }
                                        val detail = outcome.detail.ifBlank { pkg }
                                        Toast.makeText(
                                            context,
                                            resources.getString(toastRes, detail),
                                            Toast.LENGTH_LONG,
                                        ).show()
                                        when (
                                            val refresh = PackageAdbActions.refreshStatuses(context)
                                        ) {
                                            is PackageAdbActions.StatusLoadOutcome.Success -> {
                                                adbStatuses = refresh.statuses
                                            }
                                            is PackageAdbActions.StatusLoadOutcome.Failed -> Unit
                                        }
                                    }
                                }
                                is PackageAdbActions.Outcome.Failed -> {
                                    val detail = LocalhostAdbReasons.forPackageAdb(
                                        context,
                                        outcome.reason,
                                        outcome.detail,
                                    )
                                    if (!AdbIoErrors.shouldSuppressUserFacingFailure(
                                            detail,
                                            context,
                                        )
                                    ) {
                                        Toast.makeText(
                                            context,
                                            resources.getString(R.string.app_list_adb_toast_fail, detail),
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                            }
                            adbBusy = false
                        }
                    },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.app_list_adb_confirm_yes))
                }
            },
            dismissButton = {
                OutlinedButton(
                    enabled = !adbBusy,
                    onClick = { pendingAdb = null },
                ) {
                    AppAlertDialogButtonLabel(stringResource(R.string.app_list_adb_confirm_no))
                }
            },
        )
    }
}

@Composable
private fun AppListDialogRow(
    row: AppListRow,
    showHidden: Boolean,
    advancedMode: Boolean,
    adbBusy: Boolean,
    compileBusy: Boolean,
    compilingFilter: String?,
    showStockWindowOpen: Boolean,
    onOpen: () -> Unit,
    onOpenInStockWindow: () -> Unit,
    onToggleHidden: () -> Unit,
    onDelete: () -> Unit,
    onRequestAdbAction: (PackageAdbActions.Action, String) -> Unit,
) {
    val statusLine = formatAppListAdbStatusLine(
        status = row.adbStatus,
        hiddenLabel = stringResource(R.string.app_list_status_hidden),
        disabledLabel = stringResource(R.string.app_list_status_disabled),
        runningLabel = stringResource(R.string.app_list_status_running),
        fromApkLabel = stringResource(R.string.app_list_status_dexopt_from_apk),
        compilingLabel = compilingFilter?.let {
            stringResource(R.string.app_list_status_compiling, it)
        },
        apkSizeLabel = row.apkBytes?.let {
            stringResource(R.string.app_list_status_apk_size, bytesToMb(it))
        },
    )
    val speedAllowed = canCompileSpeed(row.apkBytes)
    val compileSpeedLabel = stringResource(R.string.app_list_adb_compile_speed)
    val compileSpeedMenuLabel = if (speedAllowed) {
        compileSpeedLabel
    } else {
        stringResource(
            R.string.app_list_adb_compile_speed_too_big,
            bytesToMb(AppDexoptCodec.SPEED_MAX_APK_BYTES),
        )
    }
    val compileProfileLabel = stringResource(R.string.app_list_adb_compile_speed_profile)
    val compileVerifyLabel = stringResource(R.string.app_list_adb_compile_verify)
    var menuExpanded by remember { mutableStateOf(false) }
    val hideAction = adbToggleAction(hideOrUnhide = true, status = row.adbStatus)
    val disableAction = adbToggleAction(hideOrUnhide = false, status = row.adbStatus)
    val hideLabel = stringResource(adbActionLabelRes(hideAction, row.adbStatus))
    val disableLabel = stringResource(adbActionLabelRes(disableAction, row.adbStatus))
    val forceStopLabel = stringResource(R.string.app_list_adb_force_stop)

    val openLabel = stringResource(R.string.app_list_action_open)
    val openInWindowLabel = stringResource(R.string.app_list_action_open_in_window)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Icon + label: same action as «Открыть» (ordinary fullscreen launch).
        // Hide / Delete / ADB actions stay on their own buttons and do not launch.
        Row(
            modifier = Modifier
                .weight(1f)
                .clickableWithSound(
                    enabled = row.canOpen,
                    onClickLabel = openLabel,
                    role = Role.Button,
                    onClick = onOpen,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (row.icon != null) {
                Image(
                    bitmap = row.icon,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Spacer(modifier = Modifier.size(40.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.label,
                    style = MaterialTheme.typography.tboxTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = row.packageName,
                    style = MaterialTheme.typography.tboxCaption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (advancedMode && statusLine != null) {
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.tboxCaption,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        OutlinedButton(
            onClick = onOpen,
            enabled = row.canOpen,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = openLabel,
                style = MaterialTheme.typography.tboxButton,
            )
        }
        if (showStockWindowOpen) {
            OutlinedButton(
                onClick = onOpenInStockWindow,
                enabled = row.canOpen,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = openInWindowLabel,
                    style = MaterialTheme.typography.tboxButton,
                )
            }
        }
        OutlinedButton(
            onClick = onToggleHidden,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = stringResource(
                    if (showHidden && row.hidden) {
                        R.string.app_list_action_show
                    } else {
                        R.string.app_list_action_hide
                    },
                ),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        OutlinedButton(
            onClick = onDelete,
            enabled = row.canUninstall,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = stringResource(R.string.app_list_action_delete),
                style = MaterialTheme.typography.tboxButton,
            )
        }
        if (advancedMode) {
            Box {
                OutlinedButton(
                    onClick = { menuExpanded = true },
                    enabled = !adbBusy,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.app_list_advanced_actions),
                        style = MaterialTheme.typography.tboxButton,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = hideLabel,
                                style = MaterialTheme.typography.tboxBody,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRequestAdbAction(hideAction, hideLabel)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = disableLabel,
                                style = MaterialTheme.typography.tboxBody,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRequestAdbAction(disableAction, disableLabel)
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = forceStopLabel,
                                style = MaterialTheme.typography.tboxBody,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRequestAdbAction(
                                PackageAdbActions.Action.ForceStop,
                                forceStopLabel,
                            )
                        },
                    )
                    listOf(
                        Triple(PackageAdbActions.Action.CompileSpeed, compileSpeedMenuLabel, speedAllowed),
                        Triple(PackageAdbActions.Action.CompileSpeedProfile, compileProfileLabel, true),
                        Triple(PackageAdbActions.Action.CompileVerify, compileVerifyLabel, true),
                    ).forEach { (action, label, allowed) ->
                        DropdownMenuItem(
                            enabled = allowed && !compileBusy,
                            text = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.tboxBody,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRequestAdbAction(action, label)
                            },
                        )
                    }
                }
            }
        }
    }
}
