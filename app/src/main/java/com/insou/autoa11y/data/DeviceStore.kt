package com.insou.autoa11y.data

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class ServiceEntry(
    val label: String,
    val component: String, // flattened pkg/cls
    val packageName: String,
    val summary: String,
)

data class AppEntry(val label: String, val packageName: String)

object DeviceStore {

    // Keep only manifest decisions. Recheck changed packages and resolve current labels.
    private data class Declaration(val updated: Long, val requestsInstall: Boolean)
    @Volatile private var declarations = emptyMap<String, Declaration>()

    data class InstallPermissions(val apps: List<AppEntry>, val allowed: Set<String>)

    suspend fun installPermissions(
        context: Context,
        readGrants: suspend (Set<String>) -> Set<String>,
    ): InstallPermissions = withContext(Dispatchers.IO) {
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
                Declaration(pkg.lastUpdateTime, permissions?.contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES) == true)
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
        InstallPermissions(apps, allowed)
    }

    suspend fun enabledA11y(context: Context): Set<String> =
        withContext(Dispatchers.IO) {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet()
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
            val pm = context.packageManager
            am.getInstalledAccessibilityServiceList()
                .map { info ->
                    val ri = info.resolveInfo
                    val si = ri.serviceInfo
                    ServiceEntry(
                        label = ri.loadLabel(pm).toString().ifBlank { si.name },
                        component = ComponentName(si.packageName, si.name).flattenToString(),
                        packageName = si.packageName,
                        summary = pm.getApplicationLabel(si.applicationInfo).toString(),
                    )
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }

    suspend fun enabledNotifListeners(context: Context): Set<String> =
        withContext(Dispatchers.IO) {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?.split(':')
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet()
        }

    suspend fun installedNotifListeners(context: Context): List<ServiceEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(NotificationListenerService.SERVICE_INTERFACE)
            pm.queryIntentServices(intent, 0)
                .filter { it.serviceInfo.permission == android.Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE }
                .map { ri ->
                    val si = ri.serviceInfo
                    ServiceEntry(
                        label = ri.loadLabel(pm).toString().ifBlank { si.name },
                        component = ComponentName(si.packageName, si.name).flattenToString(),
                        packageName = si.packageName,
                        summary = pm.getApplicationLabel(si.applicationInfo).toString(),
                    )
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }
}
