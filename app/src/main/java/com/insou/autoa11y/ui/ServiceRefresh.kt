package com.insou.autoa11y.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.insou.autoa11y.shell.ShellGateway
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Subscribe only while the tab is visible. A write defers any pending refresh until it settles. */
@Composable
internal fun ServiceRefresh(
    active: Boolean,
    setting: String,
    writing: Boolean,
    pull: PermissionRefresh,
    reload: suspend () -> Unit,
    refreshConnections: suspend () -> Unit,
) {
    val resolver = LocalContext.current.contentResolver
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val visible = active && lifecycle == Lifecycle.State.RESUMED
    val shell by ShellGateway.state.collectAsState()
    val reloadMutex = remember { Mutex() }
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(visible, resolver, setting) {
        if (!visible) return@DisposableEffect onDispose { }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { revision++ }
        }
        resolver.registerContentObserver(Settings.Secure.getUriFor(setting), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    val pullRequest = pull.request
    LaunchedEffect(visible, writing, revision, shell, pullRequest) {
        if (!visible || writing) {
            pull.finish(pullRequest)
            return@LaunchedEffect
        }
        // Wait for the cancelled read to release its UI state before starting another.
        try {
            reloadMutex.withLock { reload() }
            refreshConnections()
        } finally {
            pull.finish(pullRequest)
        }
        // Binding can complete after the settings notification.
        delay(1500)
        refreshConnections()
    }
}
