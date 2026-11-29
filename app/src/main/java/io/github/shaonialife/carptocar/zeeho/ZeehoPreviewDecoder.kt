package io.github.shaonialife.carptocar.zeeho

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import io.github.shaonialife.carptocar.video.H264Sps

/** Decodes on the phone only while the remote-control preview surface is visible. */
class ZeehoPreviewDecoder(
    private val onError: (String) -> Unit = {},
    private val onRendered: () -> Unit = {},
) : ZeehoSourceController.Preview {
    private val lock = Any()
    private var worker: Thread? = null
    private var gate: ZeehoFrameGate? = null
    private var csd: ByteArray? = null

    fun start(surface: Surface) {
        stop()
        val nextGate = ZeehoFrameGate(3)
        synchronized(lock) {
            csd?.let(nextGate::seedCsd)
            gate = nextGate
        }
        worker = Thread({ decodeLoop(surface, nextGate) }, "zeeho-phone-preview").apply {
            isDaemon = true
            start()
        }
    }

    override fun offer(data: ByteArray, keyFrame: Boolean) {
        synchronized(lock) { gate }?.offer(data, keyFrame)
    }

    override fun seedCsd(data: ByteArray) {
        synchronized(lock) {
            csd = data.clone()
            gate?.seedCsd(data)
        }
    }

    override fun sourceRestart() {
        synchronized(lock) {
            csd = null
            gate?.sourceRestart()
        }
    }

    override fun stop() {
        val old = synchronized(lock) { gate.also { gate = null } }
        old?.close()
        worker?.interrupt()
        worker = null
    }

    private fun decodeLoop(surface: Surface, input: ZeehoFrameGate) {
        var decoder: MediaCodec? = null
        var size: Pair<Int, Int>? = null
        val info = MediaCodec.BufferInfo()
        try {
            while (!Thread.currentThread().isInterrupted) {
                val frame = input.poll(250) ?: continue
                if (frame.keyFrame) {
                    val actual = H264Sps.parseAnnexB(frame.data)
                    if (actual != null && actual != size) {
                        runCatching { decoder?.stop() }
                        decoder?.release()
                        decoder = null
                        size = actual
                    }
                }
                if (decoder == null) {
                    val dimensions = size ?: continue
                    val codecInfo = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
                        .firstOrNull { !it.isEncoder && it.isHardwareAccelerated &&
                            it.supportedTypes.any { type -> type.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } }
                        ?: error("没有 H.264 硬件解码器")
                    decoder = MediaCodec.createByCodecName(codecInfo.name).apply {
                        configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, dimensions.first, dimensions.second), surface, null, 0)
                        start()
                    }
                }
                val codec = decoder ?: continue
                val inputIndex = codec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val buffer = codec.getInputBuffer(inputIndex)
                    if (buffer != null && buffer.capacity() >= frame.data.size) {
                        buffer.clear()
                        buffer.put(frame.data)
                        codec.queueInputBuffer(inputIndex, 0, frame.data.size, System.nanoTime() / 1_000, 0)
                    } else codec.queueInputBuffer(inputIndex, 0, 0, 0, 0)
                }
                while (true) {
                    val outputIndex = codec.dequeueOutputBuffer(info, 0)
                    if (outputIndex < 0) break
                    val rendered = info.size > 0
                    codec.releaseOutputBuffer(outputIndex, rendered)
                    if (rendered) onRendered()
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (error: Exception) {
            onError("手机遥控预览失败：${error.javaClass.simpleName}")
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
        }
    }
}
