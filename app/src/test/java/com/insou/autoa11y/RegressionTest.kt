package com.insou.autoa11y

import com.insou.autoa11y.data.ServiceEntry
import com.insou.autoa11y.data.enabledComponents
import com.insou.autoa11y.data.OP_INSTALL
import com.insou.autoa11y.data.notificationConnections
import com.insou.autoa11y.data.requestsInstallPermission
import com.insou.autoa11y.data.confirmedInstallGrants
import com.insou.autoa11y.installer.ApkAnalyzer
import com.insou.autoa11y.installer.ApkKind
import com.insou.autoa11y.shell.checkedOutput
import com.insou.autoa11y.shell.installResult
import com.insou.autoa11y.shell.updatedServices
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RegressionTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun liveListenersAreScopedToCurrentUserAndGlobalBindings() {
        val dump = "0\n Live notification listeners (3):\n0 a/a.N\n999 b/b.N\n-1 c/c.N"
        assertEquals(setOf("a/a.N", "c/c.N"), notificationConnections(dump))
        assertEquals(emptySet<String>(), notificationConnections("0\nLive notification listeners (0):"))
    }

    @Test fun incompleteListenerDumpIsUnknown() {
        assertEquals(null, notificationConnections("0\nLive notification listeners (2):\n0 a/a.N"))
        assertEquals(null, notificationConnections("Permission denied"))
    }

    @Test fun connectionAndGrantAreIndependent() {
        val entry = ServiceEntry("Test", "app/app.N", "app", "Test")
        assertEquals("Test · 已开启 · 连接状态未知", entry.statusSummary(true, null))
        assertEquals("Test · 已开启 · 未连接", entry.statusSummary(true, emptySet()))
        assertEquals("Test · 已开启 · 已连接", entry.statusSummary(true, setOf(entry.component)))
        assertEquals("Test · 已关闭", entry.statusSummary(false, setOf(entry.component)))
    }

    @Test fun installGrantsRespectCurrentProfileAndIgnoreDuplicateRows() {
        val queried = mutableListOf<String>()
        val allowed = confirmedInstallGrants(
            "app.first\napp.clone\napp.first\napp.otheruser\nNo operations.\n",
            setOf("app.first", "app.clone"),
        ) { pkg ->
            queried += pkg
            if (pkg == "app.first") "REQUEST_INSTALL_PACKAGES: allow; time=+1h"
            else "No operations.\nDefault mode: default"
        }
        assertEquals(listOf("app.first", "app.clone"), queried)
        assertEquals(setOf("app.first"), allowed)
    }

    @Test fun installDeclarationMatchesManifestPermissionNotAppOpsShortName() {
        assertEquals(true, requestsInstallPermission(arrayOf("android.permission.REQUEST_INSTALL_PACKAGES")))
        assertEquals(false, requestsInstallPermission(arrayOf(OP_INSTALL)))
        assertEquals(false, requestsInstallPermission(null))
        assertEquals(false, requestsInstallPermission(emptyArray()))
    }

    @Test fun explicitUidModeOverridesPackageMode() {
        val allowed = confirmedInstallGrants("com.example", setOf("com.example")) {
            "Uid mode: REQUEST_INSTALL_PACKAGES: ignore\nREQUEST_INSTALL_PACKAGES: allow"
        }
        assertEquals(emptySet<String>(), allowed)
    }

    @Test fun shellFailureIsNotAnEmptySuccess() {
        assertThrows(IllegalArgumentException::class.java) { checkedOutput(1, "") }
        assertEquals("", checkedOutput(0, ""))
    }

    @Test fun installRequiresPositiveConfirmation() {
        for (output in listOf("", "Failure [INSTALL_FAILED]", "Error: no Success")) {
            assertThrows(IllegalArgumentException::class.java) { installResult(output) }
        }
        for (output in listOf("Success", "Success: streamed 42 bytes", "Success: created install session [19]")) {
            assertEquals(output, installResult(output))
        }
    }

    @Test fun disablingRemovesBothSpellingsAndKeepsOthers() {
        assertEquals("b/.B", updatedServices("a/.A:b/.B:a/a.A", "a/a.A", false))
        assertEquals("", updatedServices("a/.A", "a/a.A", false))
    }

    @Test fun enablingDoesNotDuplicateShortNames() {
        assertEquals("a/a.A", updatedServices("a/.A", "a/a.A", true))
    }

    @Test fun enabledComponentsKeepsOnlyInstalledServices() {
        val installed = listOf(ServiceEntry("A", "a/a.A", "a", "App A"))
        assertEquals(setOf("a/a.A"), enabledComponents(setOf("a/a.A", "b/b.B"), installed))
    }

    private fun detect(vararg entries: String): ApkKind {
        val file = tmp.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { zip.putNextEntry(ZipEntry(it)); zip.closeEntry() }
        }
        return ApkAnalyzer.detect(file)
    }

    @Test fun rootManifestOverridesEmbeddedAssets() {
        assertEquals(ApkKind.SINGLE_APK, detect("assets/demo.apk", "stamp-cert-signed", "AndroidManifest.xml"))
        assertEquals(ApkKind.UNKNOWN, detect("assets/AndroidManifest.xml"))
    }

    @Test fun recognizesBundlesWithoutFilenameHints() {
        assertEquals(ApkKind.SPLIT_BUNDLE, detect("splits/base.apk"))
        assertEquals(ApkKind.ENCRYPTED, detect("stamp-cert-signed", "base.apk"))
    }
}
