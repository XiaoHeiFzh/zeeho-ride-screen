package io.github.shaonialife.carptocar.zeeho

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** Hardware decode → GPU fit → hardware encode, used only when direct relay is incompatible. */
class ZeehoTranscoder(
    private val sourceWidth: Int,
    private val sourceHeight: Int,
    private val targetWidth: Int,
    private val targetHeight: Int,
    private val onFrame: (ByteArray, Boolean) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val input = ZeehoFrameGate(8)
    private var worker: Thread? = null
    @Volatile private var stopping = false
    @Volatile private var lowPower = false

    fun setLowPowerMode(enabled: Boolean) { lowPower = enabled }

    fun start() {
        worker = Thread({ run() }, "zeeho-hardware-transcode").apply { isDaemon = true; start() }
    }

    fun offer(data: ByteArray, keyFrame: Boolean): Boolean = input.offer(data, keyFrame)
    fun seedCsd(data: ByteArray) = input.seedCsd(data)
    fun stop() { stopping = true; input.close(); worker?.interrupt(); worker = null }

    private fun run() {
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var encoderSurface: Surface? = null
        var decoderSurface: Surface? = null
        var texture: SurfaceTexture? = null
        var eglDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext = EGL14.EGL_NO_CONTEXT
        var eglSurface = EGL14.EGL_NO_SURFACE
        var program = 0
        var textureId = 0
        try {
            val encoderCodec = hardwareCodec(true)
            encoder = encoderCodec
            val outputFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, targetWidth, targetHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 25)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            encoderCodec.configure(outputFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val encodeSurface = encoderCodec.createInputSurface()
            encoderSurface = encodeSurface
            encoderCodec.start()

            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(eglDisplay != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(eglDisplay, IntArray(2), 0, IntArray(2), 1))
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(eglDisplay, intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE,
            ), 0, configs, 0, 1, count, 0) && count[0] > 0)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(eglContext != EGL14.EGL_NO_CONTEXT)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encodeSurface, intArrayOf(EGL14.EGL_NONE), 0)
            check(eglSurface != EGL14.EGL_NO_SURFACE)
            check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext))

            val tex = IntArray(1)
            GLES20.glGenTextures(1, tex, 0)
            textureId = tex[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            val frameReady = ArrayBlockingQueue<Unit>(1)
            val texImage = SurfaceTexture(textureId).apply {
                setDefaultBufferSize(sourceWidth, sourceHeight)
                setOnFrameAvailableListener { frameReady.offer(Unit) }
            }
            texture = texImage
            decoderSurface = Surface(texImage)
            program = shaderProgram()
            val position = GLES20.glGetAttribLocation(program, "aPosition")
            val texCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
            val texMatrixLocation = GLES20.glGetUniformLocation(program, "uTexMatrix")
            val fit = ZeehoVideoSize.fit(sourceWidth, sourceHeight, targetWidth, targetHeight)
            val positions = floatBuffer(-fit.x, -fit.y, fit.x, -fit.y,
                -fit.x, fit.y, fit.x, fit.y)
            val coords = floatBuffer(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
            val matrix = FloatArray(16)
            val frameTexture = texture ?: error("视频输入纹理未创建")
            val enc = encoder ?: error("视频编码器未创建")
            val decoderInfo = MediaCodec.BufferInfo()
            val encoderInfo = MediaCodec.BufferInfo()
            var codecConfig: ByteArray? = null
            var lastPresented = 0L
            var appliedLowPower = false
            while (!Thread.currentThread().isInterrupted) {
                if (appliedLowPower != lowPower) {
                    appliedLowPower = lowPower
                    enc.setParameters(Bundle().apply {
                        putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, if (lowPower) 1_500_000 else 2_500_000)
                    })
                }
                val frame = input.poll(250) ?: continue
                if (decoder == null) {
                    if (!frame.keyFrame) continue
                    decoder = hardwareCodec(false).apply {
                        configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, sourceWidth, sourceHeight), decoderSurface, null, 0)
                        start()
                    }
                }
                val dec = decoder ?: continue
                val inputIndex = dec.dequeueInputBuffer(10_000)
                if (inputIndex < 0) continue
                val buffer = dec.getInputBuffer(inputIndex)
                if (buffer == null || buffer.capacity() < frame.data.size) {
                    dec.queueInputBuffer(inputIndex, 0, 0, 0, 0)
                    continue
                }
                buffer.clear(); buffer.put(frame.data)
                dec.queueInputBuffer(inputIndex, 0, frame.data.size, System.nanoTime() / 1_000, 0)
                while (true) {
                    val index = dec.dequeueOutputBuffer(decoderInfo, 0)
                    if (index < 0) break
                    val now = System.nanoTime()
                    val interval = if (lowPower) 66_000_000L else 40_000_000L
                    val render = decoderInfo.size > 0 && (lastPresented == 0L || now - lastPresented >= interval)
                    dec.releaseOutputBuffer(index, render)
                    if (render) {
                        // Wait for the decoder surface callback; encoding stale textures creates false frames.
                        if (frameReady.poll(100, TimeUnit.MILLISECONDS) != null) {
                            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
                            frameTexture.updateTexImage()
                            frameTexture.getTransformMatrix(matrix)
                            GLES20.glViewport(0, 0, targetWidth, targetHeight)
                            GLES20.glClearColor(0f, 0f, 0f, 1f)
                            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                            GLES20.glUseProgram(program)
                            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
                            GLES20.glUniformMatrix4fv(texMatrixLocation, 1, false, matrix, 0)
                            positions.position(0); coords.position(0)
                            GLES20.glEnableVertexAttribArray(position)
                            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, positions)
                            GLES20.glEnableVertexAttribArray(texCoord)
                            GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 0, coords)
                            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, now)
                            check(EGL14.eglSwapBuffers(eglDisplay, eglSurface))
                            lastPresented = now
                        }
                    }
                }
                while (true) {
                    val index = enc.dequeueOutputBuffer(encoderInfo, 0)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val format = enc.outputFormat
                        val a = format.getByteBuffer("csd-0")?.asBytes() ?: byteArrayOf()
                        val b = format.getByteBuffer("csd-1")?.asBytes() ?: byteArrayOf()
                        codecConfig = a + b
                        continue
                    }
                    if (index < 0) break
                    val out = enc.getOutputBuffer(index)
                    if (out != null && encoderInfo.size > 0) {
                        out.position(encoderInfo.offset); out.limit(encoderInfo.offset + encoderInfo.size)
                        val data = out.asBytes()
                        val flags = encoderInfo.flags
                        if (flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) codecConfig = data
                        else {
                            val key = flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                            val unit = if (key && codecConfig != null) codecConfig!! + data else data
                            if (unit.size > 4 && unit[0] == 0.toByte() && unit[1] == 0.toByte()) onFrame(unit, key)
                        }
                    }
                    enc.releaseOutputBuffer(index, false)
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (error: Exception) {
            if (!stopping) onError("硬件视频转换失败：${error.javaClass.simpleName}: ${error.message}")
        } finally {
            runCatching { decoder?.stop() }; runCatching { decoder?.release() }
            runCatching { encoder?.stop() }; runCatching { encoder?.release() }
            runCatching { decoderSurface?.release() }; runCatching { texture?.release() }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            runCatching { encoderSurface?.release() }
        }
    }

    private fun shaderProgram(): Int {
        val vertex = shader(GLES20.GL_VERTEX_SHADER, """
            attribute vec4 aPosition; attribute vec4 aTexCoord;
            uniform mat4 uTexMatrix; varying vec2 vTexCoord;
            void main() { gl_Position = aPosition; vTexCoord = (uTexMatrix * aTexCoord).xy; }
        """.trimIndent())
        val fragment = shader(GLES20.GL_FRAGMENT_SHADER, """
            #extension GL_OES_EGL_image_external : require
            precision mediump float; uniform samplerExternalOES uTexture;
            varying vec2 vTexCoord;
            void main() { gl_FragColor = texture2D(uTexture, vTexCoord); }
        """.trimIndent())
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertex); GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        check(linked[0] != 0) { GLES20.glGetProgramInfoLog(program) }
        GLES20.glDeleteShader(vertex); GLES20.glDeleteShader(fragment)
        return program
    }

    private fun hardwareCodec(encoder: Boolean): MediaCodec {
        val info = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
            .firstOrNull { codec -> codec.isEncoder == encoder && codec.isHardwareAccelerated &&
                codec.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } }
            ?: error("本机没有 H.264 硬件${if (encoder) "编码" else "解码"}器")
        return MediaCodec.createByCodecName(info.name)
    }

    private fun shader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source); GLES20.glCompileShader(id)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, compiled, 0)
        check(compiled[0] != 0) { GLES20.glGetShaderInfoLog(id) }
        return id
    }

    private fun floatBuffer(vararg values: Float) = ByteBuffer.allocateDirect(values.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(values); position(0) }

    private fun ByteBuffer.asBytes(): ByteArray {
        val copy = ByteArray(remaining())
        get(copy)
        return copy
    }
}
