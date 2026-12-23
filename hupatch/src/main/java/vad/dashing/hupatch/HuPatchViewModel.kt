package vad.dashing.hupatch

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
import vad.dashing.hupatch.HuPatchCodec.Part
import vad.dashing.hupatch.device.RootShell

data class HuPatchState(
    val facts: List<Pair<String, String>> = emptyList(),
    val busy: Boolean = false,
    val banner: String? = null,
    val canApply: Boolean = false,
    val canRestore: Boolean = false,
    /** What the rollback button will do, or why it is off. */
    val restoreHint: String = "Кнопка неактивна: файлы на ГУ ещё не прочитаны.",
    val perfOn: Boolean = false,
    val wheel: Boolean = true,
    val front: Boolean = true,
    val rear: Boolean = true,
    val volt: Boolean = true,
    val duck: Boolean = false,
    val duckPct: Int = 15,
    val appsWindow: Boolean = true,
)

class HuPatchViewModel(app: Application) : AndroidViewModel(app) {
    private val keysDir = File(app.filesDir, "adb")
    private val _state = MutableStateFlow(HuPatchState())
    val state: StateFlow<HuPatchState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        refresh()
    }

    fun refresh() = launch { inspect() }

    fun applyPatches() = launch { apply() }

    fun restoreStock() = launch { restore() }

    fun setPerf(on: Boolean) = launch {
        openShell().use { shell ->
            val script = if (on) HuPatchCodec.perfOnScript() else HuPatchCodec.perfOffScript()
            shell.rootText("mkdir -p ${HuPatchCodec.WORK_DIR}")
            shell.writeFile(HuPatchCodec.PERF_SCRIPT, script.toByteArray())
            val out = shell.rootText("sh ${HuPatchCodec.PERF_SCRIPT}")
            val marker = if (on) HuPatchCodec.PERF_ON_MARKER else HuPatchCodec.PERF_OFF_MARKER
            if (!HuPatchCodec.parseMarker(out, marker)) throw IOException("ускорение не переключилось")
        }
        inspect()
    }

    fun setFlag(key: String, on: Boolean) = launch {
        openShell().use { shell ->
            shell.rootText("settings put global $key ${if (on) 1 else 0}")
        }
        inspect()
    }

    fun setDuckPct(pct: Int) = launch {
        val value = pct.coerceIn(5, 100)
        openShell().use { shell ->
            shell.rootText("settings put global ${HuPatchCodec.DUCK_PCT_SETTING} $value")
        }
        inspect()
    }

    private fun inspect() {
        val app = getApplication<Application>()
        openShell().use { shell ->
            val incremental = shell.rootText("getprop ro.build.version.incremental").trim()
            val firmware = HuPatchCodec.firmwareFor(incremental)
            val installed = installedMd5(shell)
            val launcher = installed.getValue(Part.Launcher)
            val systemUi = installed.getValue(Part.SystemUi)
            val perf = shell.rootText("settings get global ${HuPatchCodec.PERF_SETTING}").trim()
            fun flag(key: String) = shell.rootText("settings get global $key").trim() != "0"
            val duckOn = shell.rootText("settings get global ${HuPatchCodec.DUCK_SETTING}").trim() == "1"
            val duckPct = shell.rootText("settings get global ${HuPatchCodec.DUCK_PCT_SETTING}")
                .trim().toIntOrNull()?.coerceIn(5, 100) ?: 15
            val packDir = firmware?.let { findPack(shell, it) }
            val patched = firmware != null &&
                launcher.equals(firmware.launcherPatchedMd5, true) &&
                systemUi.equals(firmware.systemUiPatchedMd5, true)
            val stock = firmware?.let { findStock(shell, it) }.orEmpty()
            val plan = firmware?.let { HuPatchCodec.restorePlan(it, installed, stock) }.orEmpty()
            _state.update {
                it.copy(
                    facts = listOf(
                        "Прошивка" to (firmware?.label ?: incremental),
                        "Лаунчер" to fileLabel(launcher, firmware?.launcherStockMd5, firmware?.launcherPatchedMd5),
                        "Верхний бар" to fileLabel(systemUi, firmware?.systemUiStockMd5, firmware?.systemUiPatchedMd5),
                        "Пакет патчей" to (packDir ?: "не найден"),
                    ) + firmware?.let { fw ->
                        Part.entries.map { part ->
                            "Копия для отката, ${part.title}" to
                                HuPatchCodec.copyLabel(fw, part, installed.getValue(part), stock[part])
                        }
                    }.orEmpty(),
                    canApply = firmware != null && firmware.launcherPatchedMd5.isNotEmpty() && !patched && packDir != null,
                    canRestore = plan.values.any { it != null },
                    restoreHint = HuPatchCodec.restoreHint(firmware, plan),
                    perfOn = perf == "on",
                    wheel = flag(HuPatchCodec.WHEEL_SETTING),
                    front = flag(HuPatchCodec.FRONT_SETTING),
                    rear = flag(HuPatchCodec.REAR_SETTING),
                    volt = flag(HuPatchCodec.VOLT_SETTING),
                    duck = duckOn,
                    duckPct = duckPct,
                    appsWindow = flag(HuPatchCodec.WINDOW_SETTING),
                    banner = when {
                        firmware == null ->
                            "Эта прошивка не из набора V00.03.07, 03.16, 05.09, 07.12."
                        packDir == null && !patched ->
                            "Скопируйте на ГУ папку ${HuPatchCodec.packDirName(firmware)} в /sdcard/hupatch, Загрузки или /sdcard/Download/hupatch."
                        else -> null
                    },
                )
            }
        }
    }

    private fun apply() {
        val firmware = currentFirmware()
        val pack = requirePack(firmware)
        val launcher = stagePackFile(pack, "launcher.apk", firmware.launcherPatchedMd5)
        val systemUi = stagePackFile(pack, "systemui.apk", firmware.systemUiPatchedMd5)
        val plan = restorePlan(firmware)
        val missing = plan.filterValues { it == null }.keys
        if (missing.isNotEmpty()) {
            throw IOException("Патчи не записаны, иначе их нельзя будет откатить. ${HuPatchCodec.stockRequest(firmware, missing)} и повторите.")
        }
        runScript(HuPatchCodec.applyScript(firmware, launcher, systemUi, plan), HuPatchCodec.APPLIED_MARKER)
        _state.update { it.copy(banner = "Патчи записаны. Перезагрузите ГУ.") }
    }

    private fun restore() {
        val firmware = currentFirmware()
        val copies = restorePlan(firmware).entries.mapNotNull { (part, path) -> path?.let { part to it } }.toMap()
        if (copies.isEmpty()) {
            inspect()
            throw IOException("Откат не выполнен, файлы в /system не менялись.")
        }
        runScript(HuPatchCodec.restoreScript(firmware, copies), HuPatchCodec.RESTORED_MARKER)
        _state.update { it.copy(banner = "Возвращены штатные файлы: ${HuPatchCodec.names(copies.keys)}. Перезагрузите ГУ.") }
    }

    private fun currentFirmware(): HuPatchCodec.Firmware {
        openShell().use { shell ->
            val incremental = shell.rootText("getprop ro.build.version.incremental").trim()
            return HuPatchCodec.firmwareFor(incremental) ?: throw IOException("неизвестная прошивка $incremental")
        }
    }

    /** Re-reads the files even after a failure: the script may have replaced one of the two. */
    private fun runScript(script: String, marker: String) {
        try {
            openShell().use { shell ->
                if (shell.rootText("id -u").trim() != "0") throw IOException("su не дал root")
                shell.rootText("mkdir -p ${HuPatchCodec.WORK_DIR}")
                val path = if (marker == HuPatchCodec.APPLIED_MARKER) HuPatchCodec.APPLY_SCRIPT else HuPatchCodec.RESTORE_SCRIPT
                shell.writeFile(path, script.toByteArray())
                val result = shell.root("sh $path")
                val output = "${result.stdout}\n${result.stderr}"
                HuPatchCodec.errorCode(output)?.let { throw IOException(HuPatchCodec.errorText(it)) }
                if (!HuPatchCodec.parseMarker(output, marker)) throw IOException("скрипт не подтвердил запись")
            }
        } finally {
            inspect()
        }
    }

    private fun restorePlan(firmware: HuPatchCodec.Firmware): Map<Part, String?> =
        openShell().use { HuPatchCodec.restorePlan(firmware, installedMd5(it), findStock(it, firmware)) }

    /** MD5 of the two files in /system, empty for a missing one. */
    private fun installedMd5(shell: RootShell): Map<Part, String> = Part.entries.associateWith { part ->
        shell.rootText("md5sum ${part.systemPath} 2>/dev/null; true").trim().substringBefore(" ")
    }

    /** Stock APKs the rollback can use: the copy on the head unit, or the one in a pack folder. */
    private fun findStock(shell: RootShell, firmware: HuPatchCodec.Firmware): Map<Part, String> =
        Part.entries.mapNotNull { part ->
            val paths = HuPatchCodec.stockCandidates(firmware, part)
            val found = shell.rootText(HuPatchCodec.findByMd5Command(paths, firmware.stockMd5(part))).trim()
            if (found in paths) part to found else null
        }.toMap()

    private fun findPack(shell: RootShell, firmware: HuPatchCodec.Firmware): String? {
        for (dir in HuPatchCodec.packCandidates(firmware)) {
            val launcher = shell.rootText("md5sum $dir/launcher.apk 2>/dev/null; true").trim().substringBefore(" ")
            val systemUi = shell.rootText("md5sum $dir/systemui.apk 2>/dev/null; true").trim().substringBefore(" ")
            if (launcher.equals(firmware.launcherPatchedMd5, true) &&
                systemUi.equals(firmware.systemUiPatchedMd5, true)
            ) {
                return dir
            }
        }
        return null
    }

    private fun requirePack(firmware: HuPatchCodec.Firmware): String {
        openShell().use { shell ->
            return findPack(shell, firmware)
                ?: throw IOException("нет пакета ${HuPatchCodec.packDirName(firmware)} в /sdcard/hupatch, Загрузках или /sdcard/Download/hupatch")
        }
    }

    private fun stagePackFile(pack: String, name: String, expected: String): String {
        openShell().use { shell ->
            val path = "$pack/$name"
            val actual = shell.rootText("md5sum $path").trim().substringBefore(" ")
            if (!actual.equals(expected, true)) throw IOException("MD5 $name не совпал")
            return path
        }
    }

    private fun fileLabel(md5: String, stock: String?, patched: String?): String = when {
        md5.isEmpty() -> "файла нет"
        stock != null && md5.equals(stock, true) -> "штатный"
        patched != null && patched.isNotEmpty() && md5.equals(patched, true) -> "патч установлен"
        else -> "другой файл ($md5)"
    }

    private fun openShell(): RootShell = RootShell.open(keysDir, "hupatch@${Build.MODEL}")

    private fun md5(file: File): String {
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

    private fun launch(block: suspend () -> Unit) {
        if (job?.isActive == true) return
        job = viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true) }
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(banner = e.message ?: e.javaClass.simpleName) }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
