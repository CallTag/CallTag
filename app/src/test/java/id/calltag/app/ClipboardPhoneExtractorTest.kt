package id.calltag.app

import id.calltag.app.util.ClipboardPhoneExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardPhoneExtractorTest {

    @Test
    fun extractsPhoneFromWhatsAppCopyAndRejectsProseOrShortNumbers() {
        assertEquals("+6281234567890", ClipboardPhoneExtractor.extractPhoneOrNull("0812-3456-7890"))
        assertEquals(
            "+6281399887766",
            ClipboardPhoneExtractor.extractPhoneOrNull("Hubungi kurir di +62 813-9988-7766 ya")
        )
        assertNull(ClipboardPhoneExtractor.extractPhoneOrNull("Tugas dikumpulkan besok jam 10 pagi"))
        assertNull(ClipboardPhoneExtractor.extractPhoneOrNull("12345"))
        assertNull(ClipboardPhoneExtractor.extractPhoneOrNull(null))
    }
}

