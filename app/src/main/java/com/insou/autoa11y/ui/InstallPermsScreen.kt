package com.insou.autoa11y.ui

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.insou.autoa11y.data.OP_INSTALL
import com.insou.autoa11y.data.confirmedInstallGrants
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

@Composable
fun InstallPermsScreen(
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

    var installApps by remember { mutableStateOf(emptyList<AppEntry>()) }
    var allowSet by remember { mutableStateOf<Set<String>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }

    suspend fun readAllowSet(installed: Set<String>): Set<String> = ShellGateway.call { service ->
        confirmedInstallGrants(service.queryAppOps(OP_INSTALL, "allow"), installed) { pkg ->
            service.getAppOps(pkg, OP_INSTALL)
        }
    }

    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val visible = active && lifecycle == Lifecycle.State.RESUMED
    val shellState by ShellGateway.state.collectAsState()
    val ready = shellState is ShellState.Ready
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        onRegisterRefresh {
            if (busyKey == null && !loading) refresh++
        }
    }

    LaunchedEffect(shellState, visible, refresh) {
        if (!ready) {
            allowSet = null
            loading = false
            error = null
            return@LaunchedEffect
        }
        if (!visible || busyKey != null) return@LaunchedEffect
        loading = true
        try {
            val (apps, allowed) = DeviceStore.installPermissions(context, ::readAllowSet)
            installApps = apps
            allowSet = allowed
            error = null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            error = e.message ?: e.toString()
        } finally {
            loading = false
        }
    }

    LaunchedEffect(installApps, allowSet) {
        val allowed = allowSet
        val count = if (allowed == null) "" else " · 已允许 " + installApps.count { it.packageName in allowed } + " 个"
        onSubtitleChange("当前用户 · 共 " + installApps.size + " 个应用" + count)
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
                // Leave the optimistic state intact if the subsequent read fails.
                error = null
                refresh++
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                allowSet = previous
                error = e.message ?: e.toString()
            } finally {
                busyKey = null
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = loading,
        onRefresh = { if (!loading && ready && busyKey == null) refresh++ },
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
            SmallTitle(text = "当前用户（${installApps.size}）")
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

            !ready || (error != null && allow == null) -> Unit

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
        MiuixRefreshIndicator(
            state = pullRefreshState,
            isRefreshing = loading,
            topOffset = contentPadding.calculateTopPadding(),
        )
    }
}
