package vad.dashing.camd

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Burns OSD text into the recorder encode surface after the camera frame is drawn.
 * Rebuilds corner bitmaps about once a second (or when settings/telemetry change).
 */
internal class RecorderOsdOverlay {
    private var program = 0
    private var aPos = -1
    private var aUv = -1
    private var uTex = -1
    private val textures = IntArray(RecorderOsdCorner.entries.size)
    private val widths = IntArray(RecorderOsdCorner.entries.size)
    private val heights = IntArray(RecorderOsdCorner.entries.size)
    private var quadPos: FloatBuffer? = null
    private var quadUv: FloatBuffer? = null
    private var lastKey: String = ""
    private var lastBuildMs = 0L

    fun ensureGl() {
        if (program != 0) return
        program = link(VERTEX, FRAGMENT)
        if (program == 0) return
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aUv = GLES20.glGetAttribLocation(program, "aUv")
        uTex = GLES20.glGetUniformLocation(program, "uTex")
        GLES20.glGenTextures(textures.size, textures, 0)
        textures.forEach { tex ->
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        quadPos = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        quadUv = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
            position(0)
        }
    }

    fun release() {
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
        if (textures.any { it != 0 }) {
            GLES20.glDeleteTextures(textures.size, textures, 0)
            textures.fill(0)
        }
        widths.fill(0)
        heights.fill(0)
        lastKey = ""
    }

    /**
     * Draw OSD on top of the current framebuffer (camera frame already drawn).
     * No-op when nothing is enabled or GL failed to init.
     */
    fun draw(
        hub: RecorderOsdHub,
        frameWidth: Int,
        frameHeight: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val settings = hub.settings
        if (!settings.anyEnabled || frameWidth <= 0 || frameHeight <= 0) return
        ensureGl()
        if (program == 0) return
        val lines = hub.stackedLines(nowMs)
        if (lines.isEmpty()) return
        val key = buildKey(settings, lines, nowMs / 1000L)
        if (key != lastKey || nowMs - lastBuildMs >= 1_000L) {
            uploadCorners(settings, lines, frameWidth, frameHeight)
            lastKey = key
            lastBuildMs = nowMs
        }
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(program)
        GLES20.glUniform1i(uTex, 0)
        val uv = quadUv ?: return
        RecorderOsdCorner.entries.forEachIndexed { index, corner ->
            val w = widths[index]
            val h = heights[index]
            if (w <= 0 || h <= 0) return@forEachIndexed
            val pos = cornerNdc(corner, w, h, frameWidth, frameHeight)
            val posBuf = quadPos ?: return
            posBuf.clear()
            posBuf.put(pos)
            posBuf.position(0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[index])
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, posBuf)
            GLES20.glEnableVertexAttribArray(aPos)
            GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 0, uv)
            GLES20.glEnableVertexAttribArray(aUv)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun uploadCorners(
        settings: RecorderOsdSettings,
        lines: Map<RecorderOsdCorner, List<String>>,
        frameWidth: Int,
        frameHeight: Int,
    ) {
        val color = RecorderOsdColors.colorAt(settings.colorIndex)
        val textSize = baseTextSize(frameHeight) * RecorderOsdPrefs.clampScale(settings.textScale)
        RecorderOsdCorner.entries.forEachIndexed { index, corner ->
            val cornerLines = lines[corner].orEmpty()
            if (cornerLines.isEmpty()) {
                widths[index] = 0
                heights[index] = 0
                return@forEachIndexed
            }
            val bitmap = paintBitmap(cornerLines, color, textSize) ?: run {
                widths[index] = 0
                heights[index] = 0
                return@forEachIndexed
            }
            widths[index] = bitmap.width
            heights[index] = bitmap.height
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[index])
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
            bitmap.recycle()
        }
    }

    private fun paintBitmap(lines: List<String>, argb: Int, textSizePx: Float): Bitmap? {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb
            textSize = textSizePx
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = textSizePx
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.STROKE
            strokeWidth = (textSizePx * 0.12f).coerceAtLeast(2f)
        }
        val pad = (textSizePx * 0.35f).toInt().coerceAtLeast(4)
        val lineH = (fill.fontSpacing).toInt().coerceAtLeast(textSizePx.toInt())
        val width = lines.maxOf { fill.measureText(it).toInt() } + pad * 2
        val height = lineH * lines.size + pad * 2
        if (width <= 0 || height <= 0) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)
        var y = pad - fill.fontMetrics.ascent
        lines.forEach { line ->
            canvas.drawText(line, pad.toFloat(), y, stroke)
            canvas.drawText(line, pad.toFloat(), y, fill)
            y += lineH
        }
        return bitmap
    }

    private fun cornerNdc(
        corner: RecorderOsdCorner,
        bitmapW: Int,
        bitmapH: Int,
        frameW: Int,
        frameH: Int,
    ): FloatArray {
        val marginX = (frameW * 0.02f) / frameW * 2f
        val marginY = (frameH * 0.02f) / frameH * 2f
        val w = bitmapW.toFloat() / frameW * 2f
        val h = bitmapH.toFloat() / frameH * 2f
        val left: Float
        val right: Float
        val bottom: Float
        val top: Float
        when (corner) {
            RecorderOsdCorner.NW -> {
                left = -1f + marginX
                right = left + w
                top = 1f - marginY
                bottom = top - h
            }
            RecorderOsdCorner.NE -> {
                right = 1f - marginX
                left = right - w
                top = 1f - marginY
                bottom = top - h
            }
            RecorderOsdCorner.SW -> {
                left = -1f + marginX
                right = left + w
                bottom = -1f + marginY
                top = bottom + h
            }
            RecorderOsdCorner.SE -> {
                right = 1f - marginX
                left = right - w
                bottom = -1f + marginY
                top = bottom + h
            }
        }
        return floatArrayOf(
            left, bottom,
            right, bottom,
            left, top,
            right, top,
        )
    }

    private fun buildKey(
        settings: RecorderOsdSettings,
        lines: Map<RecorderOsdCorner, List<String>>,
        secondBucket: Long,
    ): String = buildString {
        append(settings.colorIndex)
        append('|')
        append(settings.textScale)
        append('|')
        append(secondBucket)
        append('|')
        lines.entries.sortedBy { it.key.ordinal }.forEach { (corner, texts) ->
            append(corner.name)
            append('=')
            append(texts.joinToString("`"))
            append(';')
        }
    }

    private fun baseTextSize(frameHeight: Int): Float =
        (frameHeight * 0.045f).coerceIn(22f, 64f)

    private fun link(vertexSrc: String, fragmentSrc: String): Int {
        val vertex = compile(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        if (vertex == 0 || fragment == 0) return 0
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        if (linked[0] == 0) {
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val VERTEX = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
              vUv = aUv;
              gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """
        private const val FRAGMENT = """
            precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uTex;
            void main() {
              gl_FragColor = texture2D(uTex, vUv);
            }
        """
    }
}
