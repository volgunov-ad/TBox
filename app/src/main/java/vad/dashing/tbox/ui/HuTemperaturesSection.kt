package vad.dashing.tbox.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import vad.dashing.tbox.HeadUnitCanMode
import vad.dashing.tbox.R
import vad.dashing.tbox.utils.HuTemperatureInfo

/**
 * Read-only HU thermal rows on the Info tab.
 * Polls [SystemMetricsReader] via [HuTemperatureInfo] every 3 s while visible.
 * A9: CPU, GPU, SoC. A10: SoC only (CPU/GPU rows omitted).
 */
@Composable
fun HuTemperaturesSection(headUnitCanMode: HeadUnitCanMode) {
    val sensors = remember(headUnitCanMode) { HuTemperatureInfo.sensorsFor(headUnitCanMode) }
    var reading by remember(headUnitCanMode) {
        mutableStateOf(HuTemperatureInfo.Reading())
    }

    LaunchedEffect(headUnitCanMode) {
        while (isActive) {
            reading = withContext(Dispatchers.IO) {
                HuTemperatureInfo.read(headUnitCanMode)
            }
            delay(HuTemperatureInfo.SAMPLE_PERIOD_MS)
        }
    }

    val unknown = stringResource(R.string.info_system_load_unknown)
    Column(modifier = Modifier.fillMaxWidth()) {
        sensors.forEach { sensor ->
            val temp = HuTemperatureInfo.celsiusOf(reading, sensor)
            val formatted = HuTemperatureInfo.formatCelsius(temp)
            StatusRow(
                label = stringResource(labelRes(sensor)),
                value = formatted ?: unknown,
                unit = if (formatted != null) stringResource(R.string.unit_celsius) else "",
            )
        }
        HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
    }
}

private fun labelRes(sensor: HuTemperatureInfo.Sensor): Int = when (sensor) {
    HuTemperatureInfo.Sensor.CPU -> R.string.info_hu_temp_cpu
    HuTemperatureInfo.Sensor.GPU -> R.string.info_hu_temp_gpu
    HuTemperatureInfo.Sensor.SOC -> R.string.info_hu_temp_soc
}
