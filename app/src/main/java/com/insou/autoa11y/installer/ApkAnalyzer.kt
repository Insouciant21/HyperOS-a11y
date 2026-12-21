package com.insou.autoa11y.installer

import android.content.Context
import java.io.File
import java.util.zip.ZipFile

enum class ApkKind { SINGLE_APK, SPLIT_BUNDLE, ENCRYPTED, UNKNOWN }

data class PkgInfo(
    val appName: String,
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
    val splits: List<String>,
    val obbCount: Int,
)

object ApkAnalyzer {

    /** Content-based detection: never trust file extensions (.apk.1 etc). */
    fun detect(file: File): ApkKind {
        if (!file.exists() || file.length() < 4) return ApkKind.UNKNOWN
        return try {
            ZipFile(file).use { zf ->
                // An APK may itself contain APK assets or signing metadata.
                when {
                    zf.getEntry("AndroidManifest.xml") != null -> ApkKind.SINGLE_APK
                    zf.entries().asSequence().any { it.name.substringAfterLast('/') == "stamp-cert-signed" } -> ApkKind.ENCRYPTED
                    zf.entries().asSequence().any { it.name.endsWith(".apk") } -> ApkKind.SPLIT_BUNDLE
                    else -> ApkKind.UNKNOWN
                }
            }
        } catch (_: Exception) {
            ApkKind.UNKNOWN
        }
    }

    private fun isConfigSplit(name: String): Boolean =
        name.startsWith("split_") || name.startsWith("config.")

    /**
     * Parse package info from the bundle's main apk. For .xapk the main apk is
     * named <pkg>.apk rather than base.apk; pick the first non-config entry.
     */
    fun parse(context: Context, file: File, kind: ApkKind): PkgInfo? {
        return when (kind) {
            ApkKind.SINGLE_APK -> parseApk(context, file, emptyList(), 0)
            ApkKind.SPLIT_BUNDLE -> {
                ZipFile(file).use { zf ->
                    val entries = zf.entries().asSequence()
                        .filter { !it.isDirectory }
                        .toList()
                    val apkEntries = entries
                        .filter { it.name.substringAfterLast('/').endsWith(".apk") }
                        .sortedBy { it.name.substringAfterLast('/') }
                    val apks = apkEntries.map { it.name.substringAfterLast('/') }
                    val obbCount = entries.count { it.name.substringAfterLast('/').endsWith(".obb") }
                    val baseEntry = apkEntries.firstOrNull { it.name.substringAfterLast('/') == "base.apk" }
                        ?: apkEntries.firstOrNull { !isConfigSplit(it.name.substringAfterLast('/')) }
                        ?: apkEntries.firstOrNull()
                        ?: return null
                    val baseFile = File(file.parentFile, "parse_base.apk")
                    try {
                        zf.getInputStream(baseEntry).use { input ->
                            baseFile.outputStream().use { input.copyTo(it) }
                        }
                        parseApk(context, baseFile, apks, obbCount)
                    } finally {
                        baseFile.delete()
                    }
                }
            }

            else -> null
        }
    }

    private fun parseApk(context: Context, apk: File, splits: List<String>, obbCount: Int): PkgInfo? {
        val pm = context.packageManager
        val pkg = pm.getPackageArchiveInfo(apk.absolutePath, 0) ?: return null
        val appName = try {
            pkg.applicationInfo?.sourceDir = apk.absolutePath
            pkg.applicationInfo?.loadLabel(pm)?.toString()
        } catch (_: Exception) {
            null
        } ?: pkg.packageName
        return PkgInfo(
            appName = appName,
            packageName = pkg.packageName,
            versionName = pkg.versionName,
            versionCode = pkg.longVersionCode,
            splits = splits,
            obbCount = obbCount,
        )
    }
}
