package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Build
import java.lang.reflect.Proxy
import java.util.concurrent.Executor

/** Android 16 callback is accessed reflectively until the project moves off compileSdk 34. */
internal class ZeehoNfcFieldRegistration private constructor(
    private val emulation: CardEmulation,
    private val callbackType: Class<*>,
    private val callback: Any,
) : AutoCloseable {
    override fun close() {
        emulation.javaClass.getMethod("unregisterNfcEventCallback", callbackType).invoke(emulation, callback)
    }

    companion object {
        fun register(context: Context, onField: (Boolean) -> Unit,
                     onOffHostAid: (String, String) -> Unit): ZeehoNfcFieldRegistration {
            require(Build.VERSION.SDK_INT >= 36) { "NFC 场强回调需要 Android 16" }
            val adapter = NfcAdapter.getDefaultAdapter(context) ?: error("手机没有 NFC")
            check(adapter.isEnabled) { "请先打开手机 NFC" }
            val emulation = CardEmulation.getInstance(adapter)
            val callbackType = Class.forName("android.nfc.cardemulation.CardEmulation\$NfcEventCallback")
            val callback = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { proxy, method, args ->
                when (method.name) {
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    "toString" -> "ZeehoNfcFieldCallback"
                    "onRemoteFieldChanged" -> {
                        (args?.firstOrNull() as? Boolean)?.let(onField)
                        null
                    }
                    "onOffHostAidSelected" -> {
                        val aid = args?.getOrNull(0) as? String
                        val element = args?.getOrNull(1) as? String
                        if (aid != null && element != null) onOffHostAid(aid, element)
                        null
                    }
                    else -> null
                }
            }
            emulation.javaClass.getMethod("registerNfcEventCallback", Executor::class.java, callbackType)
                .invoke(emulation, context.mainExecutor, callback)
            return ZeehoNfcFieldRegistration(emulation, callbackType, callback)
        }
    }
}
