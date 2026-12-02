package com.c1131g.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun comparesVersionsNumberByNumber() {
        assertTrue(isNewerVersion("1.10", "1.9"))
        assertTrue(isNewerVersion("v1.2.1", "1.2"))
        assertFalse(isNewerVersion("1.2", "1.2"))
        assertFalse(isNewerVersion("1.1", "1.2"))
    }

    @Test
    fun readsTheApkFromAGitHubRelease() {
        val body = """{"tag_name":"v1.3","body":"Settings update","assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt"},{"name":"Crem-1.3-abc1234.apk","browser_download_url":"https://x/Crem.apk"}]}"""
        assertEquals(AppRelease("1.3", "https://x/Crem.apk", "Settings update"), parseRelease(body))
    }

    @Test
    fun ignoresAReleaseWithoutAnApk() {
        assertNull(parseRelease("""{"tag_name":"v1.3","assets":[]}"""))
    }
}
