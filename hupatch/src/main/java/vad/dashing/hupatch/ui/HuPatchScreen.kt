package vad.dashing.hupatch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import vad.dashing.hupatch.HuPatchCodec
import vad.dashing.hupatch.HuPatchState

@Composable
fun HuPatchScreen(
    state: HuPatchState,
    onRefresh: () -> Unit,
    onApply: () -> Unit,
    onRestore: () -> Unit,
    onPerf: (Boolean) -> Unit,
    onFlag: (String, Boolean) -> Unit,
    onDuckPct: (Int) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Лаунчер и бар ГУ", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Ускорение глушит сбор логов и переживает перезагрузку. Лаунчер и верхний бар пишутся в /system из пакета своей прошивки. Папку пакета положите в /sdcard/hupatch, Загрузки или /sdcard/Download/hupatch. После записи нужна перезагрузка.",
                style = MaterialTheme.typography.bodyLarge,
            )
            state.banner?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            state.facts.forEach { (name, value) -> Text("$name: $value") }
            Button(onClick = { onPerf(!state.perfOn) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.perfOn) "Вернуть штатное логирование" else "Ускорить ГУ")
            }
            Button(onClick = onApply, enabled = state.canApply && !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Установить патчи лаунчера и бара")
            }
            OutlinedButton(onClick = onRestore, enabled = state.canRestore && !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Вернуть штатные лаунчер и бар")
            }
            Text(state.restoreHint)
            FlagButton("Обогрев руля", state.wheel, HuPatchCodec.WHEEL_SETTING, state.busy, onFlag)
            FlagButton("Обогрев лобового", state.front, HuPatchCodec.FRONT_SETTING, state.busy, onFlag)
            FlagButton("Обогрев заднего", state.rear, HuPatchCodec.REAR_SETTING, state.busy, onFlag)
            FlagButton("Напряжение АКБ", state.volt, HuPatchCodec.VOLT_SETTING, state.busy, onFlag)
            FlagButton("Приложения в окне лаунчера", state.appsWindow, HuPatchCodec.WINDOW_SETTING, state.busy, onFlag)
            Text("Приглушение при открытой двери", style = MaterialTheme.typography.titleLarge)
            Text(
                "Опция приложения. Пока она выключена, громкость при открытии двери не меняется.",
                style = MaterialTheme.typography.bodyLarge,
            )
            FlagButton("Приглушать музыку", state.duck, HuPatchCodec.DUCK_SETTING, state.busy, onFlag)
            if (state.duck) {
                Text("Громкость при открытой двери: ${state.duckPct}%", style = MaterialTheme.typography.bodyLarge)
                listOf(15, 30, 50).forEach { pct ->
                    OutlinedButton(
                        onClick = { onDuckPct(pct) },
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.duckPct == pct) "$pct% — выбрано" else "$pct%")
                    }
                }
            }
            OutlinedButton(onClick = onRefresh, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Обновить")
            }
        }
    }
}

@Composable
private fun FlagButton(title: String, on: Boolean, key: String, busy: Boolean, onFlag: (String, Boolean) -> Unit) {
    OutlinedButton(onClick = { onFlag(key, !on) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text("$title: ${if (on) "вкл" else "выкл"}")
    }
}
