package com.insou.autoa11y.ui

import androidx.compose.foundation.layout.PaddingValues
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
import com.insou.autoa11y.data.ENABLED_NOTIFICATION_LISTENERS
import com.insou.autoa11y.data.ServiceEntry
import com.insou.autoa11y.data.enabledComponents
import com.insou.autoa11y.data.normalizeComponent
import com.insou.autoa11y.data.notificationConnections
import com.insou.autoa11y.data.parseEnabledComponents
import com.insou.autoa11y.shell.ShellGateway
import com.insou.autoa11y.shell.ShellState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle

@Composable
fun NotifPermsScreen(
    active: Boolean,
    contentPadding: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onSubtitleChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pull = remember { PermissionRefresh() }

    var listeners by remember { mutableStateOf<List<ServiceEntry>>(emptyList()) }
    var enabledListeners by remember { mutableStateOf<Set<String>>(emptySet()) }
    var writeError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    var connected by remember { mutableStateOf<Set<String>?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun reload() {
        if (busy) return
        refreshing = true
        try {
            val installed = DeviceStore.installedNotifListeners(context)
            val granted = DeviceStore.enabledServices(context, ENABLED_NOTIFICATION_LISTENERS)
            listeners = installed
            enabledListeners = enabledComponents(granted, installed)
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
        setting = ENABLED_NOTIFICATION_LISTENERS,
        writing = busy,
        pull = pull,
        reload = { reload() },
        refreshConnections = {
            connected = try {
                if (ShellGateway.state.value is ShellState.Ready) {
                    val snapshot = ShellGateway.call { it.notificationConnections() }
                    notificationConnections(snapshot)?.mapTo(mutableSetOf(), ::normalizeComponent)
                } else null
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null // Connection details are optional. Keep the permission state usable.
            }
        },
    )

    LaunchedEffect(listeners.size, enabledListeners, connected) {
        val live = connected?.let { " · 已连接 " + enabledListeners.intersect(it).size }
        onSubtitleChange("共 " + listeners.size + " 个服务 · 已开启 " + enabledListeners.size + live.orEmpty())
    }

    fun toggleListener(entry: ServiceEntry, turnOn: Boolean) {
        if (busy || refreshing) return
        writeError = null
        val previous = enabledListeners
        busy = true
        enabledListeners = if (turnOn) previous + entry.component else previous - entry.component
        scope.launch {
            try {
                val result = ShellGateway.call { it.setNotificationListener(entry.component, turnOn) }
                enabledListeners = enabledComponents(parseEnabledComponents(result), listeners)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                enabledListeners = previous
                val action = if (turnOn) "开启" else "关闭"
                writeError = "上次$action「" + entry.label + "」失败：" + (e.message ?: e.toString())
            } finally {
                busy = false
            }
        }
    }

    PermissionList(
        listState = listState,
        contentPadding = contentPadding,
        scrollBehavior = scrollBehavior,
        pull = pull,
        canRefresh = active && !busy,
    ) {
        PermissionErrorItems(error, writeError, onDismissWriteError = { writeError = null })

        item(key = "title", contentType = "section_title") {
            SmallTitle(text = "通知使用权（${listeners.size}）")
        }

        if (listeners.isEmpty()) {
            MessageItem(key = "empty", title = "无已安装的监听服务")
        } else {
            itemsIndexed(
                items = listeners,
                key = { _, entry -> entry.component },
                contentType = { _, _ -> "notif_perm_row" },
            ) { index, entry ->
                CardSegment(
                    isFirst = index == 0,
                    isLast = index == listeners.lastIndex,
                ) {
                    BasicComponent(
                        title = entry.label,
                        summary = entry.statusSummary(entry.component in enabledListeners, connected),
                        enabled = !busy && !refreshing,
                        onClick = { toggleListener(entry, entry.component !in enabledListeners) },
                        startAction = { AppIcon(packageName = entry.packageName) },
                        endActions = {
                            StatusSwitch(checked = entry.component in enabledListeners, busy = busy || refreshing)
                        },
                    )
                }
            }
        }
    }
}
