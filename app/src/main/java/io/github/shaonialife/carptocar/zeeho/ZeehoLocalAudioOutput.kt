package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import io.github.shaonialife.carptocar.audio.AudioSink
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** Plays CarLife PCM on Android's current output route, independently of the video preview. */
internal class ZeehoLocalAudioOutput(private val context: Context, private val log: (String) -> Unit) : AutoCloseable {
    data class ChannelStatus(val received: Long, val played: Long, val dropped: Int,
                             val route: String, val error: String?, val bufferedMs: Int,
                             val underruns: Int)
    data class Status(val media: ChannelStatus, val navigation: ChannelStatus)

    val media = Channel("媒体", AudioAttributes.USAGE_MEDIA)
    val navigation = Channel("导航", AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
    private val audioManager = context.getSystemService(AudioManager::class.java)

    fun setEnabled(enabled: Boolean) {
        media.setEnabled(enabled)
        navigation.setEnabled(enabled)
    }

    fun status() = Status(media.status(), navigation.status())

    override fun close() {
        media.close()
        navigation.close()
    }

    inner class Channel(private val name: String, private val usage: Int) : AudioSink, AutoCloseable {
        private val queue = ZeehoAudioQueue(250)
        @Volatile private var enabled = true
        @Volatile private var closed = false
        @Volatile private var track: AudioTrack? = null
        @Volatile private var route = "等待声音"
        @Volatile private var error: String? = null
        @Volatile private var received = 0L
        @Volatile private var played = 0L
        private var lastRouteAttemptAt = 0L
        private val worker = Thread(::playLoop, "zeeho-audio-$name").apply { isDaemon = true; start() }

        override val isRunning: Boolean get() = enabled && !closed

        override fun feedPcm(srcPcm: ByteArray, size: Int, srcRate: Int, srcChannels: Int) {
            if (!isRunning || size <= 0 || size > srcPcm.size) return
            val chunk = ZeehoAudioChunk(srcPcm.copyOf(size), srcRate.coerceIn(8_000, 96_000),
                srcChannels.coerceIn(1, 2))
            if (queue.offer(chunk)) received++
        }

        fun status() = ChannelStatus(received, played, queue.droppedChunks, route, error,
            queue.bufferedMillis(), runCatching { track?.underrunCount ?: 0 }.getOrDefault(0))

        fun setEnabled(value: Boolean) {
            enabled = value
            if (!value) {
                queue.clear()
                runCatching { track?.pause(); track?.flush() }
                route = "已关闭"
            } else runCatching { track?.play() }
        }

        private fun playLoop() {
            var format: Pair<Int, Int>? = null
            try {
                while (!closed) {
                    val chunk = queue.take() ?: break
                    if (!enabled) continue
                    try {
                        val nextFormat = chunk.rate to chunk.channels
                        if (track == null || format != nextFormat) {
                            track?.release()
                            track = createTrack(chunk.rate, chunk.channels, usage)
                            format = nextFormat
                            track?.play()
                            log("$name 音频播放轨 ${chunk.rate}Hz / ${chunk.channels}声道")
                        }
                        val player = track ?: continue
                        var offset = 0
                        while (offset < chunk.data.size && enabled && !closed) {
                            val written = player.write(chunk.data, offset, chunk.data.size - offset,
                                AudioTrack.WRITE_BLOCKING)
                            if (written <= 0) throw IllegalStateException("AudioTrack write=$written")
                            offset += written
                        }
                        if (offset > 0) {
                            played++
                            val now = SystemClock.elapsedRealtime()
                            if (player.routedDevice?.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX &&
                                now - lastRouteAttemptAt >= 5_000L) {
                                lastRouteAttemptAt = now
                                val candidates = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                                val physical = ZeehoAudioRoutePolicy.preferredType(candidates.map { it.type })
                                    ?.let { type -> candidates.firstOrNull { it.type == type } }
                                if (physical != null && player.preferredDevice?.id != physical.id) {
                                    val accepted = player.setPreferredDevice(physical)
                                    log("$name 检测到 remote-submix 虚拟输出；切换到 ${describeRoute(physical)}：${if (accepted) "已请求" else "系统拒绝"}")
                                }
                            }
                            val actual = describeRoute(player.routedDevice)
                            if (actual != route) {
                                route = actual
                                log("$name 声音输出：$actual")
                            }
                            error = if (player.routedDevice?.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX)
                                "声音仍在 remote-submix 虚拟输出，可能无法听到" else null
                        }
                    } catch (failure: Exception) {
                        val reason = failure.message ?: failure.javaClass.simpleName
                        if (reason != error) log("$name 本地播放失败：$reason；稍后重建音轨")
                        error = reason
                        runCatching { track?.release() }
                        track = null
                        format = null
                        Thread.sleep(300)
                    }
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                runCatching { track?.stop() }
                track?.release()
                track = null
            }
        }

        override fun close() {
            closed = true
            queue.close()
            worker.interrupt()
        }
    }

    companion object {
        private fun createTrack(rate: Int, channels: Int, usage: Int): AudioTrack {
            val channelMask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
            val minimum = AudioTrack.getMinBufferSize(rate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
            val bufferBytes = max(minimum.coerceAtLeast(0), rate * channels * 2 / 10)
            val result = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(usage)
                    .setContentType(if (usage == AudioAttributes.USAGE_MEDIA)
                        AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(channelMask).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferBytes)
                .build()
            if (result.state != AudioTrack.STATE_INITIALIZED) {
                result.release()
                throw IllegalStateException("AudioTrack 初始化失败")
            }
            return result
        }

        private fun describeRoute(device: AudioDeviceInfo?): String = when (device?.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "手机扬声器"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "蓝牙 · ${device.productName}"
            null -> "系统输出设备待确认"
            else -> device.productName.toString()
        }

        /** Two gentle notes exercise both Android routing usages before connecting CarLife. */
        fun playTestTone(context: Context, onDone: (String) -> Unit) {
            Thread({
                val message = try {
                    fun note(frequency: Int, usage: Int): String {
                        val rate = 48_000
                        val samples = rate * 65 / 100
                        val pcm = ByteArray(samples * 2)
                        for (index in 0 until samples) {
                            val value = (sin(2.0 * PI * frequency * index / rate) * 9_000).toInt()
                            pcm[index * 2] = value.toByte()
                            pcm[index * 2 + 1] = (value shr 8).toByte()
                        }
                        val player = createTrack(rate, 1, usage)
                        try {
                            player.play()
                            val audioManager = context.getSystemService(AudioManager::class.java)
                            val candidates = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                            val physical = ZeehoAudioRoutePolicy.preferredType(candidates.map { it.type })
                                ?.let { type -> candidates.firstOrNull { it.type == type } }
                            if (physical != null) player.setPreferredDevice(physical)
                            val written = player.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
                            if (written != pcm.size) throw IllegalStateException("测试音只写入 $written/${pcm.size} 字节")
                            val deadline = SystemClock.elapsedRealtime() + 2_500
                            while (player.playbackHeadPosition < samples && SystemClock.elapsedRealtime() < deadline)
                                Thread.sleep(30)
                            if (player.playbackHeadPosition < samples)
                                throw IllegalStateException("测试音播放停滞 ${player.playbackHeadPosition}/$samples 帧")
                            // Bluetooth still buffers sound after AudioTrack reports frames consumed.
                            Thread.sleep(450)
                            return describeRoute(player.routedDevice)
                        } finally {
                            runCatching { player.stop() }
                            player.release()
                        }
                    }
                    val media = note(440, AudioAttributes.USAGE_MEDIA)
                    Thread.sleep(450)
                    val navigation = note(660, AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    "两声测试音已播放 · 媒体：$media；导航：$navigation · 请确认听到"
                } catch (failure: Exception) {
                    "测试音失败 · ${failure.message ?: failure.javaClass.simpleName}"
                }
                onDone(message)
            }, "zeeho-audio-test").apply { isDaemon = true; start() }
        }
    }
}
