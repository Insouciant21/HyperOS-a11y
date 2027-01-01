package com.insou.autoa11y.ui

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.insou.autoa11y.data.DeviceStore
import com.insou.autoa11y.data.ServiceEntry
import com.insou.autoa11y.data.enabledComponents
import com.insou.autoa11y.data.parseEnabledComponents
import com.insou.autoa11y.shell.ShellGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle

@Composable
fun A11yScreen(
    active: Boolean,
    contentPadding: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onSubtitleChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pull = remember { PermissionRefresh() }

    var entries by remember { mutableStateOf<List<ServiceEntry>>(emptyList()) }
    var enabled by remember { mutableStateOf<Set<String>>(emptySet()) }
    var groupedEnabled by remember { mutableStateOf<Set<String>>(emptySet()) }
    var writeError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    var connected by remember { mutableStateOf<Set<String>?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun reload() {
        if (busy) return
        refreshing = true
        try {
            val installed = DeviceStore.installedA11y(context).ifEmpty {
                // Some devices briefly return an empty list just after an app update.
                delay(500)
                DeviceStore.installedA11y(context)
            }
            val cur = DeviceStore.enabledServices(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .intersect(installed.map { it.component }.toSet())
            entries = installed
            enabled = cur
            groupedEnabled = cur
            error = null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: e.toString()
        } finally {
            refreshing = false
        }
    }

    ServiceRefresh(
        active = active,
        setting = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        writing = busy,
        pull = pull,
        reload = { reload() },
        refreshConnections = {
            connected = try {
                DeviceStore.connectedA11y(context)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null // Connection details are optional. Keep the permission state usable.
            }
        },
    )

    LaunchedEffect(entries.size, groupedEnabled, connected) {
        val live = connected?.let { " · 已连接 " + groupedEnabled.intersect(it).size }
        onSubtitleChange("共 " + entries.size + " 个服务 · 已开启 " + groupedEnabled.size + live.orEmpty())
    }

    fun toggle(entry: ServiceEntry, turnOn: Boolean) {
        if (busy || refreshing) return
        writeError = null
        val previous = enabled
        busy = true
        enabled = if (turnOn) enabled + entry.component else enabled - entry.component
        val started = SystemClock.uptimeMillis()
        scope.launch {
            try {
                val result = ShellGateway.call { it.setA11yEnabled(entry.component, turnOn) }
                enabled = enabledComponents(parseEnabledComponents(result), entries)
                // Keep this switch composed while its spring settles, then regroup.
                delay((350L - (SystemClock.uptimeMillis() - started)).coerceAtLeast(0L))
                groupedEnabled = enabled
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                enabled = previous
                val action = if (turnOn) "开启" else "关闭"
                writeError = "上次$action「" + entry.label + "」失败：" + (e.message ?: e.toString())
            } finally {
                busy = false
            }
        }
    }

    val (on, off) = remember(entries, groupedEnabled) {
        entries.partition { it.component in groupedEnabled }
    }

    PermissionList(
        listState = listState,
        contentPadding = contentPadding,
        scrollBehavior = scrollBehavior,
        pull = pull,
        canRefresh = active && !busy,
    ) {
        PermissionErrorItems(error, writeError, onDismissWriteError = { writeError = null })

        fun LazyListScope.groupItems(group: List<ServiceEntry>, keyPrefix: String) {
            itemsIndexed(
                items = group,
                key = { _, entry -> "$keyPrefix:${entry.component}" },
                contentType = { _, _ -> "service_row" },
            ) { index, entry ->
                CardSegment(
                    isFirst = index == 0,
                    isLast = index == group.lastIndex,
                ) {
                    ServiceRow(
                        entry = entry,
                        checked = entry.component in enabled,
                        connected = connected,
                        busy = busy || refreshing,
                        onToggle = { t -> toggle(entry, t) },
                    )
                }
            }
        }

        if (on.isNotEmpty()) {
            item(key = "on_title", contentType = "section_title") {
                SmallTitle(text = "已开启（${on.size}）")
            }
            groupItems(on, "on")
        }

        item(key = "off_title", contentType = "section_title") {
            SmallTitle(text = "未开启（${off.size}）")
        }
        if (off.isEmpty()) {
            MessageItem(key = "off_empty", title = "无", contentType = "empty")
        } else {
            groupItems(off, "off")
        }
    }
}

@Composable
private fun ServiceRow(
    entry: ServiceEntry,
    checked: Boolean,
    connected: Set<String>?,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    BasicComponent(
        title = entry.label,
        summary = entry.statusSummary(checked, connected),
        enabled = !busy,
        onClick = { onToggle(!checked) },
        startAction = { AppIcon(packageName = entry.packageName) },
        endActions = {
            // Display-only: the whole row is the single toggle target, so a tap
            // on the switch area cannot double-fire onClick + onCheckedChange.
            StatusSwitch(checked = checked, busy = busy)
        },
    )
}
