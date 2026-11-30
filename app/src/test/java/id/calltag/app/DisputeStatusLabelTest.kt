package id.calltag.app

import id.calltag.app.ui.screens.disputeStatusLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class DisputeStatusLabelTest {
    @Test fun distinguishesModerationFromLocalDelivery() {
        assertEquals("Menunggu pemeriksaan lanjutan", disputeStatusLabel("NEEDS_INFO"))
        assertEquals("Sanggahan diterima", disputeStatusLabel("ACCEPTED"))
        assertEquals("Sanggahan ditolak", disputeStatusLabel("REJECTED"))
        assertEquals("Menunggu pengiriman", disputeStatusLabel("PENDING"))
        assertEquals("STATUS_BARU", disputeStatusLabel("STATUS_BARU"))
    }
}
