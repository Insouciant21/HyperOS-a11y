package com.insou.autoa11y.ui

import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.insou.autoa11y.shell.ShellGateway
import com.insou.autoa11y.shell.ShellState
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.LockFill
import top.yukonga.miuix.kmp.icon.glass.NotificationFill
import top.yukonga.miuix.kmp.icon.glass.LockOutline
import top.yukonga.miuix.kmp.icon.glass.NotificationOutline
import top.yukonga.miuix.kmp.icon.glass.Refresh
import top.yukonga.miuix.kmp.icon.glass.Talkback
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class TabMeta(val title: String, val largeTitle: String)

private val TabMetas = listOf(
    TabMeta("无障碍", "无障碍服务"),
    TabMeta("安装", "静默安装"),
    TabMeta("安装权限", "安装权限"),
    TabMeta("通知权限", "通知权限"),
)

@Composable
fun AppRoot() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val navItems = remember(selected) {
        val glass = MiuixIcons.Glass
        listOf(
            GlassNavigationItem(icon = if (selected == 0) glass.Talkback else TalkbackOutline, label = TabMetas[0].title),
            GlassNavigationItem(icon = if (selected == 1) InstallFill else InstallOutline, label = TabMetas[1].title),
            GlassNavigationItem(icon = if (selected == 2) glass.LockFill else glass.LockOutline, label = TabMetas[2].title),
            GlassNavigationItem(icon = if (selected == 3) glass.NotificationFill else glass.NotificationOutline, label = TabMetas[3].title),
        )
    }

    val surfaceColor = MiuixTheme.colorScheme.surface
    val backdrop = rememberLayerBackdrop {
        drawRect(surfaceColor)
        drawContent()
    }

    val scrollBehaviors = List(4) { MiuixScrollBehavior() }
    val listStates = List(4) { rememberLazyListState() }
    val subtitles = remember {
        mutableStateListOf(
            "读取服务列表中…",
            "Shizuku Shell 安装器",
            "未知应用安装权",
            "通知使用权",
        )
    }
    val refreshCallbacks = remember { arrayOfNulls<() -> Unit>(4) }

    val activeScrollBehavior = scrollBehaviors[selected]
    val activeListState = listStates[selected]
    val isContentScrolled by remember(selected, activeListState, activeScrollBehavior) {
        computedStateOf {
            activeListState.canScrollBackward || activeScrollBehavior.state.overscrollOffset < -1f
        }
    }

    val measuredLimit = activeScrollBehavior.state.heightOffsetLimit
    LaunchedEffect(measuredLimit) {
        if (measuredLimit > -Float.MAX_VALUE / 2f && measuredLimit <= 0f) {
            scrollBehaviors.forEach { sb ->
                if (sb.state.heightOffsetLimit != measuredLimit) {
                    sb.state.heightOffsetLimit = measuredLimit
                }
            }
        }
    }

    val meta = TabMetas[selected]

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            GlassTopAppBar(
                title = meta.title,
                largeTitle = meta.largeTitle,
                subtitle = subtitles[selected],
                isContentScrolled = isContentScrolled,
                backdrop = backdrop,
                progressiveBlur = false,
                scrollBehavior = activeScrollBehavior,
                actions = {
                    if (selected != 1) {
                        GlassIconButton(onClick = { refreshCallbacks[selected]?.invoke() }) {
                            Icon(
                                imageVector = MiuixIcons.Glass.Refresh,
                                contentDescription = "刷新",
                                modifier = Modifier.size(26.dp),
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            GlassNavigationBar(
                items = navItems,
                selectedIndex = selected,
                selectedColor = MiuixTheme.colorScheme.onSurface,
                unselectedColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                onSelect = { selected = it },
                backdrop = backdrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            )
        },
    ) { rootPadding ->
        val contentPadding = remember(rootPadding) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) =
                    rootPadding.calculateLeftPadding(layoutDirection)

                override fun calculateRightPadding(layoutDirection: LayoutDirection) =
                    rootPadding.calculateRightPadding(layoutDirection)

                override fun calculateTopPadding() = rootPadding.calculateTopPadding() + 4.dp

                override fun calculateBottomPadding() = rootPadding.calculateBottomPadding() + 16.dp
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop),
        ) {
            // Compose each page on first visit, then keep its state across tab switches.
            KeepAlivePages(
                selected = selected,
                pages = listOf(
                    {
                        A11yScreen(
                            active = selected == 0,
                            contentPadding = contentPadding,
                            listState = listStates[0],
                            scrollBehavior = scrollBehaviors[0],
                            onSubtitleChange = { subtitles[0] = it },
                            onRegisterRefresh = { refreshCallbacks[0] = it },
                        )
                    },
                    {
                        InstallScreen(
                            contentPadding = contentPadding,
                            listState = listStates[1],
                            scrollBehavior = scrollBehaviors[1],
                        )
                    },
                    {
                        InstallPermsScreen(
                            active = selected == 2,
                            contentPadding = contentPadding,
                            listState = listStates[2],
                            scrollBehavior = scrollBehaviors[2],
                            onSubtitleChange = { subtitles[2] = it },
                            onRegisterRefresh = { refreshCallbacks[2] = it },
                        )
                    },
                    {
                        NotifPermsScreen(
                            active = selected == 3,
                            contentPadding = contentPadding,
                            listState = listStates[3],
                            scrollBehavior = scrollBehaviors[3],
                            onSubtitleChange = { subtitles[3] = it },
                            onRegisterRefresh = { refreshCallbacks[3] = it },
                        )
                    },
                ),
            )
        }
    }
}

@Composable
internal fun ShizukuBanner() {
    val context = LocalContext.current
    val state by ShellGateway.state.collectAsState()

    when (state) {
        is ShellState.Dead -> Banner(
            title = "Shizuku 未运行",
            summary = "特权操作不可用，点击打开 Shizuku",
            action = "打开",
        ) {
            context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                ?.let { context.startActivity(it) }
        }

        is ShellState.Unauthorized -> Banner(
            title = "未获得 Shizuku 授权",
            summary = "点击请求 Shizuku 授权以启用特权功能",
            action = "授权",
        ) {
            ShellGateway.requestPermission()
        }

        is ShellState.Ready -> Unit
    }
}

@Composable
private fun Banner(title: String, summary: String, action: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        ArrowPreference(
            title = title,
            summary = summary,
            endActions = {
                Text(
                    text = action,
                    color = MiuixTheme.colorScheme.primary,
                )
            },
            onClick = onClick,
        )
    }
}

/** Each tab owns a stable composition group, including before its first visit. */
@Composable
private fun KeepAlivePages(
    selected: Int,
    pages: List<@Composable () -> Unit>,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        pages.forEachIndexed { i, page ->
            key(i) {
                TabPage(i, selected, page)
            }
        }
    }
}

@Composable
private fun TabPage(i: Int, selected: Int, page: @Composable () -> Unit) {
    val isActive = i == selected
    var visited by remember { mutableStateOf(isActive) }
    if (isActive && !visited) SideEffect { visited = true }
    val alpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = tween(220),
        label = "alpha$i",
    )
    val slide by animateFloatAsState(
        targetValue = if (isActive) 0f else ((i - selected).coerceIn(-1, 1)) * 0.25f,
        animationSpec = tween(300, easing = EaseOut),
        label = "slide$i",
    )
    if (!visited && !isActive) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isActive) 1f else 0f)
            .graphicsLayer {
                this.alpha = alpha
                translationX = slide * size.width
            }
            .drawWithContent { if (alpha > 0.004f) drawContent() }
            // Inactive pages sit below the active one; consume stray
            // hits that fall through the active page's empty areas.
            .pointerInput(isActive) {
                if (!isActive) {
                    awaitEachGesture {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        page()
    }
}
