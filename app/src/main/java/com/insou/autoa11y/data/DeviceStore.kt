package com.insou.autoa11y.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ServiceEntry(
    val label: String,
    val component: String, // flattened pkg/cls
    val packageName: String,
    val summary: String,
)

data class AppEntry(val label: String, val packageName: String)

object DeviceStore {

    /**
     * Apps that declare REQUEST_INSTALL_PACKAGES in their manifest.
     * Avoid a bulk GET_PERMISSIONS transaction on devices with many packages.
     */
    suspend fun installRequesters(context: Context): List<AppEntry> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.getInstalledApplications(0).asSequence()
                .mapNotNull { app ->
                    runCatching {
                        val pi = pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                        if (pi.requestedPermissions?.contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES) == true) {
                            AppEntry(pm.getApplicationLabel(app).toString(), app.packageName)
                        } else null
                    }.getOrNull()
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                .toList()
        }

    /** Resolves display labels for package names (cheap, binder per call). */
    suspend fun labelsFor(context: Context, packages: List<String>): Map<String, String> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            packages.associateWith { pkg ->
                runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }.getOrNull() ?: pkg
            }
        }

    suspend fun enabledA11y(context: Context): Set<String> =
        withContext(Dispatchers.IO) {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet()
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
