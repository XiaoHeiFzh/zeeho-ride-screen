package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.shaonialife.carptocar.carlife.CarLifeHijack
import io.github.shaonialife.carptocar.carlife.CarLifeProtocol
import io.github.shaonialife.carptocar.carlife.VoiceKeyRouter
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Serializes remote gestures and voice edges so the CarLife input channel stays ordered. */
internal class ZeehoRemoteController(
    private val feedback: (String) -> Unit,
) {
    private val worker = Executors.newSingleThreadExecutor { task -> Thread(task, "zeeho-remote") }
    private val main = Handler(Looper.getMainLooper())
    private val voiceHeld = AtomicBoolean(false)
    private val voiceRequestId = AtomicInteger()
    private val gestures = ZeehoRemoteActions(ZeehoStages::touch)
    private val voiceRouter = VoiceKeyRouter(
        nowMillis = SystemClock::elapsedRealtime,
        send = { keycode ->
            val sent = ZeehoStages.isSourceRunning() && CarLifeHijack.isActive &&
                CarLifeHijack.sendVoiceKey(keycode)
            val action = if (keycode == CarLifeProtocol.HardKey.VR_START) "启动" else "停止"
            result("车联语音$action：${if (sent) "指令已送出，识别结果待确认" else "未送出；请检查车联连接"}")
        },
        log = { ZeehoStages.log("遥控", it) },
    )

    fun touch(action: ZeehoRemoteActions.Action) {
        worker.execute {
            val label = when (action) {
                ZeehoRemoteActions.Action.PREVIOUS -> "下滑"
                ZeehoRemoteActions.Action.CONFIRM -> "点按画面中心"
                ZeehoRemoteActions.Action.NEXT -> "上滑"
            }
            val sent = ZeehoStages.isSourceRunning() && CarLifeHijack.isActive && gestures.perform(action)
            result("$label：${if (sent) "触摸动作已提交，效果待画面确认" else "未提交；请先连接车联画面"}")
        }
    }

    fun nativeKey(label: String, keycode: Int) {
        worker.execute {
            val sent = ZeehoStages.isSourceRunning() && CarLifeHijack.isActive &&
                CarLifeHijack.sendHardKeyCode(keycode)
            ZeehoStages.log("遥控", "CarLife 原生键 $label（0x%02X）：${if (sent) "已写入触控通道" else "未送达"}".format(keycode))
            main.post { feedback("$label：${if (sent) "已发送" else "未发送"}") }
        }
    }

    /** Product volume buttons control the phone's actual media output, including Bluetooth. */
    fun productKey(context: Context, label: String, keycode: Int) {
        if (keycode != CarLifeProtocol.HardKey.VOLUME_SUB && keycode != CarLifeProtocol.HardKey.VOLUME_ADD) {
            nativeKey(label, keycode)
            return
        }
        val appContext = context.applicationContext
        worker.execute {
            val message = runCatching {
                val audio = appContext.getSystemService(AudioManager::class.java)
                audio.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    if (keycode == CarLifeProtocol.HardKey.VOLUME_ADD) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                    0,
                )
                "媒体音量 ${audio.getStreamVolume(AudioManager.STREAM_MUSIC)}/${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}"
            }.getOrElse { "音量调整失败：${it.message ?: it.javaClass.simpleName}" }
            result(message)
        }
    }

    /** Try the installed engine's hard-key handler, then its command-channel variant. */
    fun triggerVoice() {
        val requestId = voiceRequestId.incrementAndGet()
        worker.execute {
            val requestAt = SystemClock.elapsedRealtime()
            val sent = ZeehoStages.isSourceRunning() && CarLifeHijack.isActive &&
                CarLifeHijack.sendHardKeyCode(CarLifeProtocol.HardKey.VR_START)
            ZeehoStages.log("遥控", "语音唤醒：原生硬键 0x21 ${if (sent) "已写入触控通道" else "未送达"}")
            main.post {
                feedback(if (sent) "等待车联语音…" else "车联未连接")
                if (sent) {
                    main.postDelayed({
                        if (voiceRequestId.get() == requestId &&
                            !voiceStartedSince(requestAt) && ZeehoStages.isSourceRunning()) {
                            worker.execute {
                                val fallback = CarLifeHijack.sendVoiceKey(CarLifeProtocol.HardKey.VR_START)
                                ZeehoStages.log("遥控", "语音唤醒：0x10066 备用请求${if (fallback) "已写入" else "未送达"}")
                            }
                        }
                    }, 1_500)
                    main.postDelayed({
                        if (voiceRequestId.get() != requestId) return@postDelayed
                        val message = if (voiceStartedSince(requestAt)) "车联语音已启动" else "车联未响应语音请求"
                        ZeehoStages.log("遥控", message)
                        feedback(message)
                    }, 4_000)
                }
            }
        }
    }

    private fun voiceStartedSince(requestAt: Long): Boolean =
        CarLifeHijack.voiceSessionActive || CarLifeHijack.lastVoiceStartAt > requestAt

    fun voice(pressed: Boolean) {
        if (voiceHeld.getAndSet(pressed) == pressed) return
        ZeehoStages.log("遥控", "App 语音按钮${if (pressed) "按下" else "松开"}；源运行=${ZeehoStages.isSourceRunning()}，CarLife 通道=${CarLifeHijack.isActive}")
        worker.execute {
            if (pressed) voiceRouter.onHidDown("App 按住说话")
            else voiceRouter.onHidUp("App 按住说话")
        }
    }

    private fun result(message: String) {
        ZeehoStages.log("遥控", message)
        main.post { feedback(message) }
    }

    fun close() {
        voiceRequestId.incrementAndGet()
        if (voiceHeld.get()) voice(false)
        worker.shutdown()
    }
}
