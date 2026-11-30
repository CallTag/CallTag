package id.calltag.app

import id.calltag.app.data.local.OfflineSeedData
import id.calltag.app.ui.screens.buildEmergencyGeoUri
import id.calltag.app.ui.screens.buildWhatsAppEmergencyUrl
import id.calltag.app.ui.screens.distanceKmFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyUxHelperTest {

    @Test
    fun offlineLocalEmergencyContactsHaveValidIndonesiaCoordinates() {
        val locals = OfflineSeedData.getInitialEmergencyContacts().filter { it.scope == "LOCAL" }
        assertTrue("Daftar posko lokal offline tidak boleh kosong", locals.isNotEmpty())
        locals.forEach { contact ->
            val lat = contact.latitude
            val lng = contact.longitude
            assertNotNull("${contact.code} wajib memiliki latitude offline", lat)
            assertNotNull("${contact.code} wajib memiliki longitude offline", lng)
            assertTrue("${contact.code} latitude di luar Indonesia: $lat", lat!! in -11.5..6.5)
            assertTrue("${contact.code} longitude di luar Indonesia: $lng", lng!! in 95.0..141.5)
        }

        val nearestFromBandung = locals.minByOrNull {
            it.distanceKmFrom(-6.9175, 107.6365) ?: Double.POSITIVE_INFINITY
        }
        assertEquals("ID-JB-BDG-DAMKAR-01", nearestFromBandung?.code)
    }

    @Test
    fun buildWhatsAppEmergencyUrlNormalizesLocalNumbersAndAttachesGps() {
        val withLocation = buildWhatsAppEmergencyUrl(
            whatsappNumber = "0899-0997-113",
            template = "Halo Damkar, butuh bantuan di lokasi:",
            latitude = -6.9175,
            longitude = 107.6365
        )
        assertNotNull(withLocation)
        assertTrue(withLocation!!.startsWith("https://wa.me/628990997113?text="))
        assertTrue(withLocation.contains("maps.google.com"))
        assertTrue(withLocation.contains("-6.917500"))
        assertTrue(withLocation.contains("107.636500"))

        val withoutLocation = buildWhatsAppEmergencyUrl(
            whatsappNumber = "+62811207113",
            template = "",
            latitude = null,
            longitude = null
        )
        assertNotNull(withoutLocation)
        assertTrue(withoutLocation!!.startsWith("https://wa.me/62811207113?text="))
        assertTrue(!withoutLocation.contains("maps.google.com"))

        assertNull(buildWhatsAppEmergencyUrl("", "Halo", null, null))
        assertNull(buildWhatsAppEmergencyUrl("112", "Halo", null, null))
    }

    @Test
    fun buildEmergencyGeoUriFormatsCoordinatesAndLabel() {
        val uri = buildEmergencyGeoUri(-6.1615, 106.8131, "Damkar DKI Jakarta")
        assertNotNull(uri)
        assertTrue(uri!!.startsWith("geo:-6.161500,106.813100?q=-6.161500,106.813100("))
        assertTrue(uri.contains("Damkar%20DKI%20Jakarta"))
        assertNull(buildEmergencyGeoUri(null, 106.8131, "Damkar"))
        assertNull(buildEmergencyGeoUri(-6.1615, null, "Damkar"))
    }
}

