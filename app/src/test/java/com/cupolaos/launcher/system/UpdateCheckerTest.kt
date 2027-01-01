package com.cupolaos.launcher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    private val validSha = "c52e8ed6e7694925cc717dbd2611c4fac3322f4a0c4c4f4e032db880245c2b2e"

    @Test
    fun parseMetadataJson_acceptsValidPayload() {
        val raw = """
            {
              "versionCode": 2,
              "versionName": "1.0.1",
              "sha256": "$validSha",
              "sizeBytes": 261993,
              "notes": "Self-update + head-unit audio fixes"
            }
        """.trimIndent()
        val meta = UpdateChecker.parseMetadataJson(raw)
        assertNotNull(meta)
        assertEquals(2, meta!!.versionCode)
        assertEquals("1.0.1", meta.versionName)
        assertEquals(validSha, meta.sha256)
        assertEquals(261993L, meta.sizeBytes)
        assertEquals("Self-update + head-unit audio fixes", meta.notes)
    }

    @Test
    fun parseMetadataJson_rejectsInvalidShaVersionOrJson() {
        assertNull(UpdateChecker.parseMetadataJson("""{"versionCode":0,"versionName":"1.0.1","sha256":"$validSha"}"""))
        assertNull(UpdateChecker.parseMetadataJson("""{"versionCode":2,"versionName":"","sha256":"$validSha"}"""))
        assertNull(UpdateChecker.parseMetadataJson("""{"versionCode":2,"versionName":"1.0.1","sha256":"tooshort"}"""))
        assertNull(UpdateChecker.parseMetadataJson("""{"versionCode":2,"versionName":"1.0.1","sha256":"zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"}"""))
        assertNull(UpdateChecker.parseMetadataJson("not-json"))
    }

    @Test
    fun isUpdateAvailable_comparesVersionCodesStrictly() {
        val remote = UpdateMetadata(2, "1.0.1", validSha, 260_000L, "")
        assertTrue(UpdateChecker.isUpdateAvailable(1, remote))
        assertFalse(UpdateChecker.isUpdateAvailable(2, remote))
        assertFalse(UpdateChecker.isUpdateAvailable(3, remote))
    }

    @Test
    fun computeSha256Hex_matchesKnownVector() {
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            UpdateChecker.computeSha256Hex("hello".toByteArray())
        )
    }
}
