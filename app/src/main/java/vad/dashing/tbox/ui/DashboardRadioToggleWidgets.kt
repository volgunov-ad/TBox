package vad.dashing.tbox.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.R
import vad.dashing.tbox.automation.WifiStaController
import vad.dashing.tbox.bluetooth.BluetoothController
import vad.dashing.tbox.bluetooth.BluetoothRadioLogic
import vad.dashing.tbox.bluetooth.BluetoothTileVisual
import vad.dashing.tbox.bluetooth.WifiRadioLogic
import vad.dashing.tbox.bluetooth.WifiTileVisual

@Composable
fun DashboardWifiToggleWidgetItem(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    elevation: Dp,
    shape: Dp,
    textColor: Color,
    backgroundColor: Color,
    showTitle: Boolean = false,
    titleOverride: String = "",
    iconScale: Float = 1f,
) {
    val context = LocalContext.current
    LaunchedEffect(context) { WifiStaController.start(context) }
    val snapshot by WifiStaController.snapshotsFlow.collectAsStateWithLifecycle()
    val toggling by WifiStaController.toggling.collectAsStateWithLifecycle()
    val visual = WifiRadioLogic.tileVisual(snapshot.radioEnabled, snapshot.associated)
    val drawable = wifiDrawable(visual, snapshot.signalLevel)
    RadioToggleTile(
        drawableRes = drawable,
        connected = visual == WifiTileVisual.CONNECTED,
        toggling = toggling,
        defaultTitle = stringResource(R.string.data_title_wifi_toggle_widget),
        onClick = onClick,
        onLongClick = onLongClick,
        elevation = elevation,
        shape = shape,
        textColor = textColor,
        backgroundColor = backgroundColor,
        showTitle = showTitle,
        titleOverride = titleOverride,
        iconScale = iconScale,
    )
}

@Composable
fun DashboardBluetoothToggleWidgetItem(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    elevation: Dp,
    shape: Dp,
    textColor: Color,
    backgroundColor: Color,
    showTitle: Boolean = false,
    titleOverride: String = "",
    iconScale: Float = 1f,
) {
    val context = LocalContext.current
    LaunchedEffect(context) { BluetoothController.start(context) }
    val snapshot by BluetoothController.snapshot.collectAsStateWithLifecycle()
    val toggling by BluetoothController.toggling.collectAsStateWithLifecycle()
    val visual = BluetoothRadioLogic.tileVisual(snapshot)
    val drawable = when (visual) {
        BluetoothTileVisual.OFF -> R.drawable.ic_widget_bluetooth_off
        BluetoothTileVisual.ON -> R.drawable.ic_widget_bluetooth_on
        BluetoothTileVisual.CONNECTED -> R.drawable.ic_widget_bluetooth_connected
    }
    RadioToggleTile(
        drawableRes = drawable,
        connected = visual == BluetoothTileVisual.CONNECTED,
        toggling = toggling,
        defaultTitle = stringResource(R.string.data_title_bluetooth_toggle_widget),
        onClick = onClick,
        onLongClick = onLongClick,
        elevation = elevation,
        shape = shape,
        textColor = textColor,
        backgroundColor = backgroundColor,
        showTitle = showTitle,
        titleOverride = titleOverride,
        iconScale = iconScale,
    )
}

@Composable
private fun RadioToggleTile(
    drawableRes: Int,
    connected: Boolean,
    toggling: Boolean,
    defaultTitle: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    elevation: Dp,
    shape: Dp,
    textColor: Color,
    backgroundColor: Color,
    showTitle: Boolean,
    titleOverride: String,
    iconScale: Float,
) {
    val controls = LocalWidgetControlAppearance.current
    val iconColor = if (connected) controls.activeContent else controls.inactiveContent
    val titleText = titleOverride.trim().ifBlank { defaultTitle }
    DashboardWidgetScaffold(
        onClick = onClick,
        onLongClick = onLongClick,
        elevation = elevation,
        shape = shape,
        textColor = textColor,
        backgroundColor = backgroundColor,
    ) { availableHeight, resolvedTextColor ->
        DashboardWidgetContentWithOptionalTitle(
            showTitle = showTitle,
            titleText = titleText,
            availableHeight = availableHeight,
            resolvedTextColor = resolvedTextColor,
            modifier = Modifier
                .fillMaxSize()
                .widgetControlOuterPadding(controls)
                .wrapContentHeight(Alignment.CenterVertically),
        ) { contentModifier ->
            WidgetControlChrome(
                background = if (connected) controls.activeBackground else controls.inactiveBackground,
                shapeDp = controls.shapeDp,
                modifier = contentModifier.fillMaxWidth(),
            ) {
                Image(
                    painter = customizableUiPainter(id = drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(iconScale)
                        .alpha(if (toggling) 0.45f else 1f),
                    colorFilter = uiIconColorFilter(drawableRes, iconColor),
                )
            }
        }
    }
}

internal fun wifiDrawable(visual: WifiTileVisual, signalLevel: Int): Int = when (visual) {
    WifiTileVisual.OFF -> R.drawable.ic_widget_wifi_off
    WifiTileVisual.ON -> R.drawable.ic_widget_wifi_on
    WifiTileVisual.CONNECTED -> when (signalLevel.coerceIn(0, 4)) {
        0 -> R.drawable.ic_widget_wifi_level_0
        1 -> R.drawable.ic_widget_wifi_level_1
        2 -> R.drawable.ic_widget_wifi_level_2
        3 -> R.drawable.ic_widget_wifi_level_3
        else -> R.drawable.ic_widget_wifi_level_4
    }
}
