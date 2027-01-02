package vad.dashing.camd

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

internal data class SnapRawFrame(
    val width: Int,
    val height: Int,
    val seq: Int,
    val pixels: ByteBuffer,
)

internal data class SnapJpeg(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
)

internal data class SnapLook(
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val crop: CamdCrop = CamdCrop.IDENTITY,
    val lens: CamdLensCorrection = CamdLensCorrection.IDENTITY,
    val stockView: CamdStockView? = null,
)

/**
 * Off-screen UYVY → JPEG using the same shaders as the overlay window.
 * One EGL pbuffer context per SNAP burst. [AhbFrameTexture] is unused: stills
 * are rare, so frames are uploaded with glTexImage2D.
 */
internal class SnapRenderer : SnapEncoder {
    override fun open() = openContext()

    override fun encode(frame: SnapRawFrame, look: SnapLook): SnapJpeg {
        val bitmap = renderBitmap(frame, look)
        val out = ByteArrayOutputStream()
        val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, SnapLimits.JPEG_QUALITY, out)
        val width = bitmap.width
        val height = bitmap.height
        bitmap.recycle()
        if (!ok) throw SnapStoreException("encode_failed")
        return SnapJpeg(out.toByteArray(), width, height)
    }

    override fun close() = closeContext()

    /** Same off-screen draw as [encode], without JPEG. Caller owns the bitmap. */
    fun renderBitmap(frame: SnapRawFrame, look: SnapLook): Bitmap {
        openContext()
        val size = SnapGeometry.outputSize(frame.width, frame.height, look.crop, look.rotation)
        ensureSurface(size.width, size.height)
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            throw SnapStoreException("encode_failed")
        }
        upload(frame)
        draw(frame, look, size)
        val rgba = ByteBuffer.allocateDirect(size.width * size.height * 4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(0, 0, size.width, size.height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba)
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size.width * size.height)
        rgba.position(0)
        // glReadPixels is bottom-up.
        for (y in 0 until size.height) {
            val srcY = size.height - 1 - y
            for (x in 0 until size.width) {
                val i = (srcY * size.width + x) * 4
                val r = rgba.get(i).toInt() and 0xff
                val g = rgba.get(i + 1).toInt() and 0xff
                val b = rgba.get(i + 2).toInt() and 0xff
                pixels[y * size.width + x] = (0xff shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        bitmap.setPixels(pixels, 0, size.width, 0, 0, size.width, size.height)
        return bitmap
    }

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var texture = 0
    private var surfaceW = 0
    private var surfaceH = 0
    private var uploadedW = 0
    private var uploadedH = 0

    private fun openContext() {
        if (display != EGL14.EGL_NO_DISPLAY) return
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) throw SnapStoreException("encode_failed")
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            throw SnapStoreException("encode_failed")
        }
        val config = chooseConfig(display) ?: throw SnapStoreException("encode_failed")
        context = EGL14.eglCreateContext(
            display,
            config,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
            0,
        )
        if (context == null || context == EGL14.EGL_NO_CONTEXT) {
            throw SnapStoreException("encode_failed")
        }
        // Placeholder 16×16; resized on the first frame.
        surface = createPbuffer(display, config, 16, 16)
        if (surface == EGL14.EGL_NO_SURFACE) throw SnapStoreException("encode_failed")
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            throw SnapStoreException("encode_failed")
        }
        program = buildProgram()
        if (program == 0) throw SnapStoreException("encode_failed")
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        texture = textures[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        surfaceW = 16
        surfaceH = 16
    }

    private fun closeContext() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        runCatching {
            EGL14.eglMakeCurrent(display, surface, surface, context)
            if (texture != 0) GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
            if (program != 0) GLES20.glDeleteProgram(program)
        }
        runCatching {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        }
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglTerminate(display)
        display = EGL14.EGL_NO_DISPLAY
        context = EGL14.EGL_NO_CONTEXT
        surface = EGL14.EGL_NO_SURFACE
        program = 0
        texture = 0
        uploadedW = 0
        uploadedH = 0
    }

    private fun ensureSurface(width: Int, height: Int) {
        if (width == surfaceW && height == surfaceH && surface != EGL14.EGL_NO_SURFACE) return
        val config = chooseConfig(display) ?: throw SnapStoreException("encode_failed")
        val next = createPbuffer(display, config, width, height)
        if (next == EGL14.EGL_NO_SURFACE) throw SnapStoreException("encode_failed")
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        surface = next
        surfaceW = width
        surfaceH = height
        uploadedW = 0
        uploadedH = 0
    }

    private fun upload(frame: SnapRawFrame) {
        val upload = frame.pixels.duplicate().order(ByteOrder.nativeOrder())
        upload.position(0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        if (uploadedW != frame.width || uploadedH != frame.height) {
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                GLES20.GL_RGBA,
                frame.width / 2,
                frame.height,
                0,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                upload,
            )
            uploadedW = frame.width
            uploadedH = frame.height
        } else {
            GLES20.glTexSubImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                0,
                0,
                frame.width / 2,
                frame.height,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                upload,
            )
        }
    }

    private fun draw(frame: SnapRawFrame, look: SnapLook, size: SnapGeometry.Size) {
        val stockView = look.stockView
        val mirror = stockView?.mirror ?: false
        GLES20.glViewport(0, 0, size.width, size.height)
        GLES20.glUseProgram(program)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTex"), 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uStock"), if (stockView != null) 1f else 0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uWidth"), frame.width.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uRot"), look.rotation.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uFlipH"), if (look.flipH != mirror) 1f else 0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uFlipV"), if (look.flipV) 1f else 0f)
        val correction = look.lens
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uK1"), correction.k1)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uK2"), correction.k2)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uCx"), correction.cx)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uCy"), correction.cy)
        val crop = look.crop
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uCropOn"), if (crop.isIdentity()) 0f else 1f)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(program, "uCrop"), crop.x, crop.y, crop.w, crop.h)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTiltV"), correction.tiltV)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uTiltH"), correction.tiltH)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uShape"), 0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uAspect"), size.width.toFloat() / size.height.toFloat())
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uAA"), 1.5f / minOf(size.width, size.height))
        val aPos = GLES20.glGetAttribLocation(program, "aPos")
        val aMesh = GLES20.glGetAttribLocation(program, "aMesh")
        if (stockView == null) {
            val quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            quad.put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            quad.position(0)
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad)
            GLES20.glEnableVertexAttribArray(aPos)
            if (aMesh >= 0) GLES20.glDisableVertexAttribArray(aMesh)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } else {
            val meshPos = directFloatBuffer(stockView.positions)
            val meshUv = directFloatBuffer(stockView.uvs)
            meshPos.position(0)
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 12, meshPos)
            GLES20.glEnableVertexAttribArray(aPos)
            if (aMesh >= 0) {
                meshUv.position(0)
                GLES20.glVertexAttribPointer(aMesh, 2, GLES20.GL_FLOAT, false, 0, meshUv)
                GLES20.glEnableVertexAttribArray(aMesh)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, stockView.triangleCount * 3)
        }
    }

    private fun createPbuffer(display: EGLDisplay, config: EGLConfig, width: Int, height: Int): EGLSurface {
        return EGL14.eglCreatePbufferSurface(
            display,
            config,
            intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE),
            0,
        ) ?: EGL14.EGL_NO_SURFACE
    }

    private fun chooseConfig(display: EGLDisplay): EGLConfig? {
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val ok = EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0)
        if (!ok || count[0] == 0) return null
        return configs[0]
    }

    private fun buildProgram(): Int {
        val vertex = compile(GLES20.GL_VERTEX_SHADER, UyvyRenderer.VERTEX)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, UyvyRenderer.FRAGMENT)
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

    private fun directFloatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(values)
            position(0)
        }
}
