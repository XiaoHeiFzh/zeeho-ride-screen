package io.github.shaonialife.carptocar.zeeho

import android.content.Context

/** Pre-encoded original diagnostic IDR; test mode needs no phone hardware encoder. */
object ZeehoTestPattern {
    fun load(context: Context): ByteArray {
        val bytes = context.assets.open("zeeho/diagnostic.h264").use { it.readBytes() }
        check(bytes.size in 100..PxcProtocol.MAX_FRAME) { "仪表测试图资源损坏" }
        return bytes
    }
}
