package io.github.shaonialife.carptocar.zeeho

/** Turns bounded diagnostic logs into a readable connection history. */
internal object ZeehoTimeline {
    data class Event(val atMillis: Long, val label: String)
    private val linePattern = Regex("^(\\d+) \\[([^]]+)] (.*)$")

    fun recent(log: String, limit: Int): List<Event> {
        if (limit <= 0) return emptyList()
        return log.lineSequence().mapNotNull { line ->
            val parts = linePattern.matchEntire(line) ?: return@mapNotNull null
            val at = parts.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val message = parts.groupValues[3]
            val stage = parts.groupValues[2]
            val label = when {
                stage == "后台" -> null // heartbeat stays in the full log, not the short journey
                stage == "界面" -> message.substringBefore('；')
                message.contains("自动重连") -> "仪表连接中断，正在自动恢复"
                message.contains("重连现场") -> "已记录断开时的车联帧、网络和仪表状态"
                message.contains("输出失败") -> "仪表连接遇到问题"
                message.contains("网络丢失") -> "仪表网络已断开"
                message.contains("WAIT_WIFI") -> "正在连接仪表网络"
                message.contains("PXC_HANDSHAKE") -> "正在与仪表建立会话"
                message.contains("SENDING") -> "开始向仪表发送画面"
                message.contains("取流会话") && message.contains("开始") -> "正在等待车联画面"
                message.contains("已保存解码输出记录") -> "车联画面已在手机端解码"
                message.contains("用户目视确认") -> "仪表画面已目视确认"
                message.contains("旧连接正在释放") -> "正在清理上一次连接"
                else -> null
            }
            label?.let { Event(at, it) }
        }.fold(mutableListOf<Event>()) { events, event ->
            if (events.lastOrNull()?.label == event.label) events[events.lastIndex] = event
            else events.add(event)
            events
        }.takeLast(limit)
    }
}
