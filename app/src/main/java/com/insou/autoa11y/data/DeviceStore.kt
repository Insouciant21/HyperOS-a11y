package com.insou.autoa11y.data

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal const val ENABLED_NOTIFICATION_LISTENERS = "enabled_notification_listeners"
internal const val OP_INSTALL = "REQUEST_INSTALL_PACKAGES" // AppOps name, not the Manifest permission

data class ServiceEntry(
    val label: String,
    val component: String, // flattened pkg/cls
    val packageName: String,
    val summary: String,
) {
    fun statusSummary(enabled: Boolean, connected: Set<String>?): String {
        val status = when {
            !enabled -> "已关闭"
            connected == null -> "已开启 · 连接状态未知"
            component in connected -> "已开启 · 已连接"
            else -> "已开启 · 未连接"
        }
        return "$summary · $status"
    }
}

data class AppEntry(val label: String, val packageName: String)

internal fun normalizeComponent(c: String): String =
    ComponentName.unflattenFromString(c)?.flattenToString() ?: c

private fun parseEnabledSet(value: String?): Set<String> =
    value?.split(':')?.filter { it.isNotBlank() }?.mapTo(mutableSetOf(), ::normalizeComponent) ?: emptySet()

/** Filter normalized enabled components down to installed service entries. */
internal fun enabledComponents(enabled: Set<String>, installed: Collection<ServiceEntry>): Set<String> =
    enabled.intersect(installed.mapTo(HashSet()) { it.component })

/** Parse & normalize a colon-separated enabled-services setting from shell output. */
internal fun parseEnabledComponents(setting: String): Set<String> = parseEnabledSet(setting)

private fun List<ResolveInfo>.toServiceEntries(pm: PackageManager): List<ServiceEntry> =
    map { ri ->
        val si = ri.serviceInfo
        ServiceEntry(
            label = ri.loadLabel(pm).toString().ifBlank { si.name },
            component = ComponentName(si.packageName, si.name).flattenToString(),
            packageName = si.packageName,
            summary = pm.getApplicationLabel(si.applicationInfo).toString(),
        )
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

private val liveHeader = Regex("""Live notification listeners [(]([0-9]+)[)]:""")

/** Reject partial or unfamiliar dumps instead of treating absent entries as disconnected. */
internal fun notificationConnections(output: String): Set<String>? {
    val lines = output.lines().map { it.trim() }
    val user = lines.firstOrNull()?.toIntOrNull() ?: return null
    val header = lines.getOrNull(1) ?: return null
    val count = liveHeader.matchEntire(header)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    if (lines.size != count + 2) return null
    val connected = mutableSetOf<String>()
    for (line in lines.drop(2)) {
        val owner = line.substringBefore(' ').toIntOrNull() ?: return null
        val name = line.substringAfter(' ')
        if (name.substringBefore('/').isBlank() || name.substringAfter('/', "").isBlank()) return null
        if (owner == user || owner == -1) connected += name
    }
    return connected
}

// Some ROMs return query-op records from other profiles even with --user current.
internal fun confirmedInstallGrants(
    output: String,
    installed: Set<String>,
    readMode: (String) -> String,
): Set<String> =
    output.lineSequence().map { it.trim() }.filter { it in installed }
        .distinct().filter { pkg ->
            val modes = readMode(pkg).lineSequence().map { it.trim().substringBefore(';') }.toList()
            val uidMode = modes.firstOrNull { it.startsWith("Uid mode: $OP_INSTALL:") }
            if (uidMode != null) uidMode == "Uid mode: $OP_INSTALL: allow"
            else "$OP_INSTALL: allow" in modes
        }.toSet()

internal fun requestsInstallPermission(requestedPermissions: Array<String>?): Boolean =
    requestedPermissions?.contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES) == true

object DeviceStore {

    // Keep only manifest decisions. Recheck changed packages and resolve current labels.
    private data class Declaration(val updated: Long, val requestsInstall: Boolean)
    @Volatile private var declarations = emptyMap<String, Declaration>()

    suspend fun installPermissions(
        context: Context,
        readGrants: suspend (Set<String>) -> Set<String>,
    ): Pair<List<AppEntry>, Set<String>> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val previous = declarations
        val next = mutableMapOf<String, Declaration>()
        val apps = mutableListOf<AppEntry>()
        // Bulk GET_PERMISSIONS can truncate on some ROMs. Query only uncached manifests.
        val packages = pm.getInstalledPackages(0)
        val allowed = readGrants(packages.mapTo(mutableSetOf()) { it.packageName })
        for (pkg in packages) {
            ensureActive()
            val name = pkg.packageName
            val info = pkg.applicationInfo ?: continue
            val declaration = previous[name]?.takeIf { it.updated == pkg.lastUpdateTime } ?: try {
                val permissions = pm.getPackageInfo(name, PackageManager.GET_PERMISSIONS).requestedPermissions
                Declaration(pkg.lastUpdateTime, requestsInstallPermission(permissions))
            } catch (_: PackageManager.NameNotFoundException) {
                continue // Removed during enumeration.
            }
            next[name] = declaration
            if (declaration.requestsInstall || name in allowed) {
                apps += AppEntry(pm.getApplicationLabel(info).toString(), name)
            }
        }
        declarations = next
        apps.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        apps to allowed
    }

    suspend fun enabledServices(context: Context, setting: String): Set<String> =
        withContext(Dispatchers.IO) {
            parseEnabledSet(Settings.Secure.getString(context.contentResolver, setting))
        }

    suspend fun connectedA11y(context: Context): Set<String>? = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(AccessibilityManager::class.java) ?: return@withContext null
        manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .mapTo(mutableSetOf()) { info ->
                val service = info.resolveInfo.serviceInfo
                ComponentName(service.packageName, service.name).flattenToString()
            }
    }

    suspend fun installedA11y(context: Context): List<ServiceEntry> =
        withContext(Dispatchers.IO) {
            val am = context.getSystemService(AccessibilityManager::class.java) ?: return@withContext emptyList()
            am.getInstalledAccessibilityServiceList()
                .map { it.resolveInfo }
                .toServiceEntries(context.packageManager)
        }

    suspend fun installedNotifListeners(context: Context): List<ServiceEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(NotificationListenerService.SERVICE_INTERFACE)
            pm.queryIntentServices(intent, 0)
                .filter { it.serviceInfo.permission == android.Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE }
                .toServiceEntries(pm)
        }
}
