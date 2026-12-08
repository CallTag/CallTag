package id.calltag.app.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/**
 * Helper cepat (< 20 ms) untuk memeriksa izin dan keberadaan nomor di buku kontak lokal perangkat.
 * Hanya mengecek kolom `_ID` via `PhoneLookup.CONTENT_FILTER_URI` tanpa membaca detail lain.
 */
object LocalContactChecker {

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun isSavedInContacts(context: Context, rawNumber: String?): Boolean {
        if (rawNumber.isNullOrBlank() || !hasContactsPermission(context)) return false
        val candidates = linkedSetOf<String>()
        val trimmed = rawNumber.trim().removePrefix("tel:").trim()
        if (trimmed.isNotBlank()) candidates.add(trimmed)
        val normalized = PhoneNormalizer.normalizeToE164(trimmed)
        if (normalized.isNotBlank()) {
            candidates.add(normalized)
            if (normalized.startsWith("+62") && normalized.length > 4) {
                candidates.add("0" + normalized.substring(3))
            }
        }
        return candidates.any { candidate -> queryPhoneLookup(context, candidate) }
    }

    private fun queryPhoneLookup(context: Context, phoneQuery: String): Boolean {
        return runCatching {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneQuery)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        }.getOrDefault(false)
    }
}

