package vad.dashing.tbox.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import vad.dashing.tbox.maybeSnapToGrid
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun MainScreenDraggableCornerButton(
    iconKey: String,
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    iconSize: Dp,
    backgroundColor: Color,
    iconTint: Color,
    maxWidthPx: Float,
    maxHeightPx: Float,
    normalizedX: Float,
    normalizedY: Float,
    onSaveNormalized: (Float, Float) -> Unit,
    onClick: () -> Unit,
    onHorizontalSwipe: ((direction: Int) -> Unit)? = null,
    layoutSnapStepPx: Float = 0f,
) {
    val savedState by rememberUpdatedState(Pair(normalizedX, normalizedY))

    val density = LocalDensity.current
    val btnPx = with(density) { iconSize.toPx() }
    val swipeThresholdPx = with(density) { 32.dp.toPx() }

    val maxW = maxWidthPx
    val maxH = maxHeightPx

    var offsetPx by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(normalizedX, normalizedY, maxW, maxH) {
        if (maxW <= 0f || maxH <= 0f) return@LaunchedEffect
        val rangeW = (maxW - btnPx).coerceAtLeast(0f)
        val rangeH = (maxH - btnPx).coerceAtLeast(0f)
        offsetPx = Offset(
            x = (normalizedX * rangeW).coerceIn(0f, rangeW),
            y = (normalizedY * rangeH).coerceIn(0f, rangeH)
        )
    }

    val floatingChrome = LocalFloatingScreenChrome.current
    val chromeKey = remember { Any() }
    if (floatingChrome != null) {
        DisposableEffect(floatingChrome) {
            onDispose { floatingChrome.setPanelBounds(chromeKey, null) }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(offsetPx.x.roundToInt(), offsetPx.y.roundToInt())
                }
                .then(
                    if (floatingChrome != null) {
                        Modifier.onGloballyPositioned { floatingChrome.setPanelBounds(chromeKey, it.boundsInRoot()) }
                    } else {
                        Modifier
                    }
                )
                .size(iconSize)
                .then(
                    if (backgroundColor.alpha > 0) {
                        Modifier.clip(CircleShape).background(backgroundColor)
                    } else {
                        Modifier
                    }
                )
                .clickableWithSound(onClick = onClick)
                .then(
                    if (onHorizontalSwipe != null) {
                        Modifier.pointerInput(swipeThresholdPx) {
                            var totalDx = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalDx = 0f },
                                onHorizontalDrag = { _, dragAmount -> totalDx += dragAmount },
                                onDragEnd = {
                                    if (abs(totalDx) >= swipeThresholdPx) {
                                        onHorizontalSwipe(if (totalDx < 0f) -1 else 1)
                                    }
                                },
                                onDragCancel = { totalDx = 0f },
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .pointerInput(maxW, maxH, btnPx, layoutSnapStepPx) {
                    detectDragGesturesAfterLongPress(
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val rangeW = (maxW - btnPx).coerceAtLeast(0f)
                            val rangeH = (maxH - btnPx).coerceAtLeast(0f)
                            offsetPx = Offset(
                                x = maybeSnapToGrid(offsetPx.x + dragAmount.x, layoutSnapStepPx)
                                    .coerceIn(0f, rangeW),
                                y = maybeSnapToGrid(offsetPx.y + dragAmount.y, layoutSnapStepPx)
                                    .coerceIn(0f, rangeH),
                            )
                        },
                        onDragEnd = {
                            val rangeW = (maxW - btnPx).coerceAtLeast(1f)
                            val rangeH = (maxH - btnPx).coerceAtLeast(1f)
                            onSaveNormalized(
                                (offsetPx.x / rangeW).coerceIn(0f, 1f),
                                (offsetPx.y / rangeH).coerceIn(0f, 1f)
                            )
                        },
                        onDragCancel = {
                            val s = savedState
                            val rangeW = (maxW - btnPx).coerceAtLeast(0f)
                            val rangeH = (maxH - btnPx).coerceAtLeast(0f)
                            offsetPx = Offset(
                                x = (s.first * rangeW).coerceIn(0f, rangeW),
                                y = (s.second * rangeH).coerceIn(0f, rangeH)
                            )
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            CustomizableUiIcon(
                iconKey = iconKey,
                drawableRes = drawableRes,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.fillMaxSize(0.62f),
            )
        }
    }
}
