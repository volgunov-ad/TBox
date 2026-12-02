package vad.dashing.tbox.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.tbox.CanDataRepository
import vad.dashing.tbox.R
import vad.dashing.tbox.mbcan.MbCanBinaryState
import vad.dashing.tbox.mbcan.UniversalCanRepository

@Composable
fun DashboardRearWindowMirrorsDefrostWidgetItem(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    elevation: Dp,
    shape: Dp,
    textColor: Color,
    backgroundColor: Color,
    showTitle: Boolean = false,
    titleOverride: String = "",
    iconScale: Float = 1f,
    useMbCan: Boolean = true,
) {
    val huState by UniversalCanRepository.hvacDefrosterState.collectAsStateWithLifecycle()
    val body by CanDataRepository.tboxBodyStatus.collectAsStateWithLifecycle()
    val state: MbCanBinaryState = if (useMbCan) {
        huState
    } else {
        when (body.hvacRearHeatOn) {
            true -> MbCanBinaryState.On
            false -> MbCanBinaryState.Off
            null -> MbCanBinaryState.Unknown
        }
    }
    val controls = LocalWidgetControlAppearance.current
    val iconColor = when (state) {
        is MbCanBinaryState.On -> controls.activeContent
        is MbCanBinaryState.Off -> controls.inactiveContent
        else -> controls.inactiveContent.copy(alpha = 0.25f)
    }
    val defaultTitle = stringResource(R.string.data_title_rear_window_mirrors_defrost_widget)
    val titleText = titleOverride.trim().ifBlank { defaultTitle }
    DashboardWidgetScaffold(
        onClick = onClick,
        onLongClick = onLongClick,
        elevation = elevation,
        shape = shape,
        textColor = textColor,
        backgroundColor = backgroundColor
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
                background = if (state is MbCanBinaryState.On) controls.activeBackground else controls.inactiveBackground,
                shapeDp = controls.shapeDp,
                modifier = contentModifier.fillMaxWidth(),
            ) {
                Image(
                    painter = customizableUiPainter(id = R.drawable.ic_widget_rear_window_mirrors_defrost),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(iconScale),
                    colorFilter = uiIconColorFilter(R.drawable.ic_widget_rear_window_mirrors_defrost, iconColor)
                )
            }
        }
    }
}
