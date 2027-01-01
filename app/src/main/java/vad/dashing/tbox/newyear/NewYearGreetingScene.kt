package vad.dashing.tbox.newyear

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal object NewYearGreetingTimeline {
    const val CAPTION_START_MS = 4_000L
    const val CAPTION_FULL_MS = 5_000L
    const val FADE_OUT_START_MS = 7_600L
    const val END_MS = 8_000L
    private const val BACKDROP_IN_MS = 300L

    fun captionAlpha(elapsedMs: Long): Float =
        progress(elapsedMs, CAPTION_START_MS, CAPTION_FULL_MS)

    fun backdropAlpha(elapsedMs: Long): Float = progress(elapsedMs, 0L, BACKDROP_IN_MS)

    /** Multiplier for the whole frame. */
    fun sceneAlpha(elapsedMs: Long): Float = 1f - progress(elapsedMs, FADE_OUT_START_MS, END_MS)

    private fun progress(nowMs: Long, fromMs: Long, toMs: Long): Float =
        ((nowMs - fromMs).toFloat() / (toMs - fromMs)).coerceIn(0f, 1f)
}

internal data class NewYearGreetingCue(
    val atMs: Long,
    val sound: NewYearGreetingSound,
    val pan: Float,
)

/** Positions are fractions of the screen width / height. */
private class Firework(
    val launchMs: Long,
    val burstMs: Long,
    val x: Float,
    val y: Float,
    val color: Int,
    val accent: Int,
)

private class Popper(val fireMs: Long, val fromLeft: Boolean)

/** [dx] / [dy] are an initial velocity for popper pieces and a start offset for rain. */
private class Confetti(
    val startMs: Long,
    val x: Float,
    val y: Float,
    val dx: Float,
    val dy: Float,
    val size: Float,
    val spin: Float,
    val phase: Float,
    val color: Int,
)

/**
 * Fireworks, party poppers, confetti and the caption as a pure function of elapsed time.
 * Re-adding the window to restore z-order therefore never restarts the animation, and
 * drawing allocates nothing per frame.
 */
internal class NewYearGreetingScene(captionTitle: String, year: Int) {
    private val title = captionTitle
    private val yearText = year.toString()

    private val fireworks = listOf(
        Firework(100, 700, 0.28f, 0.28f, 0xFFFFD54F.toInt(), 0xFFFF7043.toInt()),
        Firework(700, 1_300, 0.72f, 0.22f, 0xFF4FC3F7.toInt(), 0xFFFFFFFF.toInt()),
        Firework(1_400, 2_000, 0.50f, 0.32f, 0xFFF06292.toInt(), 0xFFFFD54F.toInt()),
        Firework(2_100, 2_700, 0.18f, 0.20f, 0xFF81C784.toInt(), 0xFFFFFFFF.toInt()),
        Firework(2_600, 3_200, 0.82f, 0.30f, 0xFFBA68C8.toInt(), 0xFF4FC3F7.toInt()),
        Firework(3_300, 3_900, 0.38f, 0.18f, 0xFFFF8A65.toInt(), 0xFFFFD54F.toInt()),
        Firework(3_900, 4_500, 0.64f, 0.20f, 0xFFFFD54F.toInt(), 0xFFF06292.toInt()),
    )
    private val poppers = listOf(
        Popper(500, fromLeft = true),
        Popper(1_000, fromLeft = false),
        Popper(2_900, fromLeft = true),
        Popper(3_400, fromLeft = false),
    )
    private val random = Random(SEED)
    private val sparkAngle = FloatArray(SPARKS) {
        (2.0 * PI * it / SPARKS + random.nextDouble(-0.08, 0.08)).toFloat()
    }
    private val sparkSpeed = FloatArray(SPARKS) { 0.45f + 0.55f * random.nextFloat() }
    private val popperPieces: List<Confetti> = poppers.flatMap { popper ->
        List(POPPER_PIECES) { popperPiece(popper) }
    }
    private val rain: List<Confetti> = List(RAIN_PIECES) { rainPiece() }

    val cues: List<NewYearGreetingCue> = buildList {
        fireworks.forEach {
            val pan = it.x * 2f - 1f
            add(NewYearGreetingCue(it.launchMs, NewYearGreetingSound.LAUNCH, pan))
            add(NewYearGreetingCue(it.burstMs, NewYearGreetingSound.BURST, pan))
        }
        poppers.forEach {
            add(
                NewYearGreetingCue(
                    it.fireMs,
                    NewYearGreetingSound.POPPER,
                    if (it.fromLeft) -1f else 1f,
                ),
            )
        }
    }.sortedBy { it.atMs }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val cone = Path()

    fun draw(canvas: Canvas, width: Int, height: Int, elapsedMs: Long) {
        if (width <= 0 || height <= 0 || elapsedMs >= NewYearGreetingTimeline.END_MS) return
        val w = width.toFloat()
        val h = height.toFloat()
        val scene = NewYearGreetingTimeline.sceneAlpha(elapsedMs)
        canvas.drawColor(
            withAlpha(
                Color.BLACK,
                BACKDROP_MAX_ALPHA * NewYearGreetingTimeline.backdropAlpha(elapsedMs) * scene,
            ),
        )
        fireworks.forEach { drawFirework(canvas, it, w, h, elapsedMs, scene) }
        rain.forEach { drawRain(canvas, it, w, h, elapsedMs, scene) }
        popperPieces.forEach { drawPopperPiece(canvas, it, w, h, elapsedMs, scene) }
        drawCone(canvas, fromLeft = true, w, h, elapsedMs, scene)
        drawCone(canvas, fromLeft = false, w, h, elapsedMs, scene)
        drawCaption(canvas, w, h, elapsedMs, scene)
    }

    /** Sparks and confetti pieces that are on screen at [elapsedMs]. */
    fun liveParticles(elapsedMs: Long): Int =
        fireworks.count { elapsedMs in it.burstMs until it.burstMs + SPARK_LIFE_MS } * SPARKS +
            popperPieces.count { elapsedMs in it.startMs until it.startMs + POPPER_LIFE_MS } +
            rain.count { elapsedMs >= it.startMs }

    private fun drawFirework(
        canvas: Canvas,
        firework: Firework,
        w: Float,
        h: Float,
        now: Long,
        scene: Float,
    ) {
        val x = firework.x * w
        val y = firework.y * h
        if (now in firework.launchMs until firework.burstMs) {
            val p = (now - firework.launchMs).toFloat() / (firework.burstMs - firework.launchMs)
            val head = rocketY(p, y, h)
            line.color = withAlpha(firework.accent, 0.9f * scene)
            line.strokeWidth = h * 0.005f
            canvas.drawLine(x, head, x, rocketY((p - 0.12f).coerceAtLeast(0f), y, h), line)
            return
        }
        val age = now - firework.burstMs
        if (age !in 0 until SPARK_LIFE_MS) return
        val life = age.toFloat() / SPARK_LIFE_MS
        if (age < FLASH_MS) {
            val flash = 1f - age.toFloat() / FLASH_MS
            fill.color = withAlpha(Color.WHITE, 0.16f * flash * scene)
            for (ring in 1..FLASH_RINGS) canvas.drawCircle(x, y, h * 0.028f * ring, fill)
        }
        val seconds = age / 1_000f
        val tail = (seconds - SPARK_TAIL_S).coerceAtLeast(0f)
        line.strokeWidth = h * 0.007f * (1f - 0.6f * life)
        for (i in 0 until SPARKS) {
            val reach = h * 0.36f * sparkSpeed[i]
            val cosA = cos(sparkAngle[i])
            val sinA = sin(sparkAngle[i])
            val far = reach * spread(seconds)
            val near = reach * spread(tail)
            line.color = withAlpha(
                if (i % 3 == 0) firework.accent else firework.color,
                (1f - life * life) * scene,
            )
            canvas.drawLine(
                x + cosA * near,
                y + sinA * near + sparkDrop(tail, h),
                x + cosA * far,
                y + sinA * far + sparkDrop(seconds, h),
                line,
            )
        }
    }

    private fun drawPopperPiece(
        canvas: Canvas,
        piece: Confetti,
        w: Float,
        h: Float,
        now: Long,
        scene: Float,
    ) {
        val age = now - piece.startMs
        if (age !in 0 until POPPER_LIFE_MS) return
        val t = age / 1_000f
        val travelled = (1f - exp(-POPPER_DRAG * t)) / POPPER_DRAG
        val x = piece.x * w + piece.dx * h * travelled + sin(t * 3f + piece.phase) * h * 0.008f
        val y = piece.y * h + piece.dy * h * travelled + 0.16f * h * t * t
        val fade = ((POPPER_LIFE_MS - age) / 500f).coerceIn(0f, 1f)
        drawPaper(canvas, piece, x, y, t, h, fade * scene)
    }

    private fun drawRain(
        canvas: Canvas,
        piece: Confetti,
        w: Float,
        h: Float,
        now: Long,
        scene: Float,
    ) {
        val age = now - piece.startMs
        if (age < 0) return
        val t = age / 1_000f
        val y = piece.y * h + piece.dy * h * t
        if (y > h * 1.05f) return
        drawPaper(canvas, piece, piece.x * w + sin(t * 2f + piece.phase) * h * piece.dx, y, t, h, scene)
    }

    private fun drawPaper(
        canvas: Canvas,
        piece: Confetti,
        x: Float,
        y: Float,
        t: Float,
        h: Float,
        alpha: Float,
    ) {
        val half = piece.size * h / 2f
        // The narrowing side imitates a tumbling piece of paper.
        val turn = 0.25f + 0.75f * abs(cos(t * piece.spin + piece.phase))
        fill.color = withAlpha(piece.color, alpha)
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(Math.toDegrees((t * piece.spin * 0.6f + piece.phase).toDouble()).toFloat())
        canvas.drawRect(-half, -half * turn * 0.6f, half, half * turn * 0.6f, fill)
        canvas.restore()
    }

    private fun drawCone(
        canvas: Canvas,
        fromLeft: Boolean,
        w: Float,
        h: Float,
        now: Long,
        scene: Float,
    ) {
        val visible = NewYearGreetingTimeline.backdropAlpha(now) *
            ((CONE_GONE_MS - now) / 600f).coerceIn(0f, 1f)
        if (visible <= 0f) return
        val length = h * 0.16f
        val radius = h * 0.045f
        cone.rewind()
        cone.moveTo(-length * 0.85f, 0f)
        cone.lineTo(length * 0.15f, -radius)
        cone.lineTo(length * 0.15f, radius)
        cone.close()
        canvas.save()
        canvas.translate((if (fromLeft) POPPER_X else 1f - POPPER_X) * w, POPPER_Y * h)
        canvas.rotate(if (fromLeft) -CONE_ANGLE else CONE_ANGLE - 180f)
        fill.color = withAlpha(0xFFFFC107.toInt(), visible * scene)
        canvas.drawPath(cone, fill)
        fill.color = withAlpha(0xFFE53935.toInt(), visible * scene)
        canvas.drawOval(length * 0.12f, -radius, length * 0.18f, radius, fill)
        canvas.restore()
    }

    private fun drawCaption(canvas: Canvas, w: Float, h: Float, now: Long, scene: Float) {
        val alpha = NewYearGreetingTimeline.captionAlpha(now)
        if (alpha <= 0f) return
        var size = min(h * 0.17f, w * 0.1f)
        text.textSize = size
        val measured = text.measureText(title)
        if (measured > w * CAPTION_MAX_WIDTH) size *= w * CAPTION_MAX_WIDTH / measured
        val scale = 0.85f + 0.15f * alpha
        canvas.save()
        canvas.translate(w / 2f, h / 2f)
        canvas.scale(scale, scale)
        drawCaptionLine(canvas, title, 0f, size, Color.WHITE, alpha * scene)
        drawCaptionLine(canvas, yearText, size * 1.45f, size * 1.4f, 0xFFFFD54F.toInt(), alpha * scene)
        canvas.restore()
    }

    private fun drawCaptionLine(
        canvas: Canvas,
        value: String,
        baseline: Float,
        size: Float,
        color: Int,
        alpha: Float,
    ) {
        text.textSize = size
        text.color = withAlpha(Color.BLACK, 0.7f * alpha)
        canvas.drawText(value, size * 0.03f, baseline + size * 0.04f, text)
        text.color = withAlpha(color, alpha)
        canvas.drawText(value, 0f, baseline, text)
    }

    private fun popperPiece(popper: Popper): Confetti {
        val angle = Math.toRadians(CONE_ANGLE + random.nextDouble(-20.0, 20.0))
        val speed = 1.1f + 1.5f * random.nextFloat()
        val side = if (popper.fromLeft) 1f else -1f
        return Confetti(
            startMs = popper.fireMs,
            x = if (popper.fromLeft) POPPER_X else 1f - POPPER_X,
            y = POPPER_Y,
            dx = side * speed * cos(angle).toFloat(),
            dy = -speed * sin(angle).toFloat(),
            size = 0.016f + 0.012f * random.nextFloat(),
            spin = 3f + 5f * random.nextFloat(),
            phase = random.nextFloat() * TWO_PI,
            color = PAPER_COLORS[random.nextInt(PAPER_COLORS.size)],
        )
    }

    private fun rainPiece() = Confetti(
        startMs = 900L + random.nextLong(3_600L),
        x = random.nextFloat(),
        y = -0.05f,
        dx = 0.01f + 0.03f * random.nextFloat(),
        dy = 0.18f + 0.16f * random.nextFloat(),
        size = 0.014f + 0.01f * random.nextFloat(),
        spin = 2f + 4f * random.nextFloat(),
        phase = random.nextFloat() * TWO_PI,
        color = PAPER_COLORS[random.nextInt(PAPER_COLORS.size)],
    )

    private fun rocketY(progress: Float, targetY: Float, h: Float): Float {
        val eased = 1f - (1f - progress) * (1f - progress)
        return h + (targetY - h) * eased
    }

    private fun spread(seconds: Float): Float = 1f - exp(-3.2f * seconds)

    private fun sparkDrop(seconds: Float, h: Float): Float = 0.07f * h * seconds * seconds

    private fun withAlpha(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    private companion object {
        const val SEED = 2027
        const val SPARKS = 44
        const val POPPER_PIECES = 32
        const val RAIN_PIECES = 52
        const val SPARK_LIFE_MS = 1_700L
        const val POPPER_LIFE_MS = 2_800L
        const val FLASH_MS = 180L
        const val FLASH_RINGS = 4
        const val SPARK_TAIL_S = 0.16f
        const val POPPER_DRAG = 2.2f
        const val POPPER_X = 0.06f
        const val POPPER_Y = 0.9f
        const val CONE_ANGLE = 58f
        const val CONE_GONE_MS = 5_600L
        const val BACKDROP_MAX_ALPHA = 0.5f
        const val CAPTION_MAX_WIDTH = 0.86f
        const val TWO_PI = (2 * PI).toFloat()
        val PAPER_COLORS = intArrayOf(
            0xFFE53935.toInt(),
            0xFFFFC107.toInt(),
            0xFF43A047.toInt(),
            0xFF1E88E5.toInt(),
            0xFFEC407A.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFAB47BC.toInt(),
        )
    }
}
