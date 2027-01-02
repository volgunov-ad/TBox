package vad.dashing.winpatch

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import vad.dashing.winpatch.WinPatchCodec.FileState
import vad.dashing.winpatch.WinPatchCodec.StockVariant
import vad.dashing.winpatch.WinPatchCodec.Target
import vad.dashing.winpatch.device.RootShell
import vad.dashing.winpatch.overlay.FloatingToggleService
import vad.dashing.winpatch.overlay.OverlayPrefs
import vad.dashing.winpatch.overlay.WinPatchGrants

enum class WinPatchAction { Refresh, Reboot }

enum class WinPatchBannerKind { Info, Warning, Success, Error }

data class WinPatchBanner(val text: String, val kind: WinPatchBannerKind)

/** Per-target (Android Auto / CarPlay) status card; install and restore are independent. */
data class WinPatchTargetPanel(
    val id: String,
    val title: String,
    val patchLabel: String,
    val status: String,
    val backup: String,
    val kind: WinPatchBannerKind,
    val canApply: Boolean,
    val canRestore: Boolean,
)

data class WinPatchState(
    val facts: List<Pair<String, String>> = emptyList(),
    val targets: List<WinPatchTargetPanel> = emptyList(),
    val actions: Set<WinPatchAction> = emptySet(),
    val layout: WinPatchCodec.Layout = WinPatchCodec.Layout.Window,
    val layoutReady: Boolean = false,
    val aaPatched: Boolean = false,
    val floatingButtonEnabled: Boolean = false,
    val floatingServiceRunning: Boolean = false,
    val busy: Boolean = false,
    val banner: WinPatchBanner? = null,
)

class WinPatchViewModel(app: Application) : AndroidViewModel(app) {
    private val keysDir = File(app.filesDir, "adb")
    private val _state = MutableStateFlow(WinPatchState())
    val state: StateFlow<WinPatchState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            FloatingToggleService.isRunning.collect { running ->
                _state.update { it.copy(floatingServiceRunning = running) }
            }
        }
        syncOverlayState()
        refresh()
    }

    fun syncOverlayState() {
        val app = getApplication<Application>()
        _state.update {
            it.copy(
                floatingButtonEnabled = OverlayPrefs.isEnabled(app),
                floatingServiceRunning = FloatingToggleService.isRunning.value,
            )
        }
    }

    fun refresh() = launch { inspect() }

    fun apply(targetId: String) = launch { runInstall(targetOrThrow(targetId)) }

    fun restore(targetId: String) = launch { runRestore(targetOrThrow(targetId)) }

    private fun targetOrThrow(id: String): Target =
        WinPatchCodec.targetById(id) ?: throw IOException("неизвестная цель $id")

    fun reboot() = launch { runReboot() }

    fun setLayout(layout: WinPatchCodec.Layout) {
        val current = _state.value
        if (current.busy || !current.layoutReady) return
        launch { writeLayout(layout) }
    }

    fun toggleFloatingButton() {
        val app = getApplication<Application>()
        val current = _state.value
        if (current.busy || !current.aaPatched) return
        if (OverlayPrefs.isEnabled(app) || FloatingToggleService.isRunning.value) {
            val wasRunning = FloatingToggleService.isRunning.value
            OverlayPrefs.setEnabled(app, false)
            FloatingToggleService.stop(app)
            if (!wasRunning) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        openShell().use { shell -> WinPatchGrants.applyDisable(shell, app.packageName) }
                    }
                }
            }
            _state.update {
                it.copy(
                    floatingButtonEnabled = false,
                    floatingServiceRunning = false,
                    banner = WinPatchBanner("Плавающая кнопка поверх Android Auto выключена.", WinPatchBannerKind.Info),
                )
            }
        } else {
            launch { enableFloatingButton() }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        if (job?.isActive == true) return
        job = viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, actions = emptySet()) }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val text = e.message ?: e.javaClass.simpleName
                _state.update { s ->
                    s.copy(
                        banner = WinPatchBanner(text, WinPatchBannerKind.Error),
                        actions = setOf(WinPatchAction.Refresh),
                        targets = s.targets.map { it.copy(canApply = false, canRestore = false) },
                    )
                }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    private fun openShell(): RootShell = RootShell.open(keysDir, "winpatch@${Build.MODEL}")

    private fun md5Of(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun stageDir(): File = getApplication<Application>().getExternalFilesDir(null)
        ?: throw IOException("внешняя память недоступна — некуда распаковать APK")

    private fun stageSingleAsset(assetPath: String, expectedMd5: String): String {
        val app = getApplication<Application>()
        val out = File(stageDir(), assetPath.replace('/', '_'))
        val staged = out.isFile && runCatching { md5Of(out) }.getOrNull()?.equals(expectedMd5, ignoreCase = true) == true
        if (!staged) {
            out.outputStream().use { os -> app.assets.open(assetPath).use { it.copyTo(os) } }
        }
        val actual = md5Of(out)
        if (!actual.equals(expectedMd5, ignoreCase = true)) {
            throw IOException("APK $assetPath: MD5 не совпал ($actual != $expectedMd5)")
        }
        return out.absolutePath
    }

    /** Copies the bundled patched APKs to the app external files dir (root-readable via sdcardfs) and verifies MD5. */
    private fun stageAssets(targets: List<Target>): Map<Target, String> =
        targets.associateWith { stageSingleAsset(it.assetName, it.patchedMd5) }

    private fun stageStockAsset(variant: StockVariant): String =
        stageSingleAsset(variant.assetPath, variant.md5)

    private data class TargetInfo(
        val target: Target,
        val system: FileState,
        val systemMd5: String?,
        val stockVariant: StockVariant,
        val backupOk: Boolean,
        val legacyOk: Boolean,
    )

    private fun resolveStockVariant(target: Target, systemMd5: String?, backupMd5: String?, incremental: String): StockVariant {
        target.stockVariantByMd5(systemMd5)?.let { return it }
        target.stockVariantByMd5(backupMd5)?.let { return it }
        return target.stockVariantForIncremental(incremental)
    }

    private fun inspect() {
        val paths = WinPatchCodec.TARGETS.flatMap { listOf(it.systemPath, it.backupPath, it.legacyBackupPath) }
        val (md5Output, incremental, layoutRaw) = openShell().use { shell ->
            val md5s = shell.rootText(paths.joinToString(" ") { "md5sum $it" } + " 2>/dev/null; true")
            val inc = shell.rootText("getprop ro.build.version.incremental").trim()
            val layout = shell.rootText("settings get global ${WinPatchCodec.LAYOUT_SETTING}")
            Triple(md5s, inc, layout)
        }
        val layout = WinPatchCodec.parseLayout(layoutRaw)
        val md5s = WinPatchCodec.parseMd5Map(md5Output)
        val infos = WinPatchCodec.TARGETS.map { t ->
            val sysMd5 = md5s[t.systemPath]
            val bakMd5 = md5s[t.backupPath]
            val legMd5 = md5s[t.legacyBackupPath]
            val stockVar = resolveStockVariant(t, sysMd5, bakMd5 ?: legMd5, incremental)
            TargetInfo(
                target = t,
                system = WinPatchCodec.fileState(sysMd5, t),
                systemMd5 = sysMd5,
                stockVariant = stockVar,
                backupOk = t.stockVariantByMd5(bakMd5) != null,
                legacyOk = t.stockVariantByMd5(legMd5) != null,
            )
        }
        val layoutReady = infos.any { it.target == WinPatchCodec.CAR_PLAY && it.system == FileState.Patched }
        val aaPatched = infos.any {
            it.target == WinPatchCodec.ANDROID_AUTO &&
                (it.system == FileState.Patched || it.system == FileState.LegacyPatched)
        }
        val app = getApplication<Application>()
        val overlayEnabled = OverlayPrefs.isEnabled(app)
        if (aaPatched && overlayEnabled && !FloatingToggleService.isRunning.value) {
            FloatingToggleService.start(app)
        }
        val facts = listOf(
            "Прошивка ГУ" to WinPatchCodec.firmwareNameForIncremental(incremental),
            "Режим запуска" to if (layout == WinPatchCodec.Layout.Bars) "почти весь экран" else "окно лаунчера",
            "Поток CarPlay" to if (layout == WinPatchCodec.Layout.Bars) {
                "1920×864, область между барами"
            } else {
                "1920×1080, в окне с полосами"
            },
            "Резервные копии стока" to "вшиты в приложение для V00.03.07, 03.16, 05.09 и 07.12",
        )
        val byTarget = infos.associateBy { it.target }
        val panels = infos.mapNotNull { info ->
            when (info.target) {
                WinPatchCodec.CAR_PLAY_SERVICE -> null
                WinPatchCodec.CAR_PLAY -> combinedCarPlay(
                    info,
                    byTarget.getValue(WinPatchCodec.CAR_PLAY_SERVICE),
                )
                else -> panelOf(info)
            }
        }
        val missing = infos.filter { it.system == FileState.Missing }
        val anyPatched = infos.any { it.system == FileState.Patched || it.system == FileState.LegacyPatched }
        val banner = if (missing.isNotEmpty()) {
            WinPatchBanner(
                "На ГУ не найдены файлы ${missing.joinToString { it.target.systemPath }} — " +
                    "это должен быть ГУ A10 (Adayo/VHAL) со штатными AndroidAuto и CarPlayView.",
                WinPatchBannerKind.Error,
            )
        } else {
            WinPatchBanner(
                "Android Auto (${WinPatchCodec.ANDROID_AUTO.patchLabel}, база V00.07.12 + режим парковки P) и CarPlay " +
                    "(${WinPatchCodec.CAR_PLAY.patchLabel}) ставятся и откатываются отдельно: " +
                    "запись в /system со снятием защиты eMMC, очистка dalvik-cache и перезапуск процесса. " +
                    "Один патч открывает приложения либо в окне лаунчера, либо почти на весь экран между барами. " +
                    "Кнопка режима включается после актуального патча CarPlay и тогда записывает размер потока в CarPlayManagerConfig.json. " +
                    "Эталонные стоковые APK для всех версий прошивки вшиты в приложение." +
                    if (anyPatched) " Если режим не подхватился после установки — перезагрузите ГУ." else "",
                WinPatchBannerKind.Info,
            )
        }
        val actions = buildSet {
            if (anyPatched) add(WinPatchAction.Reboot)
            add(WinPatchAction.Refresh)
        }
        _state.update {
            it.copy(
                facts = facts,
                targets = panels,
                banner = banner,
                actions = actions,
                layout = layout,
                layoutReady = layoutReady,
                aaPatched = aaPatched,
                floatingButtonEnabled = overlayEnabled,
                floatingServiceRunning = FloatingToggleService.isRunning.value,
            )
        }
    }

    private fun writeLayout(layout: WinPatchCodec.Layout) {
        val script = WinPatchCodec.carPlayLayoutScript(layout)
        val result = openShell().use { shell ->
            if (shell.rootText("id -u").trim() != "0") throw IOException("su не дал root")
            shell.rootText("mkdir -p ${WinPatchCodec.WORK_DIR} && chmod 700 ${WinPatchCodec.WORK_DIR}")
            shell.writeFile(WinPatchCodec.LAYOUT_SCRIPT, script.toByteArray(Charsets.UTF_8))
            shell.root("sh ${WinPatchCodec.LAYOUT_SCRIPT}")
        }
        val output = "${result.stdout}\n${result.stderr}"
        val failed = output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith(WinPatchCodec.ERR_MARKER) }
        if (failed != null) {
            throw IOException(layoutError(failed.removePrefix(WinPatchCodec.ERR_MARKER).trim()))
        }
        if (WinPatchCodec.LAYOUT_MARKER !in result.stdout || WinPatchCodec.parseLayout(result.stdout) != layout) {
            throw IOException("настройка не сохранилась")
        }
        OverlayPrefs.setDefaultLayout(getApplication(), layout)
        FloatingToggleService.onDefaultLayoutChanged(layout)
        inspect()
        val text = if (layout == WinPatchCodec.Layout.Bars) {
            "Сохранён режим «почти весь экран». CarPlay отдаст 1920×864 и заполнит область между барами. " +
                "Выньте и вставьте кабель iPhone. Android Auto откройте заново."
        } else {
            "Сохранён режим «окно лаунчера». CarPlay снова 1920×1080, в окне будут полосы сверху и снизу. " +
                "Выньте и вставьте кабель iPhone. Android Auto откройте заново."
        }
        _state.update { it.copy(banner = WinPatchBanner(text, WinPatchBannerKind.Success)) }
    }

    private fun layoutError(code: String): String = when (code) {
        "nocpbackup", "badcpbackup" ->
            "Нет сохранённого штатного CarPlayManagerConfig.json 1920×1080. Режим не переключён."
        "wpoff", "remount" -> "Не удалось снять защиту записи eMMC ($code)."
        "set", "get" -> "Настройка режима не сохранилась ($code)."
        else -> "Смена режима CarPlay не записалась ($code)."
    }

    private fun panelOf(info: TargetInfo): WinPatchTargetPanel {
        val t = info.target
        val vLabel = info.stockVariant.firmwareLabel
        val backup = when {
            info.backupOk -> "в ${WinPatchCodec.WORK_DIR} + встроенный сток ($vLabel)"
            info.legacyOk -> "в /data/local/tmp + встроенный сток ($vLabel)"
            else -> "встроенный в приложение сток ($vLabel)"
        }
        val base = WinPatchTargetPanel(
            id = t.id,
            title = t.title,
            patchLabel = t.patchLabel,
            status = "",
            backup = backup,
            kind = WinPatchBannerKind.Info,
            canApply = false,
            canRestore = false,
        )
        return when (info.system) {
            FileState.Stock -> {
                val matched = t.stockVariantByMd5(info.systemMd5)
                base.copy(
                    status = "штатный APK (${matched?.firmwareLabel ?: vLabel})",
                    canApply = true,
                )
            }
            FileState.Patched -> base.copy(
                status = "патч ${t.patchLabel} установлен (актуальный)",
                kind = WinPatchBannerKind.Success,
                canRestore = true,
            )
            FileState.LegacyPatched -> {
                val oldRev = t.legacyPatchedMd5s[info.systemMd5?.lowercase()] ?: "предыдущая версия"
                base.copy(
                    status = "установлен старый патч ($oldRev) — рекомендуется обновить до ${t.patchLabel}",
                    kind = WinPatchBannerKind.Warning,
                    canApply = true,
                    canRestore = true,
                )
            }
            FileState.Unknown -> base.copy(
                status = "нестандартный APK (${info.systemMd5?.take(8)}…) — можно заменить на ${t.patchLabel} или вернуть сток",
                kind = WinPatchBannerKind.Warning,
                canApply = true,
                canRestore = true,
            )
            FileState.Missing -> base.copy(status = "нет файла ${t.systemPath}", kind = WinPatchBannerKind.Error)
        }
    }

    /** One card: the window APK and the session service are installed and restored together. */
    private fun combinedCarPlay(view: TargetInfo, service: TargetInfo): WinPatchTargetPanel {
        val viewPanel = panelOf(view)
        val servicePanel = panelOf(service)
        val missing = view.system == FileState.Missing || service.system == FileState.Missing
        val bothCurrent = view.system == FileState.Patched && service.system == FileState.Patched
        val kind = when {
            missing -> WinPatchBannerKind.Error
            bothCurrent -> WinPatchBannerKind.Success
            viewPanel.kind == WinPatchBannerKind.Warning || servicePanel.kind == WinPatchBannerKind.Warning ->
                WinPatchBannerKind.Warning
            else -> viewPanel.kind
        }
        return viewPanel.copy(
            status = "окно: ${viewPanel.status}; сервис: ${servicePanel.status}",
            backup = "окно: ${viewPanel.backup}; сервис: ${servicePanel.backup}",
            kind = kind,
            canApply = !missing && !bothCurrent,
            canRestore = !missing && (viewPanel.canRestore || servicePanel.canRestore),
        )
    }

    private fun withSession(target: Target): List<Target> =
        if (target == WinPatchCodec.CAR_PLAY) {
            listOf(WinPatchCodec.CAR_PLAY, WinPatchCodec.CAR_PLAY_SERVICE)
        } else {
            listOf(target)
        }

    private fun normalizedSettingValue(raw: String?): String? =
        raw?.lineSequence()?.map { it.trim() }?.lastOrNull { it.isNotEmpty() }?.lowercase()
            ?.takeIf { it != "null" }

    private fun enableFloatingButton() {
        val app = getApplication<Application>()
        val defaultLayout = OverlayPrefs.defaultLayout(app)
        openShell().use { shell ->
            if (shell.rootText("id -u").trim() != "0") throw IOException("su не дал root")
            WinPatchGrants.applyEnable(shell, app.packageName)
            val currentRaw = normalizedSettingValue(
                shell.rootText("settings get global ${WinPatchCodec.LAYOUT_SETTING}"),
            )
            if (currentRaw == null) {
                shell.rootText(WinPatchCodec.setLayoutCommand(defaultLayout))
            }
        }
        OverlayPrefs.setEnabled(app, true)
        FloatingToggleService.start(app)
        inspect()
        _state.update {
            it.copy(
                banner = WinPatchBanner(
                    "Плавающая кнопка включена. Она рисуется поверх баров и появляется над Android Auto. " +
                        "Режим переключается между окном лаунчера и почти всем экраном, без записи в /system.",
                    WinPatchBannerKind.Success,
                ),
            )
        }
    }

    private suspend fun runInstall(target: Target) {
        val app = getApplication<Application>()
        val targets = withSession(target)
        val stages = stageAssets(targets)
        openShell().use { shell ->
            if (shell.rootText("id -u").trim() != "0") throw IOException("su не дал root")
            val inc = shell.rootText("getprop ro.build.version.incremental").trim()
            val md5Paths = targets.flatMap { listOf(it.systemPath, it.backupPath, it.legacyBackupPath) }.distinct()
            val sysMd5Out = shell.rootText(md5Paths.joinToString(" ") { "md5sum $it" } + " 2>/dev/null; true")
            val md5s = WinPatchCodec.parseMd5Map(sysMd5Out)
            val stockStages = mutableMapOf<Target, String>()
            val stockMd5ByTarget = mutableMapOf<Target, String>()
            for (item in targets) {
                val stockVar = resolveStockVariant(
                    item,
                    md5s[item.systemPath],
                    md5s[item.backupPath] ?: md5s[item.legacyBackupPath],
                    inc,
                )
                stockStages[item] = stageStockAsset(stockVar)
                stockMd5ByTarget[item] = stockVar.md5
            }
            val cpState = WinPatchCodec.fileState(md5s[WinPatchCodec.CAR_PLAY.systemPath], WinPatchCodec.CAR_PLAY)
            val cpAlreadyPatched = cpState == FileState.Patched || cpState == FileState.LegacyPatched
            val normalizedCurrentLayout = normalizedSettingValue(
                shell.rootText("settings get global ${WinPatchCodec.LAYOUT_SETTING}"),
            )
            val defaultLayout = OverlayPrefs.defaultLayoutOrNull(app)
                ?: normalizedCurrentLayout?.let { WinPatchCodec.parseLayout(it) }
                ?: if (cpAlreadyPatched) WinPatchCodec.Layout.Window else WinPatchCodec.Layout.Bars
            shell.rootText("mkdir -p ${WinPatchCodec.WORK_DIR} && chmod 700 ${WinPatchCodec.WORK_DIR}")
            val script = WinPatchCodec.applyScript(
                stages = stages,
                stockStages = stockStages,
                stockMd5ByTarget = stockMd5ByTarget,
                aaDefaultLayout = defaultLayout,
            )
            shell.writeFile(WinPatchCodec.APPLY_SCRIPT, script.toByteArray(Charsets.UTF_8))
            val output = shell.root("sh ${WinPatchCodec.APPLY_SCRIPT}")
            when (val outcome = WinPatchCodec.parseOutcome("${output.stdout}\n${output.stderr}")) {
                is WinPatchCodec.Outcome.Failed -> throw IOException("скрипт: ${outcome.code}")
                else -> Unit
            }
            if (target == WinPatchCodec.ANDROID_AUTO) {
                if (OverlayPrefs.defaultLayoutOrNull(app) == null) {
                    OverlayPrefs.setDefaultLayout(app, defaultLayout)
                }
                WinPatchGrants.applyEnable(shell, app.packageName)
                OverlayPrefs.setEnabled(app, true)
                FloatingToggleService.start(app)
            }
        }
        inspect()
        _state.update {
            it.copy(
                banner = WinPatchBanner(
                    if (target == WinPatchCodec.CAR_PLAY) {
                        "Патч CarPlay установлен: окно и сервис сессии. Если режим не подхватился — перезагрузите ГУ."
                    } else {
                        "Патч ${target.patchLabel} для ${target.title} установлен. Если режим не подхватился — перезагрузите ГУ."
                    },
                    WinPatchBannerKind.Success,
                ),
            )
        }
    }

    private suspend fun runRestore(target: Target) {
        val app = getApplication<Application>()
        val dropFloatingGrants = target == WinPatchCodec.ANDROID_AUTO
        if (dropFloatingGrants) {
            OverlayPrefs.setEnabled(app, false)
            FloatingToggleService.stop(app)
        }
        val targets = withSession(target)
        openShell().use { shell ->
            if (shell.rootText("id -u").trim() != "0") throw IOException("su не дал root")
            if (dropFloatingGrants) {
                runCatching { WinPatchGrants.applyDisable(shell, app.packageName) }
            }
            val inc = shell.rootText("getprop ro.build.version.incremental").trim()
            val md5Paths = targets.flatMap { listOf(it.systemPath, it.backupPath, it.legacyBackupPath) }.distinct()
            val sysMd5Out = shell.rootText(md5Paths.joinToString(" ") { "md5sum $it" } + " 2>/dev/null; true")
            val md5s = WinPatchCodec.parseMd5Map(sysMd5Out)
            val stockStages = mutableMapOf<Target, String>()
            val stockMd5ByTarget = mutableMapOf<Target, String>()
            for (item in targets) {
                val stockVar = resolveStockVariant(
                    item,
                    md5s[item.systemPath],
                    md5s[item.backupPath] ?: md5s[item.legacyBackupPath],
                    inc,
                )
                stockStages[item] = stageStockAsset(stockVar)
                stockMd5ByTarget[item] = stockVar.md5
            }
            shell.rootText("mkdir -p ${WinPatchCodec.WORK_DIR} && chmod 700 ${WinPatchCodec.WORK_DIR}")
            val script = WinPatchCodec.restoreScript(
                targets = targets,
                stockStages = stockStages,
                stockMd5ByTarget = stockMd5ByTarget,
            )
            shell.writeFile(WinPatchCodec.RESTORE_SCRIPT, script.toByteArray(Charsets.UTF_8))
            val output = shell.root("sh ${WinPatchCodec.RESTORE_SCRIPT}")
            when (val outcome = WinPatchCodec.parseOutcome("${output.stdout}\n${output.stderr}")) {
                is WinPatchCodec.Outcome.Failed -> throw IOException("скрипт: ${outcome.code}")
                else -> Unit
            }
        }
        inspect()
        _state.update {
            it.copy(
                banner = WinPatchBanner(
                    if (target == WinPatchCodec.CAR_PLAY) {
                        "Штатные окно CarPlay и сервис сессии возвращены в /system."
                    } else {
                        "Штатный ${target.title} возвращён в /system."
                    },
                    WinPatchBannerKind.Success,
                ),
            )
        }
    }

    private fun runReboot() {
        openShell().use { shell -> runCatching { shell.root("sync; reboot") } }
        _state.update {
            it.copy(banner = WinPatchBanner("Перезагрузка ГУ отправлена — поднимется примерно через минуту.", WinPatchBannerKind.Info))
        }
    }
}
