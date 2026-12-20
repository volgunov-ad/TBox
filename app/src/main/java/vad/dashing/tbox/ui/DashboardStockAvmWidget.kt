package vad.dashing.tbox.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import vad.dashing.tbox.R
import vad.dashing.tbox.STOCK_AVM_WIDGET_CENTER_LABEL
import vad.dashing.tbox.StockAvmLaunchResult
import vad.dashing.tbox.launchStockAvm

@Composable
internal fun DashboardStockAvmWidgetItem(
    isEditMode: Boolean,
    onEditClick: () -> Unit,
    onLongClick: () -> Unit,
    elevation: Dp,
    shape: Dp,
    backgroundColor: Color,
    textColor: Color,
    showTitle: Boolean = false,
    titleOverride: String = "",
) {
    val context = LocalContext.current
    val defaultTitle = stringResource(R.string.data_title_stock_avm_widget)
    val titleText = titleOverride.trim().ifBlank { defaultTitle }

    DashboardWidgetScaffold(
        onClick = {
            if (isEditMode) {
                onEditClick()
                return@DashboardWidgetScaffold
            }
            val app = context.applicationContext
            val message = when (launchStockAvm(app)) {
                StockAvmLaunchResult.Opened -> null
                StockAvmLaunchResult.Missing -> app.getString(R.string.widget_stock_avm_missing)
                StockAvmLaunchResult.HeldOff -> app.getString(R.string.widget_stock_avm_held_off)
                StockAvmLaunchResult.Failed -> app.getString(R.string.widget_stock_avm_failed)
            }
            if (message != null) {
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
            }
        },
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
                .wrapContentHeight(Alignment.CenterVertically),
        ) { contentModifier ->
            Box(
                modifier = contentModifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val valueStyle = calculateResponsiveTextStyle(
                    containerHeight = availableHeight,
                    textType = TextType.VALUE,
                )
                Text(
                    text = STOCK_AVM_WIDGET_CENTER_LABEL,
                    style = valueStyle,
                    color = resolvedTextColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
