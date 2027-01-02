package vad.dashing.tbox.ui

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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import vad.dashing.tbox.FloatingScreenFrameEdit
import vad.dashing.tbox.FloatingScreenFrameHandle
import vad.dashing.tbox.PanelPxBounds
import vad.dashing.tbox.R
import vad.dashing.tbox.ui.theme.tboxCaption

private val HandleTouchSize = 72.dp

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

/**
 * Frame over a full-display window. [edit] changes only on release, so the content below is
 * laid out once per gesture.
 */
@Composable
internal fun FloatingScreenFrameEditor(
    edit: FloatingScreenFrameEdit,
    onChange: (FloatingScreenFrameEdit) -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val latest by rememberUpdatedState(edit)
    val latestOnChange by rememberUpdatedState(onChange)
    var dragged by remember { mutableStateOf<FloatingScreenFrameEdit?>(null) }
    val frame = (dragged ?: edit).bounds
    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = latest
                    val from = start.bounds
                    val inside = down.position.x >= from.x && down.position.x <= from.x + from.width &&
                        down.position.y >= from.y && down.position.y <= from.y + from.height
                    if (!inside) return@awaitEachGesture
                    down.consume()
                    val reach = minOf(HandleTouchSize.toPx(), minOf(from.width, from.height) / 3f)
                    val handle = floatingScreenHandleAt(from, down.position, reach)
                    val finished = drag(down.id) { change ->
                        change.consume()
                        val delta = change.position - down.position
                        val dx = delta.x.roundToInt()
                        val dy = delta.y.roundToInt()
                        dragged = if (handle == null) start.moved(from, dx, dy) else start.resized(from, handle, dx, dy)
                    }
                    val result = dragged
                    dragged = null
                    if (finished && result != null) latestOnChange(result)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .atPxBounds(frame)
                .background(Color.Black.copy(alpha = 0.35f))
                .border(3.dp, accent),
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
                        .background(accent, CircleShape)
                        .border(2.dp, Color.White, CircleShape),
                )
            }
            Text(
                text = "${frame.width}×${frame.height}  (${frame.x}, ${frame.y})",
                style = MaterialTheme.typography.tboxCaption,
                color = Color.White,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            )
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FloatingScreenFrameButton(stringResource(R.string.floating_screen_frame_done), primary = true, onClick = onDone)
                FloatingScreenFrameButton(stringResource(R.string.action_cancel), primary = false, onClick = onCancel)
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
