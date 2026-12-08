package id.calltag.app.data.repository

import android.content.Context
import android.provider.ContactsContract
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.data.remote.dto.ContactSyncItemDto
import id.calltag.app.data.remote.dto.ContactSyncRequestDto
import id.calltag.app.util.LocalContactChecker
import id.calltag.app.util.PhoneNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

data class PreparedContactBatch(
    val items: List<ContactSyncItemDto>,
    val skippedCount: Int
)

data class ContactSyncProgress(
    val currentBatch: Int,
    val totalBatches: Int,
    val processedItems: Int,
    val totalItems: Int
)

data class ContactSyncSummary(
    val accepted: Int,
    val skipped: Int,
    val pruned: Int,
    val totalContributed: Int
)

class ContactSyncManager(
    private val context: Context,
    private val repository: CallTagRepository,
    private val preferences: CallTagPreferences,
    private val schedulePeriodicSync: () -> Unit = {},
    private val cancelPeriodicSync: () -> Unit = {}
) {

    suspend fun syncDeviceContacts(
        onProgress: (ContactSyncProgress) -> Unit = {}
    ): Result<ContactSyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            repository.ensureDeviceAuthenticated().getOrThrow()
            check(LocalContactChecker.hasContactsPermission(context)) {
                "Izin akses kontak belum diberikan."
            }

            val rawPairs = readMinimalDeviceContacts()
            val prepared = prepareContactEntries(rawPairs)

            if (prepared.items.isEmpty()) {
                val del = repository.deleteSyncedContacts().getOrThrow()
                preferences.recordContactSyncResult(
                    syncedAtMs = System.currentTimeMillis(),
                    totalContributed = 0,
                    autoEnabled = true
                )
                schedulePeriodicSync()
                return@runCatching ContactSyncSummary(
                    accepted = 0,
                    skipped = prepared.skippedCount,
                    pruned = del.deletedCount.toInt(),
                    totalContributed = 0
                )
            }

            val chunks = chunkContactEntries(prepared.items, CHUNK_SIZE)
            val syncSessionId = UUID.randomUUID().toString()
            var totalAccepted = 0
            var totalSkipped = prepared.skippedCount
            var totalPruned = 0
            var latestTotalContributed = 0

            for ((idx, chunk) in chunks.withIndex()) {
                onProgress(
                    ContactSyncProgress(
                        currentBatch = idx + 1,
                        totalBatches = chunks.size,
                        processedItems = idx * CHUNK_SIZE,
                        totalItems = prepared.items.size
                    )
                )
                val isLast = idx == chunks.lastIndex
                val resp = repository.syncContactsBatch(
                    ContactSyncRequestDto(
                        contacts = chunk,
                        syncSessionId = syncSessionId,
                        isFinalBatch = isLast,
                        pruneRemoved = isLast
                    )
                )
                totalAccepted += resp.accepted
                totalSkipped += resp.skipped
                totalPruned += resp.pruned
                latestTotalContributed = resp.totalContributed
            }

            onProgress(
                ContactSyncProgress(
                    currentBatch = chunks.size,
                    totalBatches = chunks.size,
                    processedItems = prepared.items.size,
                    totalItems = prepared.items.size
                )
            )
            preferences.recordContactSyncResult(
                syncedAtMs = System.currentTimeMillis(),
                totalContributed = latestTotalContributed,
                autoEnabled = true
            )
            schedulePeriodicSync()

            ContactSyncSummary(
                accepted = totalAccepted,
                skipped = totalSkipped,
                pruned = totalPruned,
                totalContributed = latestTotalContributed
            )
        }
    }

    suspend fun revokeAndDeleteSyncedContacts(): Result<Int> = withContext(Dispatchers.IO) {
        val res = repository.deleteSyncedContacts().map { it.deletedCount.toInt() }
        if (res.isSuccess) {
            cancelPeriodicSync()
            preferences.clearContactSyncMetadata()
        }
        res
    }

    private fun readMinimalDeviceContacts(): List<Pair<String, String>> {
        val pairs = mutableListOf<Pair<String, String>>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            null
        )?.use { cursor ->
            val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            if (phoneIdx < 0 || nameIdx < 0) return@use
            while (cursor.moveToNext()) {
                val phone = cursor.getString(phoneIdx).orEmpty()
                val name = cursor.getString(nameIdx).orEmpty()
                pairs.add(phone to name)
            }
        }
        return pairs
    }

    companion object {
        const val CHUNK_SIZE = 200
        const val MAX_LOCAL_CONTACTS_PER_SYNC = 5000

        private val REGEX_EMAIL = Regex("(?i)[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}")
        private val REGEX_DIGITS_LONG = Regex("\\b\\d{8,16}\\b")
        private val REGEX_PHONE_IN_LABEL = Regex("(^|[^\\w])(\\+62|62|0)[\\s\\-]?8(?:\\d[\\s\\-]?){6,11}\\d\\b")

        fun prepareContactEntries(rawPairs: List<Pair<String, String>>): PreparedContactBatch {
            val deduped = LinkedHashMap<String, String>()
            var skipped = 0

            for ((rawPhone, rawLabel) in rawPairs) {
                val e164 = PhoneNormalizer.normalizeToE164(rawPhone)
                if (!e164.startsWith("+")) {
                    skipped++
                    continue
                }
                val digits = e164.drop(1)
                if (digits.length !in 8..15) {
                    skipped++
                    continue
                }
                val cleanLabel = sanitizeContactLabel(rawLabel, digits)
                if (cleanLabel == null) {
                    skipped++
                    continue
                }
                if (deduped.size >= MAX_LOCAL_CONTACTS_PER_SYNC && !deduped.containsKey(e164)) {
                    skipped++
                    continue
                }
                if (deduped.containsKey(e164)) {
                    skipped++
                }
                deduped[e164] = cleanLabel
            }

            val items = deduped.map { (phone, label) -> ContactSyncItemDto(phone = phone, label = label) }
            return PreparedContactBatch(items = items, skippedCount = skipped)
        }

        fun chunkContactEntries(
            items: List<ContactSyncItemDto>,
            chunkSize: Int = CHUNK_SIZE
        ): List<List<ContactSyncItemDto>> {
            val effectiveSize = chunkSize.coerceAtLeast(1)
            if (items.isEmpty()) return emptyList()
            return items.chunked(effectiveSize)
        }

        private fun sanitizeContactLabel(rawLabel: String, phoneDigits: String): String? {
            val collapsed = rawLabel.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            if (collapsed.length < 2) return null
            val bounded = if (collapsed.length > 40) collapsed.take(40).trimEnd() else collapsed
            if (bounded.length < 2) return null
            if (bounded.count { it.isLetter() } < 2) return null

            val labelDigits = bounded.filter { it.isDigit() }
            if (labelDigits.length >= 7) {
                val labelSuffix = labelDigits.removePrefix("62").removePrefix("0")
                val phoneSuffix = phoneDigits.removePrefix("62").removePrefix("0")
                if (labelDigits == phoneDigits || (labelSuffix.isNotEmpty() && labelSuffix == phoneSuffix)) {
                    return null
                }
            }
            if (REGEX_EMAIL.containsMatchIn(bounded) || REGEX_DIGITS_LONG.containsMatchIn(bounded) || REGEX_PHONE_IN_LABEL.containsMatchIn(bounded)) {
                return null
            }
            return bounded
        }
    }
}

