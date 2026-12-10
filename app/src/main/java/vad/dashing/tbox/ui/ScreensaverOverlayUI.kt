package vad.dashing.tbox.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import vad.dashing.tbox.ScreensaverClockMode
import vad.dashing.tbox.ScreensaverDismissMode
import vad.dashing.tbox.ScreensaverDisplaySnapshot
import vad.dashing.tbox.normalizeScreensaverClockSizeScale

@Composable
fun ScreensaverOverlayUI(
    snapshot: ScreensaverDisplaySnapshot,
    bgImageFile: File?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = Color(snapshot.bgColor)
    val clockColor = Color(snapshot.clockColor)
    val clockScale = normalizeScreensaverClockSizeScale(snapshot.clockSizeScale)
    val bgBitmap = remember(bgImageFile?.absolutePath, bgImageFile?.length()) {
        resolveScreensaverBgBitmap(bgImageFile)
    }
    var tickMinute by remember { mutableLongStateOf(System.currentTimeMillis() / 60_000L) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            val nextMinute = ((now / 60_000L) + 1L) * 60_000L
            delay((nextMinute - now).coerceAtLeast(250L))
            tickMinute = System.currentTimeMillis() / 60_000L
        }
    }
    val calendar = remember(tickMinute) {
        Calendar.getInstance().apply { timeInMillis = tickMinute * 60_000L }
    }
    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    val minute = calendar.get(Calendar.MINUTE)
    val dismissMode = snapshot.dismissMode
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(dismissMode) {
                when (dismissMode) {
                    ScreensaverDismissMode.SINGLE ->
                        detectTapGestures(onTap = { onDismiss() })
                    ScreensaverDismissMode.DOUBLE ->
                        detectTapGestures(onDoubleTap = { onDismiss() })
                    ScreensaverDismissMode.LONG_PRESS ->
                        detectTapGestures(onLongPress = { onDismiss() })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        when (snapshot.clockMode) {
            ScreensaverClockMode.NONE -> Unit
            ScreensaverClockMode.DIGITAL -> {
                Text(
                    text = String.format(Locale.US, "%02d:%02d", hour, minute),
                    color = clockColor,
                    fontSize = (96f * clockScale).sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            ScreensaverClockMode.ANALOG -> {
                AnalogClockFace(
                    hour = hour,
                    minute = minute,
                    color = clockColor,
                    scale = clockScale,
                )
            }
        }
    }
}

@Composable
private fun AnalogClockFace(
    hour: Int,
    minute: Int,
    color: Color,
    scale: Float,
) {
    val sizeDp = (280f * scale).dp
    Canvas(modifier = Modifier.size(sizeDp)) {
        val radius = min(size.width, size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val stroke = (radius * 0.035f).coerceAtLeast(2f)
        drawCircle(
            color = color,
            radius = radius * 0.98f,
            center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val outer = Offset(
                (center.x + cos(angle) * radius * 0.92f).toFloat(),
                (center.y + sin(angle) * radius * 0.92f).toFloat(),
            )
            val inner = Offset(
                (center.x + cos(angle) * radius * 0.78f).toFloat(),
                (center.y + sin(angle) * radius * 0.78f).toFloat(),
            )
            drawLine(
                color = color,
                start = inner,
                end = outer,
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        val minuteAngle = Math.toRadians((minute * 6 - 90).toDouble())
        val hourAngle = Math.toRadians((((hour % 12) + minute / 60f) * 30 - 90).toDouble())
        drawLine(
            color = color,
            start = center,
            end = Offset(
                (center.x + cos(hourAngle) * radius * 0.5f).toFloat(),
                (center.y + sin(hourAngle) * radius * 0.5f).toFloat(),
            ),
            strokeWidth = stroke * 1.8f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = center,
            end = Offset(
                (center.x + cos(minuteAngle) * radius * 0.72f).toFloat(),
                (center.y + sin(minuteAngle) * radius * 0.72f).toFloat(),
            ),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawCircle(color = color, radius = stroke * 1.2f, center = center)
    }
}

private fun resolveScreensaverBgBitmap(
    file: File?,
): androidx.compose.ui.graphics.ImageBitmap? {
    if (file == null || !file.isFile || file.length() <= 0L) return null
    val bitmap = runCatching {
        BitmapFactory.decodeFile(file.absolutePath)
    }.getOrNull() ?: return null
    return bitmap.asImageBitmap()
}
