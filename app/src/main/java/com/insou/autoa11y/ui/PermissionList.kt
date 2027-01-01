package com.insou.autoa11y.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

// Only a released pull may show the header. Automatic reads share the same reload effect.
internal class PermissionRefresh {
    var request by mutableIntStateOf(0)
        private set
    var refreshing by mutableStateOf(false)
        private set

    fun start() {
        refreshing = true
        request++
    }

    fun finish(completedRequest: Int) {
        if (completedRequest == request) refreshing = false
    }
}

internal fun LazyListScope.MessageItem(
    key: String,
    title: String,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    contentType: String = "status",
) {
    item(key = key, contentType = contentType) {
        ListCard {
            BasicComponent(title = title, summary = summary, onClick = onClick)
        }
    }
}

internal fun LazyListScope.PermissionErrorItems(error: String?, writeError: String?, onDismissWriteError: () -> Unit) {
    (error ?: writeError)?.let { message ->
        item(key = "error", contentType = "error") {
            ListCard {
                BasicComponent(
                    title = if (error != null) "读取失败" else "上次操作失败（点击关闭）",
                    summary = message,
                    onClick = if (error == null) onDismissWriteError else null,
                )
            }
        }
    }
}

internal fun LazyListScope.ShizukuBannerItem() {
    item(key = "shizuku_banner", contentType = "banner") { ShizukuBanner() }
}

@Composable
internal fun PermissionList(
    listState: LazyListState,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    pull: PermissionRefresh,
    canRefresh: Boolean,
    content: LazyListScope.() -> Unit,
) {
    PullToRefresh(
        isRefreshing = pull.refreshing,
        onRefresh = { if (canRefresh) pull.start() },
        contentPadding = contentPadding,
        topAppBarScrollBehavior = scrollBehavior,
        refreshTexts = listOf("下拉刷新", "松开刷新", "正在刷新", "刷新结束"),
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().scrollEndHaptic(),
            overscrollEffect = null,
            contentPadding = contentPadding,
        ) {
            ShizukuBannerItem()
            content()
        }
    }
}
