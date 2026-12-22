package com.sbhatla.fourkw.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test
    fun `equal versions are not newer`() {
        assertFalse(Updater.isNewer("v0.2.0", "0.2.0"))
        assertEquals(0, Updater.compareVersions("0.2.0", "0.2.0"))
    }

    @Test
    fun `an older release is not newer`() {
        assertFalse(Updater.isNewer("v0.1.9", "0.2.0"))
        assertFalse(Updater.isNewer("v0.1.0", "1.0.0"))
    }

    @Test
    fun `a greater segment is newer`() {
        assertTrue(Updater.isNewer("v0.2.1", "0.2.0"))
        assertTrue(Updater.isNewer("v1.0.0", "0.9.9"))
    }

    @Test
    fun `the v prefix is optional on either side`() {
        assertTrue(Updater.isNewer("0.3.0", "v0.2.0"))
        assertEquals(0, Updater.compareVersions("v1.2.3", "1.2.3"))
    }

    @Test
    fun `segments compare as numbers, not text`() {
        assertTrue(Updater.isNewer("v0.10.0", "0.9.0"))
        assertFalse(Updater.isNewer("v0.9.0", "0.10.0"))
    }

    @Test
    fun `missing segments count as zero`() {
        assertEquals(0, Updater.compareVersions("1.2", "1.2.0"))
        assertFalse(Updater.isNewer("v1.2", "1.2.0"))
        assertTrue(Updater.isNewer("v1.2.0.1", "1.2"))
        assertFalse(Updater.isNewer("v1", "1.0.1"))
    }

    @Test
    fun `parses a release and picks the first apk asset`() {
        val release = Updater.parseRelease(
            """
            {
              "tag_name": "v0.2.1",
              "name": "4kw 0.2.1",
              "body": "Fixes the timeline.\r\n",
              "html_url": "https://github.com/s-bhatla/4kw/releases/tag/v0.2.1",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt", "size": 12},
                {"name": "4kw-0.2.1.apk", "browser_download_url": "https://example.com/4kw-0.2.1.apk", "size": 9876543},
                {"name": "4kw-0.2.1-debug.apk", "browser_download_url": "https://example.com/debug.apk", "size": 1}
              ]
            }
            """.trimIndent(),
        )
        assertEquals("v0.2.1", release.tag)
        assertEquals("0.2.1", release.version)
        assertEquals("4kw 0.2.1", release.name)
        assertEquals("Fixes the timeline.", release.notes)
        assertEquals("https://github.com/s-bhatla/4kw/releases/tag/v0.2.1", release.pageUrl)
        assertEquals(Asset("4kw-0.2.1.apk", "https://example.com/4kw-0.2.1.apk", 9876543L), release.apk)
    }

    @Test
    fun `a release without an apk asset has no apk`() {
        val release = Updater.parseRelease(
            """
            {
              "tag_name": "v0.3.0",
              "name": "",
              "body": null,
              "html_url": "https://github.com/s-bhatla/4kw/releases/tag/v0.3.0",
              "assets": [
                {"name": "source.zip", "browser_download_url": "https://example.com/source.zip", "size": 100}
              ]
            }
            """.trimIndent(),
        )
        assertNull(release.apk)
        assertEquals("v0.3.0", release.name)
        assertEquals("", release.notes)
    }

    @Test
    fun `a release with no assets field has no apk`() {
        val release = Updater.parseRelease("""{"tag_name": "0.4.0", "html_url": "https://example.com"}""")
        assertNull(release.apk)
        assertEquals("0.4.0", release.version)
    }
}
