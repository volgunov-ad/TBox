package vad.dashing.winpatch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import vad.dashing.winpatch.WinPatchAction
import vad.dashing.winpatch.WinPatchBannerKind
import vad.dashing.winpatch.WinPatchCodec
import vad.dashing.winpatch.WinPatchState
import vad.dashing.winpatch.WinPatchTargetPanel

@Composable
fun WinPatchScreen(
    state: WinPatchState,
    onRefresh: () -> Unit,
    onApply: (String) -> Unit,
    onRestore: (String) -> Unit,
    onLayout: (WinPatchCodec.Layout) -> Unit,
    onToggleFloatingButton: () -> Unit,
    onReboot: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(text = "AA/CarPlay окна ГУ", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Постоянная установка пропатченных Android Auto (${WinPatchLabel.AA}) и CarPlayView " +
                    "(${WinPatchLabel.CP}) в /system ГУ A10 (Adayo/VHAL). Один патч: кнопка ниже выбирает, " +
                    "открывать Android Auto и CarPlay в окне лаунчера (1327×865) или почти на весь экран " +
                    "между верхним и нижним барами (1920×864). Выбор пишется в настройки ГУ и сохраняется " +
                    "после перезагрузки. В Android Auto также снята блокировка стояночного тормоза. " +
                    "Каждый патч ставится и откатывается отдельно. Эталонные штатные APK для всех прошивок " +
                    "(V00.03.07, 03.16, 05.09, 07.12) зашиты в приложение.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.banner?.let { banner ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when (banner.kind) {
                            WinPatchBannerKind.Info -> MaterialTheme.colorScheme.secondaryContainer
                            WinPatchBannerKind.Warning -> MaterialTheme.colorScheme.tertiaryContainer
                            WinPatchBannerKind.Success -> MaterialTheme.colorScheme.primaryContainer
                            WinPatchBannerKind.Error -> MaterialTheme.colorScheme.errorContainer
                        },
                    ),
                ) {
                    Text(
                        text = banner.text,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            if (state.busy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Выполняется… (запись в /system и проверка MD5, ~30–60 секунд)",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            if (state.facts.isNotEmpty()) {
                Card {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.facts.forEach { (name, value) ->
                            Text(
                                text = "$name: $value",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
            LayoutCard(
                layout = state.layout,
                ready = state.layoutReady,
                busy = state.busy,
                onLayout = onLayout,
            )
            FloatingButtonCard(
                aaPatched = state.aaPatched,
                enabled = state.floatingButtonEnabled,
                running = state.floatingServiceRunning,
                busy = state.busy,
                onToggle = onToggleFloatingButton,
            )
            state.targets.forEach { panel ->
                TargetCard(
                    panel = panel,
                    busy = state.busy,
                    onApply = { onApply(panel.id) },
                    onRestore = { onRestore(panel.id) },
                )
            }
            if (WinPatchAction.Reboot in state.actions) {
                OutlinedButton(
                    onClick = onReboot,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Перезагрузить ГУ",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Обновить",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun LayoutCard(
    layout: WinPatchCodec.Layout,
    ready: Boolean,
    busy: Boolean,
    onLayout: (WinPatchCodec.Layout) -> Unit,
) {
    Card {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Режим запуска", style = MaterialTheme.typography.titleLarge)
            Text(
                text = if (ready) {
                    "Окно лаунчера оставляет левую колонку. Android Auto заполняет окно, " +
                        "CarPlay остаётся 16:9 с полосами сверху и снизу. Почти весь экран оставляет " +
                        "верхний и нижний бары: оба приложения заполняют область между ними. " +
                        "После смены режима выньте и вставьте кабель iPhone — CarPlay берёт размер только при подключении."
                } else {
                    "Кнопки включатся после установки актуального патча CarPlay. Штатный и старый CarPlay оставляют окно лаунчера, конфиг потока при этом не меняется."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LayoutButton(
                    text = "Окно лаунчера",
                    selected = layout == WinPatchCodec.Layout.Window,
                    enabled = ready && !busy,
                    onClick = { onLayout(WinPatchCodec.Layout.Window) },
                    modifier = Modifier.weight(1f),
                )
                LayoutButton(
                    text = "Почти весь экран",
                    selected = layout == WinPatchCodec.Layout.Bars,
                    enabled = ready && !busy,
                    onClick = { onLayout(WinPatchCodec.Layout.Bars) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun LayoutButton(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selected) {
        Button(onClick = onClick, enabled = enabled, modifier = modifier) {
            Text(text = text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier) {
            Text(text = text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun FloatingButtonCard(
    aaPatched: Boolean,
    enabled: Boolean,
    running: Boolean,
    busy: Boolean,
    onToggle: () -> Unit,
) {
    val active = enabled || running
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (active) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Плавающая кнопка Android Auto", style = MaterialTheme.typography.titleLarge)
            Text(
                text = if (aaPatched) {
                    "Появляется только поверх Android Auto, в том числе над верхним и нижним барами, и быстро " +
                        "переключает режим между «Почти весь экран» (1920×864) и «Окно лаунчера» (1327×865) " +
                        "без записи в /system. Разрешения выдаются сами. После закрытия Android Auto или " +
                        "перезагрузки ГУ возвращается выбранный выше режим запуска. " +
                        "Кнопку можно перетащить, позиция сохраняется."
                } else {
                    "Включится после установки актуального патча Android Auto (${WinPatchLabel.AA})."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (active) {
                    OutlinedButton(
                        onClick = onToggle,
                        enabled = aaPatched && !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Выключить плавающую кнопку",
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Button(
                        onClick = onToggle,
                        enabled = aaPatched && !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Включить плавающую кнопку",
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetCard(
    panel: WinPatchTargetPanel,
    busy: Boolean,
    onApply: () -> Unit,
    onRestore: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = when (panel.kind) {
                WinPatchBannerKind.Info -> MaterialTheme.colorScheme.surfaceVariant
                WinPatchBannerKind.Warning -> MaterialTheme.colorScheme.tertiaryContainer
                WinPatchBannerKind.Success -> MaterialTheme.colorScheme.primaryContainer
                WinPatchBannerKind.Error -> MaterialTheme.colorScheme.errorContainer
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "${panel.title} (${panel.patchLabel})", style = MaterialTheme.typography.titleLarge)
            Text(text = "Состояние: ${panel.status}", style = MaterialTheme.typography.bodyLarge)
            Text(text = "Резерв: ${panel.backup}", style = MaterialTheme.typography.bodyLarge)
            if (panel.canApply || panel.canRestore) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (panel.canApply) {
                        Button(onClick = onApply, enabled = !busy, modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Установить патч ${panel.title}",
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (panel.canRestore) {
                        OutlinedButton(onClick = onRestore, enabled = !busy, modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Вернуть штатный ${panel.title}",
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

private object WinPatchLabel {
    const val AA = "p6"
    const val CP = "p6"
}
