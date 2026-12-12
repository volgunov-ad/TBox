package vad.dashing.tbox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import vad.dashing.tbox.R
import vad.dashing.tbox.WIDGET_TITLE_POSITION_BOTTOM
import vad.dashing.tbox.normalizeWidgetTitlePosition
import vad.dashing.tbox.obd.ElmMetric
import vad.dashing.tbox.obd.ElmMetricCatalog
import vad.dashing.tbox.obd.ObdPid
import vad.dashing.tbox.obd.ObdRepository
import vad.dashing.tbox.obd.ObdValueStaleness
import vad.dashing.tbox.valueToString

/**
 * Single OBD metric tile: Mode 01 / ATRV or Jetour UDS metric from [ElmMetricCatalog].
 */
@Composable
fun DashboardObdMetricWidgetItem(
    obdPidId: String = ObdPid.RPM.id,
    valueAccuracy: Int? = null,
    showTitle: Boolean = true,
    titleOverride: String = "",
    showUnit: Boolean = true,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    elevation: Dp = 4.dp,
    shape: Dp = 12.dp,
    textColor: Color? = null,
    backgroundColor: Color? = null,
) {
    val context = LocalContext.current
    // Same pattern as AutomationElmMetricPicker: Jetour assets may load after first frame.
    // remember(obdPidId) alone + fromIdOrDefault would stick on RPM for uds:… forever.
    var catalogReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { ElmMetricCatalog.ensureLoaded(context) }
        catalogReady = true
    }
    val lookupId = remember(obdPidId) { ElmMetricCatalog.repositoryValueId(obdPidId) }
    val metric = remember(lookupId, catalogReady) {
        ElmMetricCatalog.resolveForDisplay(lookupId)
    }
    val values by ObdRepository.values.collectAsStateWithLifecycle()
    val valueAtMs by ObdRepository.valueAtMs.collectAsStateWithLifecycle()
    val connected by ObdRepository.connected.collectAsStateWithLifecycle()
    val nowMs by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(1_000L)
            value = System.currentTimeMillis()
        }
    }
    val noData = stringResource(R.string.value_no_data)
    val fieldLabel = when (metric) {
        is ElmMetric.Mode01 -> stringResource(metric.labelRes)
        is ElmMetric.JetourUds -> metric.pid.name
        null -> ""
    }
    val defaultTitle = stringResource(R.string.data_title_obd_metric_widget)
    val titleText = titleOverride.trim().ifBlank { fieldLabel.ifBlank { defaultTitle } }
    // Always look up by preserved id (`uds:…`), never by a fallback RPM metric.id.
    val raw = values[lookupId]
    val fresh = ObdValueStaleness.isFresh(valueAtMs[lookupId], nowMs)
    val decimals = (valueAccuracy ?: metric?.defaultAccuracy ?: 0).coerceIn(0, 2)
    val valueText = when {
        !connected || raw == null || !fresh -> noData
        else -> valueToString(raw, accuracy = decimals)
    }
    val unitRes = when (metric) {
        is ElmMetric.Mode01 -> metric.unitRes
        is ElmMetric.JetourUds -> metric.unitRes
        null -> null
    }
    val unitText = if (showUnit && unitRes != null && raw != null && connected && fresh) {
        stringResource(unitRes)
    } else {
        ""
    }

    DashboardWidgetScaffold(
        onClick = onClick,
        onLongClick = onLongClick,
        elevation = elevation,
        shape = shape,
        textColor = textColor,
        backgroundColor = backgroundColor,
    ) { availableHeight, resolvedTextColor ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .wrapContentHeight(Alignment.CenterVertically),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = widgetColumnHorizontalAlignment(LocalWidgetTextAlign.current),
        ) {
            val titleAtBottom =
                normalizeWidgetTitlePosition(LocalWidgetTitlePosition.current) ==
                    WIDGET_TITLE_POSITION_BOTTOM
            if (showTitle && !titleAtBottom) {
                val titleStyle = calculateResponsiveTextStyle(
                    containerHeight = availableHeight,
                    textType = TextType.TITLE,
                    forWidgetTitle = true,
                )
                Text(
                    text = titleText,
                    style = titleStyle,
                    color = resolvedTextColor,
                    textAlign = LocalWidgetTextAlign.current,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(Alignment.CenterVertically),
                )
            }

            val valueStyle = calculateResponsiveTextStyle(
                containerHeight = availableHeight,
                textType = TextType.VALUE,
            )
            Text(
                text = if (unitText.isNotEmpty()) {
                    "$valueText\u2009${unitText.replace("/", "\u2060/\u2060")}"
                } else {
                    valueText
                },
                style = valueStyle,
                color = resolvedTextColor,
                textAlign = LocalWidgetTextAlign.current,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.CenterVertically),
            )

            if (showTitle && titleAtBottom) {
                val titleStyle = calculateResponsiveTextStyle(
                    containerHeight = availableHeight,
                    textType = TextType.TITLE,
                    forWidgetTitle = true,
                )
                Text(
                    text = titleText,
                    style = titleStyle,
                    color = resolvedTextColor,
                    textAlign = LocalWidgetTextAlign.current,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(Alignment.CenterVertically),
                )
            }
        }
    }
}
