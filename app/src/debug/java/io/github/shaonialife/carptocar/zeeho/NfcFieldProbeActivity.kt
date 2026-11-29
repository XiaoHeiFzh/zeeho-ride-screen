package io.github.shaonialife.carptocar.zeeho

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import java.lang.reflect.Proxy
import java.util.concurrent.Executor

/** Debug-only probe for the Android 16 NFC reader-field callback. Never handles card data. */
class NfcFieldProbeActivity : Activity() {
    private var cardEmulation: CardEmulation? = null
    private var callback: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val status = TextView(this).apply {
            textSize = 18f
            setPadding(48, 80, 48, 48)
            text = "正在检查 NFC 场强回调…"
        }
        setContentView(status)
        try {
            val adapter = NfcAdapter.getDefaultAdapter(this) ?: error("此设备没有 NFC 适配器")
            val emulation = CardEmulation.getInstance(adapter)
            val callbackType = Class.forName("android.nfc.cardemulation.CardEmulation\$NfcEventCallback")
            val listener = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { proxy, method, args ->
                when (method.name) {
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    "toString" -> "ZeehoNfcFieldProbeCallback"
                    "onRemoteFieldChanged" -> {
                        val present = args?.firstOrNull() as? Boolean
                        Log.i(TAG, "reader_field=${if (present == true) "present" else "lost"}")
                        runOnUiThread { status.text = "NFC 场强回调已注册\n读卡器场强：${if (present == true) "已检测到" else "已离开"}" }
                        null
                    }
                    else -> null
                }
            }
            emulation.javaClass.getMethod("registerNfcEventCallback", Executor::class.java, callbackType)
                .invoke(emulation, mainExecutor, listener)
            cardEmulation = emulation
            callback = listener
            Log.i(TAG, "registration=success android=${android.os.Build.VERSION.SDK_INT} nfc_enabled=${adapter.isEnabled}")
            status.text = "NFC 场强回调已注册\n等待读卡器场强；此页面不处理车钥匙数据。"
        } catch (error: Throwable) {
            val cause = error.cause ?: error
            Log.e(TAG, "registration=failed type=${cause.javaClass.simpleName} message=${cause.message}")
            status.text = "NFC 场强回调不可用：${cause.javaClass.simpleName}"
        }
    }

    override fun onDestroy() {
        val emulation = cardEmulation
        val listener = callback
        if (emulation != null && listener != null) {
            runCatching {
                emulation.javaClass.getMethod("unregisterNfcEventCallback", listener.javaClass.interfaces[0])
                    .invoke(emulation, listener)
            }
            Log.i(TAG, "registration=removed")
        }
        super.onDestroy()
    }

    private companion object {
        const val TAG = "ZeehoNfcFieldProbe"
    }
}
