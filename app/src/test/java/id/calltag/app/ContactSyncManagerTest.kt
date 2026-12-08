package id.calltag.app

import id.calltag.app.data.remote.dto.ContactSyncItemDto
import id.calltag.app.data.repository.ContactSyncManager
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactSyncManagerTest {

    @Test
    fun prepareContactEntriesNormalizesDeduplicatesAndFiltersSensitiveLabels() {
        val raw = listOf(
            "0812-3456-7890" to "  Budi   TI  5A ",
            "+6281234567890" to "Budi Ketua Kelas",
            "112" to "Darurat 112",
            "081311223344" to "A",
            "081311223355" to "Nomor 081311223355",
            "081311223366" to "Dosen dosen@kampus.ac.id",
            "081311223377" to "NIK 3201234567890001",
            "085700001111" to "Klinik Kampus Unpas"
        )

        val prepared = ContactSyncManager.prepareContactEntries(raw)
        assertEquals(2, prepared.items.size)
        assertEquals(6, prepared.skippedCount)
        assertEquals(
            ContactSyncItemDto("+6281234567890", "Budi Ketua Kelas"),
            prepared.items[0]
        )
        assertEquals(
            ContactSyncItemDto("+6285700001111", "Klinik Kampus Unpas"),
            prepared.items[1]
        )
    }

    @Test
    fun chunkContactEntriesSplitsInBatchesOf200() {
        val items = (1..450).map { idx ->
            ContactSyncItemDto("+62812" + idx.toString().padStart(8, '0'), "Kontak $idx")
        }
        val chunks = ContactSyncManager.chunkContactEntries(items, 200)
        assertEquals(3, chunks.size)
        assertEquals(200, chunks[0].size)
        assertEquals(200, chunks[1].size)
        assertEquals(50, chunks[2].size)
    }
}

