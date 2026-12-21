package vad.dashing.tbox.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.BackgroundServiceContract
import vad.dashing.tbox.R
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.crt.CRT_COMMAND_PRESETS
import vad.dashing.tbox.crt.CrtCommandTrace
import vad.dashing.tbox.crt.formatCrtCommand
import vad.dashing.tbox.crt.parseCrtCommand
import vad.dashing.tbox.adb.AdbBakupCapture
import vad.dashing.tbox.adb.AdbMcuLogCapture
import vad.dashing.tbox.adb.AdbRepository
import vad.dashing.tbox.toHexString
import vad.dashing.tbox.ui.theme.tboxBody
import vad.dashing.tbox.ui.theme.tboxButton
import vad.dashing.tbox.ui.theme.tboxCaption
import vad.dashing.tbox.ui.theme.tboxHeadline
import vad.dashing.tbox.ui.theme.tboxTitle
import vad.dashing.tbox.uda.CrtVctrlProtocol

/** Frame bytes accepted by the custom hex field: [CrtVctrlProtocol.FRAME_SIZE] exactly. */
internal fun parseVctrlHexFrame(raw: String): Result<ByteArray> {
    val tokens = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return Result.failure(IllegalStateException("empty"))
    val bytes = try {
        tokens.map { token ->
            require(token.length in 1..2) { "token '$token' is not a byte" }
            token.toInt(16).toByte()
        }.toByteArray()
    } catch (e: NumberFormatException) {
        return Result.failure(IllegalStateException("bad hex '${e.message?.substringBefore(' ')}'"))
    } catch (e: IllegalArgumentException) {
        return Result.failure(IllegalStateException(e.message))
    }
    if (bytes.size != CrtVctrlProtocol.FRAME_SIZE) {
        return Result.failure(
            IllegalStateException("expected ${CrtVctrlProtocol.FRAME_SIZE} bytes, got ${bytes.size}"),
        )
    }
    return Result.success(bytes)
}

@Composable
private fun ExperimentSectionHeader(text: String, showTopDivider: Boolean = true) {
    if (showTopDivider) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    }
    Text(
        text = text,
        style = MaterialTheme.typography.tboxTitle,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun ExperimentHelperText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.tboxCaption,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun ExperimentsTabContent(
    onServiceCommand: (String, String, String) -> Unit,
) {
    val context = LocalContext.current
    val tboxConnected by TboxRepository.tboxConnected.collectAsStateWithLifecycle()
    val adbState by AdbRepository.state.collectAsStateWithLifecycle()
    val adbScriptRun by AdbRepository.scriptRun.collectAsStateWithLifecycle()
    val adbLogcat by AdbRepository.logcatCapture.collectAsStateWithLifecycle()
    val mcuLog by AdbRepository.mcuLogCapture.collectAsStateWithLifecycle()
    val bakup by AdbRepository.bakupCapture.collectAsStateWithLifecycle()
    var customHex by rememberSaveable { mutableStateOf("") }
    var lastSentHex by rememberSaveable { mutableStateOf("") }

    val adbConnected = adbState.phase == AdbRepository.Phase.CONNECTED
    val mcuLogBusy = mcuLog.active
    val bakupBusy = bakup.active
    val adbBusy = mcuLogBusy || bakupBusy || adbScriptRun.active || adbLogcat.active

    val vctrlSentToast = stringResource(R.string.experiments_vctrl_sent)

    fun sendVctrl(frame: ByteArray) {
        lastSentHex = toHexString(frame)
        onServiceCommand(
            BackgroundServiceContract.ACTION_CRT_VCTRL,
            BackgroundServiceContract.EXTRA_CRT_VCTRL_HEX,
            lastSentHex,
        )
        Toast.makeText(context, vctrlSentToast, Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
    ) {
        Text(
            text = stringResource(R.string.tab_experiments),
            style = MaterialTheme.typography.tboxHeadline,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            CrtCommandSection(
                tboxConnected = tboxConnected,
                onServiceCommand = onServiceCommand,
            )
            ExperimentSectionHeader(stringResource(R.string.experiments_vctrl_title))
            ExperimentHelperText(stringResource(R.string.experiments_vctrl_hint))
            if (!tboxConnected) {
                Text(
                    text = stringResource(R.string.experiments_tbox_disconnected),
                    style = MaterialTheme.typography.tboxCaption,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = rememberWrappedOnClick { sendVctrl(CrtVctrlProtocol.buildVpLock(unlock = true)) },
                    enabled = tboxConnected,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.experiments_vctrl_unlock), style = MaterialTheme.typography.tboxButton)
                }
                OutlinedButton(
                    onClick = rememberWrappedOnClick { sendVctrl(CrtVctrlProtocol.buildVpLock(unlock = false)) },
                    enabled = tboxConnected,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.experiments_vctrl_lock), style = MaterialTheme.typography.tboxButton)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = rememberWrappedOnClick { sendVctrl(CrtVctrlProtocol.buildVpEngine(on = true)) },
                    enabled = tboxConnected,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.experiments_vctrl_engine_on), style = MaterialTheme.typography.tboxButton)
                }
                OutlinedButton(
                    onClick = rememberWrappedOnClick { sendVctrl(CrtVctrlProtocol.buildVpEngine(on = false)) },
                    enabled = tboxConnected,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.experiments_vctrl_engine_off), style = MaterialTheme.typography.tboxButton)
                }
            }
            ExperimentHelperText(stringResource(R.string.experiments_vctrl_gate_hint))

            OutlinedTextField(
                value = customHex,
                onValueChange = { customHex = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                label = { Text(stringResource(R.string.experiments_vctrl_custom_hex)) },
                supportingText = {
                    val parsed = parseVctrlHexFrame(customHex)
                    Text(
                        text = if (parsed.isSuccess) {
                            stringResource(R.string.experiments_vctrl_custom_ok, toHexString(parsed.getOrThrow().copyOf(4)))
                        } else {
                            stringResource(R.string.experiments_vctrl_custom_bad)
                        },
                    )
                },
                isError = customHex.isNotBlank() && parseVctrlHexFrame(customHex).isFailure,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                textStyle = MaterialTheme.typography.tboxBody.copy(fontFamily = FontFamily.Monospace),
                maxLines = 3,
            )
            Button(
                onClick = rememberWrappedOnClick {
                    parseVctrlHexFrame(customHex).onSuccess(::sendVctrl)
                },
                enabled = tboxConnected && parseVctrlHexFrame(customHex).isSuccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.experiments_vctrl_send), style = MaterialTheme.typography.tboxButton)
            }
            if (lastSentHex.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.experiments_vctrl_last_sent, lastSentHex),
                    style = MaterialTheme.typography.tboxCaption,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            ExperimentFilePullSection(
                title = stringResource(R.string.experiments_mcu_log_title),
                hint = stringResource(R.string.experiments_mcu_log_hint, AdbMcuLogCapture.REMOTE_DIR),
                downloadLabel = stringResource(R.string.experiments_mcu_log_download),
                savedLabel = stringResource(R.string.experiments_mcu_log_saved),
                reasonTemplate = stringResource(R.string.experiments_mcu_log_reason),
                errorTemplate = stringResource(R.string.experiments_mcu_log_error),
                active = mcuLog.active,
                dirPath = mcuLog.dirPath,
                filesDone = mcuLog.filesDone,
                bytesWritten = mcuLog.bytesWritten,
                lastError = mcuLog.lastError,
                adbConnected = adbConnected,
                startEnabled = adbConnected && !adbBusy,
                onStart = AdbRepository::startMcuLogCapture,
                onStop = AdbRepository::stopMcuLogCapture,
            )
            ExperimentFilePullSection(
                title = stringResource(R.string.experiments_bakup_title),
                hint = stringResource(R.string.experiments_bakup_hint, AdbBakupCapture.REMOTE_DIR),
                downloadLabel = stringResource(R.string.experiments_bakup_download),
                savedLabel = stringResource(R.string.experiments_bakup_saved),
                reasonTemplate = stringResource(R.string.experiments_bakup_reason),
                errorTemplate = stringResource(R.string.experiments_bakup_error),
                active = bakup.active,
                dirPath = bakup.dirPath,
                filesDone = bakup.filesDone,
                bytesWritten = bakup.bytesWritten,
                lastError = bakup.lastError,
                adbConnected = adbConnected,
                showDisconnectedHint = false,
                startEnabled = adbConnected && !adbBusy,
                onStart = AdbRepository::startBakupCapture,
                onStop = AdbRepository::stopBakupCapture,
            )
        }
    }
}

@Composable
private fun ExperimentFilePullSection(
    title: String,
    hint: String,
    downloadLabel: String,
    savedLabel: String,
    reasonTemplate: String,
    errorTemplate: String,
    active: Boolean,
    dirPath: String?,
    filesDone: Int,
    bytesWritten: Long,
    lastError: String?,
    adbConnected: Boolean,
    showDisconnectedHint: Boolean = true,
    startEnabled: Boolean,
    onStart: () -> String?,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    var previousActive by remember { mutableStateOf(false) }
    LaunchedEffect(active, dirPath, lastError, filesDone) {
        val wasActive = previousActive
        previousActive = active
        if (!wasActive || active) return@LaunchedEffect
        val error = lastError
        if (error != null) {
            Toast.makeText(context, errorTemplate.format(error), Toast.LENGTH_LONG).show()
            return@LaunchedEffect
        }
        val path = dirPath ?: return@LaunchedEffect
        Toast.makeText(context, "$savedLabel $path", Toast.LENGTH_LONG).show()
    }

    ExperimentSectionHeader(title)
    ExperimentHelperText(hint)
    if (active) {
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.experiments_mcu_log_progress,
                    filesDone,
                    bytesWritten / 1024L,
                ),
                style = MaterialTheme.typography.tboxBody,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onStop) {
                Text(stringResource(R.string.adb_logcat_stop), style = MaterialTheme.typography.tboxButton)
            }
        }
    } else {
        Button(
            onClick = rememberWrappedOnClick {
                onStart()?.let { reason ->
                    Toast.makeText(
                        context,
                        reasonTemplate.format(reason),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            },
            enabled = startEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Text(downloadLabel, style = MaterialTheme.typography.tboxButton)
        }
        if (showDisconnectedHint && !adbConnected) {
            ExperimentHelperText(stringResource(R.string.experiments_adb_disconnected))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CrtCommandSection(
    tboxConnected: Boolean,
    onServiceCommand: (String, String, String) -> Unit,
) {
    val context = LocalContext.current
    var crtHex by rememberSaveable { mutableStateOf(CRT_COMMAND_PRESETS.first().hex) }
    var lastSent by rememberSaveable { mutableStateOf("") }
    var sentCmd by rememberSaveable { mutableIntStateOf(-1) }
    var sentAtMs by rememberSaveable { mutableLongStateOf(0L) }
    val reply by CrtCommandTrace.reply.collectAsStateWithLifecycle()
    val sentToast = stringResource(R.string.experiments_crt_sent)
    val parsed = parseCrtCommand(crtHex)
    val shownReply = reply?.takeIf { it.requestCmd == sentCmd && it.atMs >= sentAtMs }

    ExperimentSectionHeader(stringResource(R.string.experiments_crt_title), showTopDivider = false)
    ExperimentHelperText(stringResource(R.string.experiments_crt_hint))
    if (!tboxConnected) {
        Text(
            text = stringResource(R.string.experiments_tbox_disconnected),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CRT_COMMAND_PRESETS.forEach { preset ->
            val filled = parsed.getOrNull()?.let { formatCrtCommand(it) } == preset.hex
            FilterChip(
                selected = filled,
                onClick = { crtHex = preset.hex },
                label = {
                    Text(
                        text = crtPresetLabel(preset.id),
                        style = MaterialTheme.typography.tboxCaption,
                    )
                },
            )
        }
    }
    OutlinedTextField(
        value = crtHex,
        onValueChange = { crtHex = it },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        label = { Text(stringResource(R.string.experiments_crt_field)) },
        supportingText = {
            val command = parsed.getOrNull()
            Text(
                text = if (command != null) {
                    stringResource(
                        R.string.experiments_crt_ok,
                        "%02X".format(command.cmd),
                        command.payload.size,
                    )
                } else {
                    stringResource(R.string.experiments_crt_bad)
                },
            )
        },
        isError = crtHex.isNotBlank() && parsed.isFailure,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        textStyle = MaterialTheme.typography.tboxBody.copy(fontFamily = FontFamily.Monospace),
        maxLines = 4,
    )
    Button(
        onClick = rememberWrappedOnClick {
            val command = parsed.getOrNull() ?: return@rememberWrappedOnClick
            sentCmd = command.cmd
            sentAtMs = System.currentTimeMillis()
            lastSent = formatCrtCommand(command)
            onServiceCommand(
                BackgroundServiceContract.ACTION_CRT_CMD,
                BackgroundServiceContract.EXTRA_CRT_CMD_HEX,
                lastSent,
            )
            Toast.makeText(context, sentToast, Toast.LENGTH_SHORT).show()
        },
        enabled = tboxConnected && parsed.isSuccess,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Text(stringResource(R.string.experiments_crt_send), style = MaterialTheme.typography.tboxButton)
    }
    if (lastSent.isNotEmpty()) {
        Text(
            text = stringResource(R.string.experiments_crt_last_sent, lastSent),
            style = MaterialTheme.typography.tboxCaption,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        val current = shownReply
        if (current == null) {
            ExperimentHelperText(stringResource(R.string.experiments_crt_waiting))
        } else {
            Text(
                text = stringResource(
                    R.string.experiments_crt_reply,
                    "%02X".format(current.responseCmd),
                    current.payloadHex,
                ),
                style = MaterialTheme.typography.tboxCaption,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            val text = current.text
            if (text != null) {
                Text(
                    text = stringResource(R.string.experiments_crt_reply_text, text),
                    style = MaterialTheme.typography.tboxBody,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun crtPresetLabel(id: String): String = when (id) {
    "version" -> stringResource(R.string.experiments_crt_preset_version)
    "did_sw" -> stringResource(R.string.experiments_crt_preset_did_sw)
    "did_hw" -> stringResource(R.string.experiments_crt_preset_did_hw)
    "did_vin" -> stringResource(R.string.experiments_crt_preset_did_vin)
    "pow" -> stringResource(R.string.experiments_crt_preset_pow)
    "can" -> stringResource(R.string.experiments_crt_preset_can)
    "cycle" -> stringResource(R.string.experiments_crt_preset_cycle)
    "hdm" -> stringResource(R.string.experiments_crt_preset_hdm)
    "ble" -> stringResource(R.string.experiments_crt_preset_ble)
    "reboot" -> stringResource(R.string.experiments_crt_preset_reboot)
    else -> id
}
