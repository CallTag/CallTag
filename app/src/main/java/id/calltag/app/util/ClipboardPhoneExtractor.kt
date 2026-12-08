package id.calltag.app.util

/**
 * Mengekstrak satu nomor telepon Indonesia / E.164 valid dari teks papan klip (mis. salinan WhatsApp grup)
 * tanpa salah memicu pada kalimat biasa atau angka pendek.
 */
object ClipboardPhoneExtractor {

    private val PHONE_CANDIDATE = Regex("""(?<!\d)(?:\+62|62|0|8)[0-9\s\-()]{6,17}[0-9](?!\d)""")

    fun extractPhoneOrNull(rawClipboardText: String?): String? {
        if (rawClipboardText.isNullOrBlank()) return null
        val trimmed = rawClipboardText.trim()
        if (trimmed.length > 160) return null

        val match = PHONE_CANDIDATE.find(trimmed) ?: return null
        val candidate = match.value.trim()
        val normalized = PhoneNormalizer.normalizeToE164(candidate)
        if (!normalized.startsWith("+")) return null
        val digits = normalized.drop(1)
        if (digits.length !in 8..15) return null
        return normalized
    }
}

