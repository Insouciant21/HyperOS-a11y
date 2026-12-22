package com.insou.autoa11y.ui

import android.content.ComponentName
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.insou.autoa11y.data.notificationConnections
import com.insou.autoa11y.shell.ShellState
import com.insou.autoa11y.data.statusSummary
import com.insou.autoa11y.data.DeviceStore
import com.insou.autoa11y.data.ServiceEntry
import com.insou.autoa11y.shell.ShellGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private fun norm(c: String): String =
    ComponentName.unflattenFromString(c)?.flattenToString() ?: c

@Composable
fun NotifPermsScreen(
    active: Boolean,
    contentPadding: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onSubtitleChange: (String) -> Unit,
    onRegisterRefresh: (() -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pullRefreshState = rememberPullToRefreshState()

    var listeners by remember { mutableStateOf<List<ServiceEntry>>(emptyList()) }
    var enabledListeners by remember { mutableStateOf<Set<String>>(emptySet()) }
    var writeError by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }

    var connected by remember { mutableStateOf<Set<String>?>(null) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun reload() {
        if (busyKey != null) return
        refreshing = true
        try {
            val installed = DeviceStore.installedNotifListeners(context)
            val granted = DeviceStore.enabledNotifListeners(context).map(::norm).toSet()
            listeners = installed
            enabledListeners = granted.intersect(installed.map { it.component }.toSet())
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
        setting = "enabled_notification_listeners",
        writing = busyKey != null,
        onRegisterRefresh = onRegisterRefresh,
        reload = { reload() },
        refreshConnections = {
            connected = try {
                if (ShellGateway.state.value is ShellState.Ready) {
                    val snapshot = ShellGateway.call { it.notificationConnections() }
                    notificationConnections(snapshot)?.map(::norm)?.toSet()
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
        if (busyKey != null || refreshing) return
        writeError = null
        val previous = enabledListeners
        val component = norm(entry.component)
        busyKey = entry.component
        enabledListeners = if (turnOn) previous + component else previous - component
        scope.launch {
            try {
                val result = ShellGateway.call { it.setNotificationListener(entry.component, turnOn) }
                enabledListeners = result.split(':').filter { it.isNotBlank() }.map(::norm).toSet()
                    .intersect(listeners.map { it.component }.toSet())
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                enabledListeners = previous
                val action = if (turnOn) "开启" else "关闭"
                writeError = "上次$action「" + entry.label + "」失败：" + (e.message ?: e.toString())
            } finally {
                busyKey = null
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { scope.launch { reload() } },
        state = pullRefreshState,
        indicator = {},
        modifier = Modifier.fillMaxSize(),
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(onOffsetChanged = { scrollBehavior.state.overscrollOffset = it })
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        overscrollEffect = null,
        contentPadding = contentPadding,
    ) {
        item(key = "shizuku_banner", contentType = "banner") { ShizukuBanner() }

        (error ?: writeError)?.let {
            item(key = "error", contentType = "error") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = if (error != null) "读取失败" else "上次操作失败（点击关闭）",
                        summary = it,
                        onClick = if (error == null) ({ writeError = null }) else null,
                    )
                }
            }
        }

        item(key = "title", contentType = "section_title") {
            SmallTitle(text = "通知使用权（${listeners.size}）")
        }

        if (listeners.isEmpty()) {
            item(key = "empty", contentType = "status") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(title = "无已安装的监听服务")
                }
            }
        } else {
            itemsIndexed(
                items = listeners,
                key = { _, entry -> entry.component },
                contentType = { _, _ -> "notif_perm_row" },
            ) { index, entry ->
                val on = norm(entry.component) in enabledListeners
                CardSegment(
                    isFirst = index == 0,
                    isLast = index == listeners.lastIndex,
                ) {
                    BasicComponent(
                        title = entry.label,
                        summary = entry.statusSummary(on, connected),
                        enabled = busyKey == null && !refreshing,
                        onClick = { toggleListener(entry, !on) },
                        startAction = { AppIcon(packageName = entry.packageName) },
                        endActions = {
                            StatusSwitch(checked = on, busy = busyKey != null || refreshing)
                        },
                    )
                }
            }
        }
    }
        MiuixRefreshIndicator(
            state = pullRefreshState,
            isRefreshing = refreshing,
            topOffset = contentPadding.calculateTopPadding(),
        )
    }
}
