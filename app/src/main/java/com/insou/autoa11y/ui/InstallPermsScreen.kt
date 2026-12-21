package com.insou.autoa11y.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.insou.autoa11y.data.AppEntry
import com.insou.autoa11y.data.DeviceStore
import com.insou.autoa11y.shell.ShellGateway
import com.insou.autoa11y.shell.ShellState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private const val OP_INSTALL = "REQUEST_INSTALL_PACKAGES"

/** Process-wide cache so re-entering the tab shows the list instantly. */
private var cachedApps: List<AppEntry>? = null
private var cachedAllow: Set<String>? = null

@Composable
fun InstallPermsScreen(
    contentPadding: PaddingValues,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onSubtitleChange: (String) -> Unit,
    onRegisterRefresh: (() -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var installApps by remember { mutableStateOf(cachedApps ?: emptyList()) }
    var allowSet by remember { mutableStateOf(cachedAllow) }
    var loading by remember { mutableStateOf(cachedApps == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }

    suspend fun readAllowSet(): Set<String> {
        val out = ShellGateway.call { it.queryAppOps(OP_INSTALL, "allow") }
        return out.lineSequence().map { it.trim() }.filter { it.contains('.') }.toSet()
    }

    suspend fun reloadAllowSet() {
        allowSet = try {
            readAllowSet().also {
                cachedAllow = it
                error = null
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            error = e.message ?: e.toString()
            allowSet
        }
    }

    val shellState by ShellGateway.state.collectAsState()
    val ready = shellState is ShellState.Ready
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        onRegisterRefresh {
            if (busyKey == null && !loading) refresh++
        }
    }

    LaunchedEffect(ready, refresh) {
        if (!ready) {
            allowSet = null
            cachedAllow = null
            loading = false
            error = null
            return@LaunchedEffect
        }
        loading = true
        try {
            if (refresh > 0 || cachedApps == null) {
                val shellPkgs = try {
                    ShellGateway.call { it.queryInstallRequesters() }
                        .lineSequence().map { it.trim() }.filter { it.contains('.') }.distinct().toList()
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    emptyList()
                }
                installApps = if (shellPkgs.isNotEmpty()) {
                    val labels = DeviceStore.labelsFor(context, shellPkgs)
                    shellPkgs.map { AppEntry(labels[it] ?: it, it) }
                        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                } else {
                    DeviceStore.installRequesters(context)
                }
                cachedApps = installApps
            }
            reloadAllowSet()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: e.toString()
        } finally {
            loading = false
        }
    }

    LaunchedEffect(installApps.size) {
        onSubtitleChange("未知应用安装权 · 共 ${installApps.size} 个应用")
    }

    fun toggleInstallPerm(pkg: String, turnOn: Boolean) {
        if (busyKey != null || loading || !ready) return
        val previous = allowSet ?: return
        val next = if (turnOn) previous + pkg else previous - pkg
        busyKey = pkg
        allowSet = next
        scope.launch {
            try {
                ShellGateway.call {
                    it.setAppOps(pkg, OP_INSTALL, if (turnOn) "allow" else "default")
                }
                // Other apps' permissions may have changed since the last query.
                // A failed readback must not roll back a successful write.
                cachedAllow = null
                reloadAllowSet()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                allowSet = previous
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
            SmallTitle(text = "全设备（${installApps.size}）")
        }

        val allow = allowSet
        when {
            loading && installApps.isEmpty() -> item(key = "loading", contentType = "status") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(title = "读取中…")
                }
            }

            !ready -> Unit

            installApps.isEmpty() -> item(key = "empty", contentType = "status") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(title = "无声明此权限的应用")
                }
            }

            allow == null -> item(key = "need_shizuku", contentType = "status") {
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    BasicComponent(title = "读取状态中…（需要 Shizuku）")
                }
            }

            else -> itemsIndexed(
                items = installApps,
                key = { _, app -> app.packageName },
                contentType = { _, _ -> "install_perm_row" },
            ) { index, app ->
                CardSegment(
                    isFirst = index == 0,
                    isLast = index == installApps.lastIndex,
                ) {
                    BasicComponent(
                        title = app.label,
                        summary = app.packageName,
                        enabled = ready && !loading && busyKey == null,
                        onClick = { toggleInstallPerm(app.packageName, app.packageName !in allow) },
                        startAction = { AppIcon(packageName = app.packageName) },
                        endActions = {
                            StatusSwitch(checked = app.packageName in allow, busy = busyKey != null)
                        },
                    )
                }
            }
        }
    }
}
