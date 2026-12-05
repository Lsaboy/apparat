package com.omniforge.apparat.engine.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ZipEngineTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun testCreateInspectAndExtractUnencryptedZip() {
        val f1 = tmp.newFile("hello.txt").apply { writeText("Hello Apparat") }
        val f2 = tmp.newFile("dup.txt").apply { writeText("Second copy") }
        val zipOut = File(tmp.root, "bundle.zip")

        ZipEngine.createZipFromFiles(listOf(f1 to "hello.txt", f2 to "hello.txt"), zipOut)
        val inspection = ZipEngine.inspectZipFile(zipOut)
        assertFalse(inspection.isEncrypted)
        assertEquals(2, inspection.entries.size)
        assertEquals("hello.txt", inspection.entries[0].name)
        assertEquals("hello (1).txt", inspection.entries[1].name)

        val extractDir = tmp.newFolder("out")
        val extracted = ZipEngine.extractZipFile(zipOut, extractDir)
        assertEquals(2, extracted.size)
        assertEquals("Hello Apparat", File(extractDir, "hello.txt").readText())
        assertEquals("Second copy", File(extractDir, "hello (1).txt").readText())
    }

    @Test
    fun testEncryptedZipRoundTripAndWrongPassword() {
        val f1 = tmp.newFile("secret.txt").apply { writeText("Top Secret") }
        val zipOut = File(tmp.root, "secret.zip")

        ZipEngine.createZipFromFiles(listOf(f1 to "secret.txt"), zipOut, password = "pass123")
        val inspection = ZipEngine.inspectZipFile(zipOut)
        assertTrue(inspection.isEncrypted)

        val badDir = tmp.newFolder("bad")
        var failed = false
        try {
            ZipEngine.extractZipFile(zipOut, badDir, password = "wrong")
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)

        val okDir = tmp.newFolder("ok")
        val extracted = ZipEngine.extractZipFile(zipOut, okDir, password = "pass123")
        assertEquals(1, extracted.size)
        assertEquals("Top Secret", extracted[0].readText())
    }
}
