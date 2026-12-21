package com.insou.autoa11y.shell

import android.os.ParcelFileDescriptor
import java.io.File
import java.util.zip.ZipFile
import kotlin.system.exitProcess

/**
 * Runs inside the Shizuku UserService process as uid 2000 (shell) or 0 (root).
 * No Android Context here — only shell commands and plain Java IO.
 */
class ShellService : IShellService.Stub() {

    private fun sh(cmd: String): String {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }.trim()
        return checkedOutput(p.waitFor(), out)
    }

    private fun quote(v: String) = "'" + v.replace("'", "'\\''") + "'"

    private fun flagOpts(flags: Int): String = buildString {
        if (flags and 1 != 0) append(" -r")
        if (flags and 2 != 0) append(" -t")
        if (flags and 4 != 0) append(" -d")
        if (flags and 8 != 0) append(" -g")
        if (flags and 16 != 0) append(" --bypass-low-target-sdk-block")
    }

    @Synchronized
    override fun setA11yEnabled(component: String, enable: Boolean): String {
        val cur = sh("settings get secure enabled_accessibility_services")
            .takeUnless { it == "null" }.orEmpty()
        val value = updatedServices(cur, component, enable)
        val en = if (value.isEmpty()) 0 else 1
        sh("settings put secure enabled_accessibility_services ${quote(value)} && settings put secure accessibility_enabled $en")
        return value
    }

    override fun setNotificationListener(component: String, enable: Boolean): String {
        val sub = if (enable) "allow_listener" else "disallow_listener"
        return sh("cmd notification $sub ${quote(component)} >/dev/null && settings get secure enabled_notification_listeners")
            .takeUnless { it == "null" }.orEmpty()
    }

    override fun notificationConnections(): String {
        // Only pass the live-listener header and component/user fields across Binder.
        return sh("am get-current-user && dumpsys notification | " +
            "sed -n '/^ *Live notification listeners (/p; " +
            " /^ *Live notification listeners (/,/^ *Snoozed notification listeners (/ " +
            "s/^ *ComponentInfo[{]\\([^}]*\\)[}] (user \\([-0-9]*\\)):.*/\\2 \\1/p'")
    }

    override fun installApk(apk: ParcelFileDescriptor?, flags: Int): String {
        if (apk == null) return "Error: null fd"
        val tmp = tmpFile("apk")
        try {
            copyFd(apk, tmp)
            return installResult(sh("pm install${flagOpts(flags)} ${quote(tmp.absolutePath)}"))
        } finally {
            tmp.delete()
        }
    }

    override fun installSplits(bundleZip: ParcelFileDescriptor?, pkgName: String, flags: Int): String {
        if (bundleZip == null) return "Error: null fd"
        val dir = File("/data/local/tmp/a11ykit_splits_${System.currentTimeMillis()}")
        val zip = File(dir.parentFile, dir.name + ".zip")
        try {
            copyFd(bundleZip, zip)
            if (!dir.mkdirs()) return "Error: cannot mkdir ${dir.absolutePath}"

            val zf = ZipFile(zip)
            try {
                val entries = zf.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".apk") }
                    .toList()
                if (entries.isEmpty()) return "Error: no apk entries in bundle"

                require(entries.distinctBy { it.name.substringAfterLast('/') }.size == entries.size) {
                    "拆分包内有重名 APK"
                }

                val create = sh("pm install-create${flagOpts(flags)}")
                val sessionId = Regex("""\[(\d+)]""").find(installResult(create))?.groupValues?.get(1)
                    ?: return "Error: no session id from:\n$create"

                val commit = try {
                    // install-write consumes the file synchronously. Reuse one staging file.
                    val out = File(dir, "part.apk")
                    for (e in entries) {
                        val name = e.name.substringAfterLast('/')
                        zf.getInputStream(e).use { input ->
                            out.outputStream().use { input.copyTo(it) }
                        }
                        installResult(sh("pm install-write -S ${out.length()} $sessionId ${quote(name)} ${quote(out.absolutePath)}"))
                    }
                    installResult(sh("pm install-commit $sessionId"))
                } catch (failure: Exception) {
                    runCatching { sh("pm install-abandon $sessionId") }
                    throw failure
                }

                // xapk: copy *.obb into /sdcard/Android/obb/<pkg>/
                val obbEntries = zf.entries().asSequence()
                    .filter { !it.isDirectory && it.name.endsWith(".obb") }
                    .toList()
                if (obbEntries.isNotEmpty() && pkgName.isNotBlank()) {
                    val obbDir = File("/sdcard/Android/obb/${pkgName.trim()}")
                    obbDir.mkdirs()
                    for (e in obbEntries) {
                        val out = File(obbDir, e.name.substringAfterLast('/'))
                        zf.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
                    }
                    return "$commit\nOBB: ${obbEntries.size} 个已复制到 ${obbDir.absolutePath}"
                }
                return commit
            } finally {
                zf.close()
            }
        } finally {
            zip.delete()
            dir.deleteRecursively()
        }
    }

    override fun getAppOps(pkg: String, op: String): String {
        return sh("cmd appops get --user current ${quote(pkg)} ${quote(op)}")
    }

    override fun queryAppOps(op: String, mode: String): String {
        return sh("cmd appops query-op --user current ${quote(op)} ${quote(mode)}")
    }

    override fun setAppOps(pkg: String, op: String, mode: String): String {
        return sh("cmd appops set --user current ${quote(pkg)} ${quote(op)} ${quote(mode)}")
    }

    private fun tmpFile(ext: String) =
        File("/data/local/tmp/a11ykit_install_${System.currentTimeMillis()}.$ext")

    private fun copyFd(pfd: ParcelFileDescriptor, target: File) {
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
