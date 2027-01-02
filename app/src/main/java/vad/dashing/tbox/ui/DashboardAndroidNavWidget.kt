package vad.dashing.tbox.ui

import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import vad.dashing.tbox.normalizeWidgetScale

@Composable
fun DashboardAndroidNavWidgetItem(
    @DrawableRes iconRes: Int,
    @StringRes defaultTitleRes: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    elevation: Dp,
    shape: Dp,
    textColor: Color,
    backgroundColor: Color,
    showTitle: Boolean = false,
    titleOverride: String = "",
    iconScale: Float = 1f,
    onDoubleClick: (() -> Unit)? = null,
    /** When true, paints climate-style active content/background (ambient tile on). */
    active: Boolean = false,
    /** Replaces the icon when set. */
    centerLabel: String? = null,
) {
    val controls = LocalWidgetControlAppearance.current
    val defaultTitle = stringResource(defaultTitleRes)
    val titleText = titleOverride.trim().ifBlank { defaultTitle }
    val contentColor = if (active) controls.activeContent else controls.inactiveContent
    val chromeBackground = if (active) controls.activeBackground else controls.inactiveBackground
    DashboardWidgetScaffold(
        onClick = onClick,
        onLongClick = onLongClick,
        onDoubleClick = onDoubleClick,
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
                background = chromeBackground,
                shapeDp = controls.shapeDp,
                modifier = contentModifier.fillMaxWidth(),
            ) {
                if (centerLabel != null) {
                    Text(
                        text = centerLabel,
                        style = calculateResponsiveTextStyle(
                            containerHeight = availableHeight,
                            textType = TextType.TITLE,
                            forWidgetTitle = true,
                        ),
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    return@WidgetControlChrome
                }
                Image(
                    painter = customizableUiPainter(id = iconRes),
                    contentDescription = titleText,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(normalizeWidgetScale(iconScale)),
                    colorFilter = uiIconColorFilter(iconRes, contentColor),
                )
            }
        }
    }
}
