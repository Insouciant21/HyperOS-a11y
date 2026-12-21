package com.insou.autoa11y.data

private val liveHeader = Regex("""Live notification listeners [(]([0-9]+)[)]:""")

/** Reject partial or unfamiliar dumps instead of treating absent entries as disconnected. */
internal fun notificationConnections(output: String): Set<String>? {
    val lines = output.lines().map { it.trim() }
    val user = lines.firstOrNull()?.toIntOrNull() ?: return null
    val header = lines.getOrNull(1) ?: return null
    val count = liveHeader.matchEntire(header)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    if (lines.size != count + 2) return null
    val connected = mutableSetOf<String>()
    for (line in lines.drop(2)) {
        val owner = line.substringBefore(' ').toIntOrNull() ?: return null
        val name = line.substringAfter(' ')
        if (name.substringBefore('/').isBlank() || name.substringAfter('/', "").isBlank()) return null
        if (owner == user || owner == -1) connected += name
    }
    return connected
}

internal fun ServiceEntry.statusSummary(enabled: Boolean, connected: Set<String>?): String {
    val status = when {
        !enabled -> "已关闭"
        connected == null -> "已开启 · 连接状态未知"
        component in connected -> "已开启 · 已连接"
        else -> "已开启 · 未连接"
    }
    return "$summary · $status"
}
