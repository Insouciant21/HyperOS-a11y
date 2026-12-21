package com.insou.autoa11y.shell

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import rikka.shizuku.Shizuku.UserServiceArgs

sealed interface ShellState {
    data object Dead : ShellState          // Shizuku server not running
    data object Unauthorized : ShellState  // running, permission not granted
    data class Ready(val binder: IBinder) : ShellState
}

object ShellGateway {

    private lateinit var appContext: Context

    @Volatile
    private var service: IShellService? = null

    @Volatile
    private var pendingBind: CompletableDeferred<IShellService>? = null
    private val bindMutex = Mutex()

    private val _state = MutableStateFlow<ShellState>(ShellState.Dead)
    val state: StateFlow<ShellState> = _state

    private val userServiceArgs by lazy {
        UserServiceArgs(
            ComponentName(appContext.packageName, ShellService::class.java.name)
        )
            .tag("a11y_shell")
            .version(9)
            .processNameSuffix("shell")
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        refreshState()
        Shizuku.addBinderReceivedListener { refreshState() }
        Shizuku.addBinderDeadListener {
            service = null
            pendingBind?.completeExceptionally(IllegalStateException("Shizuku 已停止"))
            pendingBind = null
            _state.value = ShellState.Dead
        }
        Shizuku.addRequestPermissionResultListener { _, result ->
            if (result == PackageManager.PERMISSION_GRANTED) refreshState() else _state.value = ShellState.Unauthorized
        }
    }

    fun refreshState() {
        val alive = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        if (!alive) {
            service = null
            _state.value = ShellState.Dead
            return
        }
        val granted = try {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) { false }
        val binder = try { Shizuku.getBinder() } catch (_: Throwable) { null }
        _state.value = when {
            binder == null -> ShellState.Dead
            !granted -> ShellState.Unauthorized
            else -> ShellState.Ready(binder)
        }
    }

    fun requestPermission() {
        try {
            if (!Shizuku.isPreV11()) Shizuku.requestPermission(1001)
        } catch (_: Throwable) {
        }
    }

    private suspend fun awaitService(): IShellService {
        service?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
        service = null

        val deferred = bindMutex.withLock {
            service?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
            service = null
            refreshState()
            when (_state.value) {
                is ShellState.Dead -> error("Shizuku 未运行")
                is ShellState.Unauthorized -> error("未获得 Shizuku 授权")
                is ShellState.Ready -> Unit
            }
            val current = pendingBind
            if (current != null && !current.isCompleted) {
                current
            } else {
                val next = CompletableDeferred<IShellService>()
                pendingBind = next
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val iface = IShellService.Stub.asInterface(binder)
                        service = iface
                        if (iface != null) {
                            next.complete(iface)
                        } else {
                            next.completeExceptionally(IllegalStateException("UserService binder 为空"))
                        }
                        if (pendingBind === next) pendingBind = null
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        service = null
                        if (!next.isCompleted) {
                            next.completeExceptionally(IllegalStateException("UserService 连接断开"))
                        }
                        if (pendingBind === next) pendingBind = null
                    }
                }
                try {
                    Shizuku.bindUserService(userServiceArgs, conn)
                } catch (e: Throwable) {
                    if (pendingBind === next) pendingBind = null
                    next.completeExceptionally(e)
                    throw e
                }
                next
            }
        }

        return withTimeoutOrNull(8000) { deferred.await() }
            ?: run {
                bindMutex.withLock {
                    if (pendingBind === deferred) pendingBind = null
                }
                error("UserService 连接超时")
            }
    }

    /** Binder calls can wait on shell commands; keep them off the UI thread. */
    suspend fun <T> call(block: (IShellService) -> T): T {
        val bound = awaitService()
        return try {
            withContext(Dispatchers.IO) { block(bound) }
        } catch (e: DeadObjectException) {
            // A remote write may already have committed. Rebind on the next call only.
            if (service === bound) service = null
            refreshState()
            throw e
        }
    }
}
