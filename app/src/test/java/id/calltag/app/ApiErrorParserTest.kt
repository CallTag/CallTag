package id.calltag.app

import id.calltag.app.data.remote.extractServerErrorMessageFromBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ApiErrorParserTest {

    @Test
    fun extractsMessageFromValidBackendErrorJson() {
        val body = """{"success":false,"code":400,"message":"Tanggal kejadian harus menggunakan format YYYY-MM-DD","data":null}"""
        assertEquals(
            "Tanggal kejadian harus menggunakan format YYYY-MM-DD",
            extractServerErrorMessageFromBody(body)
        )
    }

    @Test
    fun ignoresHtmlMalformedOrEmptyBodies() {
        assertNull(extractServerErrorMessageFromBody(null))
        assertNull(extractServerErrorMessageFromBody(""))
        assertNull(extractServerErrorMessageFromBody("   "))
        assertNull(extractServerErrorMessageFromBody("<html><body>502 Bad Gateway</body></html>"))
        assertNull(extractServerErrorMessageFromBody("""{"success":false,"message":"   "}"""))
        assertNull(extractServerErrorMessageFromBody("{not-json"))
    }

    @Test
    fun capsOverlyLongMessagesCleanly() {
        val longMsg = "A".repeat(350)
        val body = """{"success":false,"message":"$longMsg"}"""
        val parsed = extractServerErrorMessageFromBody(body)
        assertEquals(240, parsed?.length)
    }
}

