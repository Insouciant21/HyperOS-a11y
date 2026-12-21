package com.insou.autoa11y.ui

import android.content.ComponentName
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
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
    contentPadding: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onSubtitleChange: (String) -> Unit,
    onRegisterRefresh: (() -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var listeners by remember { mutableStateOf<List<ServiceEntry>>(emptyList()) }
    var enabledListeners by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }

    var refreshing by remember { mutableStateOf(false) }

    suspend fun reload() {
        if (busyKey != null || refreshing) return
        refreshing = true
        try {
            listeners = DeviceStore.installedNotifListeners(context)
            enabledListeners = DeviceStore.enabledNotifListeners(context).map(::norm).toSet()
            error = null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: e.toString()
        } finally {
            refreshing = false
        }
    }

    LaunchedEffect(Unit) {
        onRegisterRefresh {
            if (busyKey == null) {
                scope.launch { reload() }
            }
        }
        reload()
    }

    LaunchedEffect(listeners.size) {
        onSubtitleChange("通知使用权 · 共 ${listeners.size} 个服务")
    }

    fun toggleListener(entry: ServiceEntry, turnOn: Boolean) {
        if (busyKey != null || refreshing) return
        val previous = enabledListeners
        val component = norm(entry.component)
        busyKey = entry.component
        enabledListeners = if (turnOn) previous + component else previous - component
        scope.launch {
            try {
                val result = ShellGateway.call { it.setNotificationListener(entry.component, turnOn) }
                enabledListeners = result.split(':').filter { it.isNotBlank() }.map(::norm).toSet()
                error = null
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                enabledListeners = previous
                error = e.message ?: e.toString()
            } finally {
                busyKey = null
            }
        }
    }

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

        error?.let {
            item(key = "error", contentType = "error") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(
                        title = "操作错误",
                        summary = it,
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
                        summary = entry.summary,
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
}
