package com.insou.autoa11y.ui

import android.content.ComponentName
import android.os.SystemClock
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
import kotlinx.coroutines.delay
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
fun A11yScreen(
    contentPadding: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onSubtitleChange: (String) -> Unit,
    onRegisterRefresh: (() -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var entries by remember { mutableStateOf<List<ServiceEntry>>(emptyList()) }
    var enabled by remember { mutableStateOf<Set<String>>(emptySet()) }
    var groupedEnabled by remember { mutableStateOf<Set<String>>(emptySet()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyComponent by remember { mutableStateOf<String?>(null) }

    var refreshing by remember { mutableStateOf(false) }

    suspend fun reload() {
        if (busyComponent != null || refreshing) return
        refreshing = true
        try {
            val installed = DeviceStore.installedA11y(context)
            val cur = DeviceStore.enabledA11y(context).map(::norm).toSet()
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

    LaunchedEffect(Unit) {
        onRegisterRefresh {
            if (busyComponent == null) {
                scope.launch { reload() }
            }
        }
        reload()
    }

    LaunchedEffect(entries.size, groupedEnabled.size) {
        onSubtitleChange("共 ${entries.size} 个服务 · 已开启 ${groupedEnabled.size} 个")
    }

    fun toggle(entry: ServiceEntry, turnOn: Boolean) {
        if (busyComponent != null || refreshing) return
        val previous = enabled
        val component = norm(entry.component)
        busyComponent = entry.component
        enabled = if (turnOn) enabled + component else enabled - component
        val started = SystemClock.uptimeMillis()
        scope.launch {
            try {
                val result = ShellGateway.call { it.setA11yEnabled(entry.component, turnOn) }
                enabled = result.split(':').filter { it.isNotBlank() }.map(::norm).toSet()
                error = null
                // Keep this switch composed while its spring settles, then regroup.
                delay((350L - (SystemClock.uptimeMillis() - started)).coerceAtLeast(0L))
                groupedEnabled = enabled
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                enabled = previous
                error = e.message ?: e.toString()
            } finally {
                busyComponent = null
            }
        }
    }

    val (on, off) = remember(entries, groupedEnabled) {
        entries.partition { it.component in groupedEnabled }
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

        if (on.isNotEmpty()) {
            item(key = "on_title", contentType = "section_title") {
                SmallTitle(text = "已开启（${on.size}）")
            }
            itemsIndexed(
                items = on,
                key = { _, entry -> "on:${entry.component}" },
                contentType = { _, _ -> "service_row" },
            ) { index, entry ->
                CardSegment(
                    isFirst = index == 0,
                    isLast = index == on.lastIndex,
                ) {
                    ServiceRow(
                        entry = entry,
                        checked = entry.component in enabled,
                        busy = busyComponent != null || refreshing,
                        onToggle = { t -> toggle(entry, t) },
                    )
                }
            }
        }

        item(key = "off_title", contentType = "section_title") {
            SmallTitle(text = "未开启（${off.size}）")
        }
        if (off.isEmpty()) {
            item(key = "off_empty", contentType = "empty") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(title = "无")
                }
            }
        } else {
            itemsIndexed(
                items = off,
                key = { _, entry -> "off:${entry.component}" },
                contentType = { _, _ -> "service_row" },
            ) { index, entry ->
                CardSegment(
                    isFirst = index == 0,
                    isLast = index == off.lastIndex,
                ) {
                    ServiceRow(
                        entry = entry,
                        checked = entry.component in enabled,
                        busy = busyComponent != null || refreshing,
                        onToggle = { t -> toggle(entry, t) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ServiceRow(
    entry: ServiceEntry,
    checked: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    BasicComponent(
        title = entry.label,
        summary = entry.summary,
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
