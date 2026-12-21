package com.insou.autoa11y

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
