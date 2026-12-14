package id.calltag.app

import id.calltag.app.util.INVITE_DOWNLOAD_URL
import id.calltag.app.util.buildInviteShareText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InviteShareHelperTest {

    @Test
    fun buildInviteShareText_containsDownloadUrlAndCoreMessage() {
        val text = buildInviteShareText()
        assertTrue(text.contains("CallTag"))
        assertTrue(text.contains(INVITE_DOWNLOAD_URL))
        assertTrue(text.contains("Mode Fokus"))
        assertFalse(text.contains("Kuliah"))
        assertFalse(text.contains("teman kelas"))
    }
}

