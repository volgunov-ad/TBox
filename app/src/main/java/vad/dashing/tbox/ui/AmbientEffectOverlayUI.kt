package vad.dashing.tbox.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import vad.dashing.tbox.AMBIENT_EFFECT_FOG_RADIUS_BASE_MIN
import vad.dashing.tbox.AMBIENT_EFFECT_FOG_RADIUS_BASE_SPAN
import vad.dashing.tbox.AmbientEffectDisplaySnapshot
import vad.dashing.tbox.AmbientEffectKind
import vad.dashing.tbox.ambientEffectFogParticleRadius
import vad.dashing.tbox.ambientEffectFrameIntervalNs
import vad.dashing.tbox.ambientEffectParticleCount
import vad.dashing.tbox.ambientEffectSizeScale
import vad.dashing.tbox.ambientEffectSpeedScale
import vad.dashing.tbox.normalizeAmbientEffectDensity
import vad.dashing.tbox.normalizeAmbientEffectFps
import vad.dashing.tbox.normalizeAmbientEffectOpacity
import vad.dashing.tbox.normalizeAmbientEffectSize
import vad.dashing.tbox.normalizeAmbientEffectSpeed

@Composable
fun AmbientEffectOverlayUI(snapshot: AmbientEffectDisplaySnapshot) {
    val opacity = normalizeAmbientEffectOpacity(snapshot.opacity)
    val density = normalizeAmbientEffectDensity(snapshot.densityPercent)
    val fps = normalizeAmbientEffectFps(snapshot.fps)
    val speed = normalizeAmbientEffectSpeed(snapshot.speedPercent)
    val size = normalizeAmbientEffectSize(snapshot.sizePercent)
    val engine = remember(snapshot.effect, density, speed, size) {
        AmbientEffectEngine(snapshot.effect, density, speed, size)
    }
    var frameNanos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(snapshot.effect, density, fps, speed, size) {
        val intervalNs = ambientEffectFrameIntervalNs(fps)
        val intervalMs = (intervalNs / 1_000_000L).coerceAtLeast(1L)
        var last = 0L
        while (true) {
            val frameStart = System.nanoTime()
            withFrameNanos { now ->
                val dt = if (last == 0L) {
                    intervalNs / 1_000_000_000f
                } else {
                    ((now - last) / 1_000_000_000f).coerceIn(0.008f, 0.12f)
                }
                last = now
                engine.step(dt)
                frameNanos = now
            }
            val elapsedMs = (System.nanoTime() - frameStart) / 1_000_000L
            delay((intervalMs - elapsedMs).coerceAtLeast(1L))
        }
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        // Read frameNanos so the canvas invalidates only when a capped frame is due.
        frameNanos
        engine.draw(this, opacity)
    }
}

private class AmbientParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var size: Float,
    var rot: Float,
    var spin: Float,
    var phase: Float,
    var color: Color,
    var extra: Float = 0f,
)

private class AmbientEffectEngine(
    private val kind: AmbientEffectKind,
    private val densityPercent: Int,
    speedPercent: Int,
    private val sizePercent: Int,
) {
    private val speedScale = ambientEffectSpeedScale(speedPercent)
    private val sizeScale = ambientEffectSizeScale(sizePercent)
    private val rng = Random(kind.ordinal * 31 + 7)
    private val particles = ArrayList<AmbientParticle>()
    /** Reused by petals/hearts so draw does not allocate a Path every frame. */
    private val scratchPath = Path()
    private var width = 1f
    private var height = 1f
    private var time = 0f
    private var spawned = false

    fun step(dt: Float) {
        val motionDt = dt * speedScale
        time += motionDt
        particles.forEach { p ->
            p.phase += motionDt
            p.rot += p.spin * motionDt
            when (kind) {
                AmbientEffectKind.SNOW,
                AmbientEffectKind.LEAVES,
                AmbientEffectKind.PETALS,
                -> {
                    p.x += (p.vx + sin(p.phase * 1.4f) * 18f) * motionDt
                    p.y += p.vy * motionDt
                }
                AmbientEffectKind.RAIN -> {
                    p.x += p.vx * motionDt
                    p.y += p.vy * motionDt
                }
                AmbientEffectKind.BUTTERFLIES,
                AmbientEffectKind.FIREFLIES,
                AmbientEffectKind.HEARTS,
                -> {
                    p.x += (p.vx + sin(p.phase * p.extra) * 22f) * motionDt
                    p.y += (p.vy + cos(p.phase * (p.extra * 0.7f)) * 16f) * motionDt
                }
                AmbientEffectKind.BUBBLES -> {
                    p.x += (p.vx + sin(p.phase * 1.8f) * 10f) * motionDt
                    p.y += p.vy * motionDt
                }
                AmbientEffectKind.SPARKS -> {
                    p.vy += 80f * motionDt
                    p.x += p.vx * motionDt
                    p.y += p.vy * motionDt
                    p.extra = (p.extra - motionDt * 0.7f).coerceAtLeast(0f)
                }
                AmbientEffectKind.FOG -> {
                    p.x += p.vx * motionDt
                    p.y += p.vy * motionDt
                }
                AmbientEffectKind.STARS -> {
                    // Twinkle only; phase already advances with motion speed.
                }
            }
            wrap(p)
        }
        if (kind == AmbientEffectKind.SPARKS) {
            particles.removeAll { it.extra <= 0f || it.y > height + 40f }
            if (particles.size < particleCount()) spawnSparks(particleCount() - particles.size)
        }
    }

    fun draw(scope: DrawScope, opacity: Float) {
        val w = scope.size.width
        val h = scope.size.height
        if (w != width || h != height || !spawned) {
            width = w.coerceAtLeast(1f)
            height = h.coerceAtLeast(1f)
            respawn()
        }
        particles.forEach { p ->
            when (kind) {
                AmbientEffectKind.SNOW -> drawSnow(scope, p, opacity)
                AmbientEffectKind.BUTTERFLIES -> drawButterfly(scope, p, opacity)
                AmbientEffectKind.RAIN -> drawRain(scope, p, opacity)
                AmbientEffectKind.LEAVES -> drawLeaf(scope, p, opacity)
                AmbientEffectKind.FIREFLIES -> drawFirefly(scope, p, opacity)
                AmbientEffectKind.BUBBLES -> drawBubble(scope, p, opacity)
                AmbientEffectKind.SPARKS -> drawSpark(scope, p, opacity)
                AmbientEffectKind.FOG -> drawFog(scope, p, opacity)
                AmbientEffectKind.STARS -> drawStar(scope, p, opacity)
                AmbientEffectKind.PETALS -> drawPetal(scope, p, opacity, scratchPath)
                AmbientEffectKind.HEARTS -> drawHeart(scope, p, opacity, scratchPath)
            }
        }
    }

    private fun respawn() {
        particles.clear()
        spawned = true
        repeat(particleCount()) { i ->
            particles += spawnOne(i, initial = true)
        }
    }

    private fun spawnSparks(count: Int) {
        repeat(count.coerceAtLeast(0)) { i ->
            particles += spawnOne(i, initial = false)
        }
    }

    private fun particleCount(): Int = ambientEffectParticleCount(kind, densityPercent)

    private fun spawnOne(index: Int, initial: Boolean): AmbientParticle {
        val x = rng.nextFloat() * width
        val y = if (initial) rng.nextFloat() * height else when (kind) {
            AmbientEffectKind.BUBBLES -> height + rng.nextFloat() * 40f
            AmbientEffectKind.SPARKS -> height * (0.35f + rng.nextFloat() * 0.5f)
            else -> -rng.nextFloat() * 40f
        }
        val particle = when (kind) {
            AmbientEffectKind.SNOW -> AmbientParticle(
                x, y, vx = rng.nextFloat() * 12f - 6f, vy = 28f + rng.nextFloat() * 36f,
                size = 3.5f + rng.nextFloat() * 5.5f, rot = rng.nextFloat() * 360f,
                spin = rng.nextFloat() * 40f - 20f, phase = rng.nextFloat() * 6f,
                color = Color.White,
            )
            AmbientEffectKind.BUTTERFLIES -> AmbientParticle(
                x, y, vx = rng.nextFloat() * 50f - 25f, vy = rng.nextFloat() * 24f - 8f,
                size = 10f + rng.nextFloat() * 10f, rot = rng.nextFloat() * 40f - 20f,
                spin = rng.nextFloat() * 20f - 10f, phase = rng.nextFloat() * 6f,
                color = butterflyColor(index), extra = 2.2f + rng.nextFloat(),
            )
            AmbientEffectKind.RAIN -> AmbientParticle(
                x, y, vx = -40f - rng.nextFloat() * 20f, vy = 420f + rng.nextFloat() * 180f,
                size = 10f + rng.nextFloat() * 10f, rot = -18f, spin = 0f, phase = 0f,
                color = Color(0xFF9EC9FF),
            )
            AmbientEffectKind.LEAVES -> AmbientParticle(
                x, y, vx = rng.nextFloat() * 20f - 10f, vy = 36f + rng.nextFloat() * 40f,
                size = 9f + rng.nextFloat() * 10f, rot = rng.nextFloat() * 360f,
                spin = rng.nextFloat() * 80f - 40f, phase = rng.nextFloat() * 6f,
                color = leafColor(index),
            )
            AmbientEffectKind.FIREFLIES -> AmbientParticle(
                x, y, vx = rng.nextFloat() * 18f - 9f, vy = rng.nextFloat() * 14f - 7f,
                size = 3.5f + rng.nextFloat() * 3f, rot = 0f, spin = 0f,
                phase = rng.nextFloat() * 6f, color = Color(0xFFFFF3A0),
                extra = 1.6f + rng.nextFloat(),
            )
            AmbientEffectKind.BUBBLES -> AmbientParticle(
                x, y, vx = rng.nextFloat() * 10f - 5f, vy = -(30f + rng.nextFloat() * 40f),
                size = 8f + rng.nextFloat() * 16f, rot = 0f, spin = 0f,
                phase = rng.nextFloat() * 6f, color = Color(0xFFD7F3FF),
            )
            AmbientEffectKind.SPARKS -> AmbientParticle(
                x = width * (0.2f + rng.nextFloat() * 0.6f),
                y = if (initial) rng.nextFloat() * height else height * (0.55f + rng.nextFloat() * 0.3f),
                vx = rng.nextFloat() * 160f - 80f, vy = -(80f + rng.nextFloat() * 140f),
                size = 2.5f + rng.nextFloat() * 3.5f, rot = rng.nextFloat() * 360f,
                spin = rng.nextFloat() * 180f, phase = rng.nextFloat() * 6f,
                color = sparkColor(index), extra = 0.6f + rng.nextFloat() * 0.8f,
            )
            AmbientEffectKind.FOG -> AmbientParticle(
                x, rng.nextFloat() * height, vx = 8f + rng.nextFloat() * 12f,
                vy = rng.nextFloat() * 4f - 2f,
                size = AMBIENT_EFFECT_FOG_RADIUS_BASE_MIN +
                    rng.nextFloat() * AMBIENT_EFFECT_FOG_RADIUS_BASE_SPAN,
                rot = 0f, spin = 0f, phase = rng.nextFloat() * 6f,
                color = Color(0xFFDDE6F0),
            )
            AmbientEffectKind.STARS -> AmbientParticle(
                x, y, vx = 0f, vy = 0f, size = 1.4f + rng.nextFloat() * 2.2f,
                rot = 0f, spin = 0f, phase = rng.nextFloat() * 12f,
                color = Color.White, extra = 0.015f + rng.nextFloat() * 0.03f,
            )
            AmbientEffectKind.PETALS -> AmbientParticle(
                x, y, vx = rng.nextFloat() * 16f - 8f, vy = 30f + rng.nextFloat() * 34f,
                size = 7f + rng.nextFloat() * 8f, rot = rng.nextFloat() * 360f,
                spin = rng.nextFloat() * 70f - 35f, phase = rng.nextFloat() * 6f,
                color = if (index % 2 == 0) Color(0xFFFFB7C5) else Color(0xFFFF8FAB),
            )
            AmbientEffectKind.HEARTS -> AmbientParticle(
                x, y, vx = rng.nextFloat() * 16f - 8f, vy = rng.nextFloat() * 12f - 10f,
                size = 8f + rng.nextFloat() * 10f, rot = rng.nextFloat() * 20f - 10f,
                spin = rng.nextFloat() * 16f - 8f, phase = rng.nextFloat() * 6f,
                color = if (index % 3 == 0) Color(0xFFFF5A7A) else Color(0xFFFF8AA0),
                extra = 1.4f + rng.nextFloat(),
            )
        }
        particle.size = if (kind == AmbientEffectKind.FOG) {
            ambientEffectFogParticleRadius(particle.size, sizePercent)
        } else {
            particle.size * sizeScale
        }
        return particle
    }

    private fun wrap(p: AmbientParticle) {
        val margin = p.size + 24f
        if (kind == AmbientEffectKind.STARS) return
        if (kind == AmbientEffectKind.FOG) {
            if (p.x - p.size > width) p.x = -p.size
            if (p.y < -p.size) p.y = height + p.size
            if (p.y > height + p.size) p.y = -p.size
            return
        }
        if (p.y > height + margin) {
            p.y = -margin
            p.x = rng.nextFloat() * width
        }
        if (p.y < -margin) {
            p.y = height + margin
            p.x = rng.nextFloat() * width
        }
        if (p.x > width + margin) p.x = -margin
        if (p.x < -margin) p.x = width + margin
    }

    private fun butterflyColor(index: Int): Color {
        val palette = arrayOf(
            Color(0xFFFFC857), Color(0xFFFF6B6B), Color(0xFF7BDFF2),
            Color(0xFFB388FF), Color(0xFFFF9F1C), Color(0xFF80ED99),
        )
        return palette[index % palette.size]
    }

    private fun leafColor(index: Int): Color {
        val palette = arrayOf(
            Color(0xFFD97706), Color(0xFFB45309), Color(0xFFCA8A04), Color(0xFF9A3412),
        )
        return palette[index % palette.size]
    }

    private fun sparkColor(index: Int): Color {
        val palette = arrayOf(
            Color(0xFFFFF1A8), Color(0xFFFF8FAB), Color(0xFF80ED99),
            Color(0xFF7BDFF2), Color(0xFFFFC857), Color.White,
        )
        return palette[index % palette.size]
    }
}

private fun drawSnow(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    val c = p.color.copy(alpha = 0.9f * opacity)
    val r = p.size
    scope.drawCircle(c, r * 0.35f, Offset(p.x, p.y))
    for (i in 0 until 6) {
        val a = p.rot * (PI.toFloat() / 180f) + i * (PI.toFloat() / 3f)
        scope.drawLine(
            color = c,
            start = Offset(p.x, p.y),
            end = Offset(p.x + cos(a) * r, p.y + sin(a) * r),
            strokeWidth = 1.6f,
            cap = StrokeCap.Round,
        )
    }
}

private fun drawButterfly(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    val flap = 0.45f + 0.55f * ((sin(p.phase * 10f) + 1f) / 2f)
    val c = p.color.copy(alpha = 0.9f * opacity)
    scope.rotate(p.rot, Offset(p.x, p.y)) {
        drawOval(c, Offset(p.x - p.size * flap, p.y - p.size * 0.45f), Size(p.size * flap, p.size * 0.9f))
        drawOval(c, Offset(p.x, p.y - p.size * 0.45f), Size(p.size * flap, p.size * 0.9f))
        drawOval(
            Color(0xFF3F2A1D).copy(alpha = 0.85f * opacity),
            Offset(p.x - 1.4f, p.y - p.size * 0.35f),
            Size(2.8f, p.size * 0.8f),
        )
    }
}

private fun drawRain(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    scope.drawLine(
        color = p.color.copy(alpha = 0.7f * opacity),
        start = Offset(p.x, p.y),
        end = Offset(p.x + p.vx * 0.03f, p.y + p.size),
        strokeWidth = 2.2f,
        cap = StrokeCap.Round,
    )
}

private fun drawLeaf(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    scope.rotate(p.rot, Offset(p.x, p.y)) {
        drawOval(
            p.color.copy(alpha = 0.88f * opacity),
            Offset(p.x - p.size * 0.35f, p.y - p.size),
            Size(p.size * 0.7f, p.size * 1.8f),
        )
    }
}

private fun drawFirefly(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    val glow = 0.35f + 0.65f * ((sin(p.phase * 3.2f) + 1f) / 2f)
    scope.drawCircle(p.color.copy(alpha = 0.25f * glow * opacity), p.size * 2.4f, Offset(p.x, p.y))
    scope.drawCircle(p.color.copy(alpha = 0.95f * glow * opacity), p.size, Offset(p.x, p.y))
}

private fun drawBubble(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    scope.drawCircle(
        color = p.color.copy(alpha = 0.55f * opacity),
        radius = p.size,
        center = Offset(p.x, p.y),
        style = Stroke(width = 2f),
    )
    scope.drawCircle(
        Color.White.copy(alpha = 0.45f * opacity),
        p.size * 0.18f,
        Offset(p.x - p.size * 0.3f, p.y - p.size * 0.3f),
    )
}

private fun drawSpark(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    val a = (p.extra.coerceIn(0f, 1f)) * opacity
    scope.rotate(p.rot, Offset(p.x, p.y)) {
        drawRect(
            p.color.copy(alpha = a),
            Offset(p.x - p.size * 0.4f, p.y - p.size),
            Size(p.size * 0.8f, p.size * 2f),
        )
    }
}

private fun drawFog(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    scope.drawCircle(p.color.copy(alpha = 0.16f * opacity), p.size, Offset(p.x, p.y))
    scope.drawCircle(p.color.copy(alpha = 0.10f * opacity), p.size * 0.7f, Offset(p.x + p.size * 0.2f, p.y))
}

private fun drawStar(scope: DrawScope, p: AmbientParticle, opacity: Float) {
    val twinkleWindow = ((sin(p.phase * 0.35f) + 1f) / 2f)
    val rare = if (twinkleWindow > 1f - p.extra * 8f) 1f else 0.35f + 0.25f * twinkleWindow
    scope.drawCircle(p.color.copy(alpha = rare * opacity), p.size, Offset(p.x, p.y))
}

private fun drawPetal(scope: DrawScope, p: AmbientParticle, opacity: Float, path: Path) {
    path.reset()
    path.moveTo(p.x, p.y - p.size)
    path.quadraticTo(p.x + p.size * 0.7f, p.y, p.x, p.y + p.size)
    path.quadraticTo(p.x - p.size * 0.7f, p.y, p.x, p.y - p.size)
    path.close()
    scope.rotate(p.rot, Offset(p.x, p.y)) {
        drawPath(path, p.color.copy(alpha = 0.88f * opacity))
    }
}

private fun drawHeart(scope: DrawScope, p: AmbientParticle, opacity: Float, path: Path) {
    val s = p.size
    path.reset()
    path.moveTo(p.x, p.y + s * 0.7f)
    path.cubicTo(p.x - s * 1.3f, p.y - s * 0.1f, p.x - s * 0.6f, p.y - s, p.x, p.y - s * 0.35f)
    path.cubicTo(p.x + s * 0.6f, p.y - s, p.x + s * 1.3f, p.y - s * 0.1f, p.x, p.y + s * 0.7f)
    path.close()
    scope.rotate(p.rot, Offset(p.x, p.y)) {
        drawPath(path, p.color.copy(alpha = 0.9f * opacity))
    }
}
