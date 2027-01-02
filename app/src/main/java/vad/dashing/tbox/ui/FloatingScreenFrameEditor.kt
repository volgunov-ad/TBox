package vad.dashing.tbox.ui

import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull
import vad.dashing.tbox.FloatingScreenFrameEdit
import vad.dashing.tbox.FloatingScreenFrameHandle
import vad.dashing.tbox.PanelPxBounds
import vad.dashing.tbox.R
import vad.dashing.tbox.ui.theme.tboxCaption

private val HandleTouchSize = 72.dp
private val EditFrameColor = Color(0xFF00BCD4)

@Composable
internal fun Modifier.atPxBounds(bounds: PanelPxBounds): Modifier {
    val density = LocalDensity.current
    return offset { IntOffset(bounds.x, bounds.y) }
        .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
}

internal fun floatingScreenHandleAt(bounds: PanelPxBounds, point: Offset, reach: Float): FloatingScreenFrameHandle? {
    val x = point.x - bounds.x
    val y = point.y - bounds.y
    if (x < 0 || y < 0 || x > bounds.width || y > bounds.height) return null
    val left = x < reach
    val right = x > bounds.width - reach
    val top = y < reach
    val bottom = y > bounds.height - reach
    return FloatingScreenFrameHandle.entries.firstOrNull {
        (if (it.left) left else right) && (if (it.top) top else bottom)
    }
}

/** What the finger does after touching down during frame edit. */
internal enum class FloatingScreenFrameTouch { OUTSIDE, HOLD_EXIT, DRAG }

/**
 * Follows the finger that went down. A hold in place ends edit; otherwise the screen moves or resizes,
 * and [onLive] gets every intermediate geometry.
 */
internal suspend fun AwaitPointerEventScope.trackFloatingScreenFrameTouch(
    pointerId: PointerId,
    downPosition: Offset,
    start: FloatingScreenFrameEdit,
    handle: FloatingScreenFrameHandle?,
    holdExitMs: Long,
    onLive: (FloatingScreenFrameEdit) -> Unit,
): Pair<FloatingScreenFrameTouch, FloatingScreenFrameEdit> {
    val from = start.bounds
    var dragged: FloatingScreenFrameEdit? = null
    val held = withTimeoutOrNull(holdExitMs) {
        drag(pointerId) { change ->
            if (dragged == null && (change.position - downPosition).getDistance() <= viewConfiguration.touchSlop) {
                return@drag
            }
            change.consume()
            val delta = change.position - downPosition
            val dx = delta.x.roundToInt()
            val dy = delta.y.roundToInt()
            val next = if (handle == null) start.moved(from, dx, dy) else start.resized(from, handle, dx, dy)
            dragged = next
            onLive(next)
        }
        true
    }
    val result = dragged
    return when {
        held == null && result == null -> FloatingScreenFrameTouch.HOLD_EXIT to start
        result != null -> FloatingScreenFrameTouch.DRAG to result
        else -> FloatingScreenFrameTouch.DRAG to start
    }
}

/**
 * Frame over a full-display window. A tap outside the frame, a hold in place or «Готово» ends edit.
 * [onPreview] shows geometry during a gesture; [onCommit] saves it when the finger lifts.
 */
@Composable
internal fun FloatingScreenFrameEditor(
    edit: FloatingScreenFrameEdit,
    holdExitMs: Long,
    onPreview: (FloatingScreenFrameEdit?) -> Unit,
    onCommit: (FloatingScreenFrameEdit) -> Unit,
    onDone: () -> Unit,
) {
    val latest by rememberUpdatedState(edit)
    val latestPreview by rememberUpdatedState(onPreview)
    val latestCommit by rememberUpdatedState(onCommit)
    val latestDone by rememberUpdatedState(onDone)
    var live by remember { mutableStateOf<FloatingScreenFrameEdit?>(null) }
    val shown = live ?: edit
    val frame = shown.bounds

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(holdExitMs) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val start = latest
                    val from = start.bounds
                    val inside = down.position.x >= from.x && down.position.x <= from.x + from.width &&
                        down.position.y >= from.y && down.position.y <= from.y + from.height
                    if (!inside) {
                        // Swallow the rest of the tap so it does not reach the app under the screen.
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                        }
                        latestDone()
                        return@awaitEachGesture
                    }
                    val reach = minOf(HandleTouchSize.toPx(), minOf(from.width, from.height) / 3f)
                    val handle = floatingScreenHandleAt(from, down.position, reach)
                    val (touch, result) = trackFloatingScreenFrameTouch(
                        pointerId = down.id,
                        downPosition = down.position,
                        start = start,
                        handle = handle,
                        holdExitMs = holdExitMs,
                        onLive = {
                            live = it
                            latestPreview(it)
                        },
                    )
                    live = null
                    latestPreview(null)
                    when (touch) {
                        FloatingScreenFrameTouch.HOLD_EXIT -> latestDone()
                        FloatingScreenFrameTouch.DRAG -> if (result != start) latestCommit(result)
                        FloatingScreenFrameTouch.OUTSIDE -> Unit
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .atPxBounds(frame)
                .border(2.dp, EditFrameColor),
        ) {
            FloatingScreenFrameHandle.entries.forEach { handle ->
                Box(
                    modifier = Modifier
                        .align(
                            when (handle) {
                                FloatingScreenFrameHandle.TOP_LEFT -> Alignment.TopStart
                                FloatingScreenFrameHandle.TOP_RIGHT -> Alignment.TopEnd
                                FloatingScreenFrameHandle.BOTTOM_LEFT -> Alignment.BottomStart
                                FloatingScreenFrameHandle.BOTTOM_RIGHT -> Alignment.BottomEnd
                            },
                        )
                        .padding(6.dp)
                        .size(28.dp)
                        .background(EditFrameColor, CircleShape)
                        .border(2.dp, Color.White, CircleShape),
                )
            }
            Text(
                text = "${frame.width}×${frame.height}  (${frame.x}, ${frame.y})",
                style = MaterialTheme.typography.tboxCaption,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FloatingScreenFrameButton(
                    text = stringResource(R.string.floating_screen_fullscreen_title),
                    primary = shown.fullscreen,
                    onClick = {
                        val next = latest.withFullscreen(!latest.fullscreen)
                        if (next != latest) latestCommit(next)
                    },
                )
                FloatingScreenFrameButton(stringResource(R.string.floating_screen_frame_done), primary = true, onClick = onDone)
            }
        }
    }
}

@Composable
internal fun FloatingScreenFrameButton(
    text: String,
    primary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = rememberWrappedOnClick(onClick),
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (primary) colors.primary else colors.surface,
        contentColor = if (primary) colors.onPrimary else colors.onSurface,
        shadowElevation = 4.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.tboxCaption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}
