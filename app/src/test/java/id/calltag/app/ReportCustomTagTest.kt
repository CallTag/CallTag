package id.calltag.app

import id.calltag.app.data.remote.dto.ScamCategories
import id.calltag.app.data.repository.CallTagRepository
import id.calltag.app.util.PhoneNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportCustomTagTest {

    @Test
    fun allScamCategoriesProduceNonBlankDefaultTagsWithin40Chars() {
        for (category in ScamCategories.ALL) {
            val defaultTag = PhoneNormalizer.getDefaultReportTag(category)
            assertTrue("Default tag untuk $category tidak boleh kosong", defaultTag.isNotBlank())
            assertTrue(
                "Default tag untuk $category melebihi ${PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH} karakter: ${defaultTag.length}",
                defaultTag.length <= PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH
            )
            assertEquals(defaultTag, PhoneNormalizer.resolveEffectiveReportTag(category, ""))
            assertEquals(defaultTag, PhoneNormalizer.resolveEffectiveReportTag(category, "   "))
        }
    }

    @Test
    fun customTagPreservesTrimmedInputAndFallbackTruncatesUnknownCategory() {
        assertEquals(
            "Kurir Paket APK",
            PhoneNormalizer.resolveEffectiveReportTag(ScamCategories.APK_SNIFFING, "  Kurir Paket APK  ")
        )

        val unknownFallback = PhoneNormalizer.getDefaultReportTag("KATEGORI_SANGAT_PANJANG_MELEBIHI_BATAS_MAKSIMAL_40_KARAKTER")
        assertTrue(unknownFallback.isNotBlank())
        assertTrue(unknownFallback.length <= PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH)

        val blankFallback = PhoneNormalizer.getDefaultReportTag(null)
        assertTrue(blankFallback.isNotBlank())
        assertTrue(blankFallback.length <= PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH)
    }

    @Test
    fun repositoryTagValidationEnforcesNonBlankAndMax40Chars() {
        val exact40 = "a".repeat(PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH)
        assertEquals(exact40, CallTagRepository.validateAndTrimReportTag("  $exact40  "))

        assertThrows(IllegalArgumentException::class.java) {
            CallTagRepository.validateAndTrimReportTag("   ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CallTagRepository.validateAndTrimReportTag("a".repeat(PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH + 1))
        }
    }
}
