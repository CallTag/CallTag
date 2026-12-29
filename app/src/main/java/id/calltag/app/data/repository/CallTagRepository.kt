package id.calltag.app.data.repository

import android.util.Base64
import id.calltag.app.BuildConfig
import id.calltag.app.data.local.MAX_REPORT_EVIDENCE_BYTES
import id.calltag.app.data.local.OfflineSeedData
import id.calltag.app.data.local.ReportEvidenceStore
import id.calltag.app.data.local.dao.CallScreeningLogDao
import id.calltag.app.data.local.dao.EmergencyContactDao
import id.calltag.app.data.local.dao.PendingDisputeDao
import id.calltag.app.data.local.dao.PendingReportDao
import id.calltag.app.data.local.dao.PhoneTagDao
import id.calltag.app.data.local.dao.SyncStateDao
import id.calltag.app.data.local.dao.VerifiedNumberDao
import id.calltag.app.data.local.entity.CachedPhoneTag
import id.calltag.app.data.local.entity.CachedVerifiedNumber
import id.calltag.app.data.local.entity.CallScreeningLog
import id.calltag.app.data.local.entity.EmergencyContact
import id.calltag.app.data.local.entity.PendingDisputeEntity
import id.calltag.app.data.local.entity.PendingReportEntity
import id.calltag.app.data.local.entity.SyncStateEntity
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.data.preferences.SessionAccessPolicy
import id.calltag.app.data.remote.ApiService
import id.calltag.app.data.remote.extractServerErrorMessage
import id.calltag.app.data.remote.dto.ContactSyncDeleteDto
import id.calltag.app.data.remote.dto.ContactSyncRequestDto
import id.calltag.app.data.remote.dto.ContactSyncResponseDto
import id.calltag.app.data.remote.dto.ContactSyncStatusDto
import id.calltag.app.data.remote.dto.GoogleLoginRequestDto
import id.calltag.app.data.remote.dto.DisputeRequestDto
import id.calltag.app.data.remote.dto.DisputeResponseDto
import id.calltag.app.data.remote.dto.EmergencyDirectoryDto
import id.calltag.app.data.remote.dto.FeedbackRequestDto
import id.calltag.app.data.remote.dto.FeedbackResponseDto
import id.calltag.app.data.remote.dto.LookupDataDto
import id.calltag.app.data.remote.dto.MeResponseDto
import id.calltag.app.data.remote.dto.OfficialChannelDto
import id.calltag.app.data.remote.dto.PhoneTagDto
import id.calltag.app.data.remote.dto.ReportRequestDto
import id.calltag.app.data.remote.dto.ReportResponseDto
import id.calltag.app.data.remote.dto.ReputationLevels
import id.calltag.app.data.remote.dto.ScamCategories
import id.calltag.app.data.remote.dto.SpamReportItemDto
import id.calltag.app.data.remote.dto.VerifiedNumberDto
import id.calltag.app.util.PhoneNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.system.measureNanoTime

enum class LookupAvailability {
    AVAILABLE,
    NOT_FOUND,
    UNAVAILABLE
}

enum class LookupDisplayStatus {
    DANGER_SCAM,
    SPAM,
    SUSPICIOUS,
    VERIFIED,
    COMMUNITY_TAGGED,
    CLEAN_OBSERVED,
    UNKNOWN,
    OFFLINE
}

enum class ConfidenceTier {
    HIGH,
    MEDIUM,
    LOW,
    NONE
}

data class ScreeningLookupResult(
    val phoneTag: CachedPhoneTag,
    val source: String, // SERVER, FIXTURE, CACHE
    val lookupLatencyMs: Double = 0.0,
    val availability: LookupAvailability = LookupAvailability.AVAILABLE,
    val displayStatus: LookupDisplayStatus = LookupDisplayStatus.UNKNOWN,
    val isStale: Boolean = false
)

data class FullPhoneLookupResult(
    val phoneTag: CachedPhoneTag,
    val categoryBreakdown: Map<String, Int>,
    val recentReports: List<SpamReportItemDto>,
    val source: String, // SERVER, FIXTURE, CACHE, OFFLINE
    val lookupLatencyMs: Double,
    val availability: LookupAvailability = LookupAvailability.AVAILABLE,
    val displayStatus: LookupDisplayStatus = LookupDisplayStatus.UNKNOWN,
    val confidence: ConfidenceTier = ConfidenceTier.NONE,
    val isStale: Boolean = false,
    val statusHeadline: String = "Belum ada data tentang nomor ini",
    val statusSubtext: String = "",
    val verifiedLabel: String? = null,
    val fetchedAtEpochMs: Long = phoneTag.fetchedAtEpochMs,
    val verifiedSourceUrl: String? = null,
    val verifiedAt: String? = null,
    val verifiedExpiresAt: String? = null,
    val tags: List<id.calltag.app.data.remote.dto.TagCountDto> = emptyList()
)

data class OfflineCacheStats(
    val syncVersion: Long,
    val cachedPhoneCount: Int,
    val emergencyContactsCount: Int
)

/**
 * Repository utama berarsitektur Offline-First yang menggabungkan Room Database (Local Cache)
 * dan Retrofit `ApiService` sesuai kontrak resmi `CallTag` v2.
 */
class CallTagRepository(
    private val phoneTagDao: PhoneTagDao,
    private val emergencyContactDao: EmergencyContactDao,
    private val callScreeningLogDao: CallScreeningLogDao,
    private val apiService: ApiService,
    private val fastScreeningApiService: ApiService,
    private val preferences: CallTagPreferences,
    private val pendingReportDao: PendingReportDao? = null,
    private val pendingDisputeDao: PendingDisputeDao? = null,
    private val syncStateDao: SyncStateDao? = null,
    private val reportEvidenceStore: ReportEvidenceStore? = null,
    private val schedulePendingReports: () -> Unit = {},
    private val verifiedNumberDao: VerifiedNumberDao? = null,
    private val cancelContactSync: () -> Unit = {}
) {

    private val sessionOperations = Mutex()

    /** Pengguna yang belum masuk tidak didaftarkan otomatis ke backend. */
    suspend fun ensureDeviceAuthenticated(): Result<String> = runCatching {
        check(preferences.isLoggedInSync()) { "Masuk akun untuk membuka fitur ini." }
        preferences.getAccessTokenSync().also { check(it.isNotBlank()) { "Sesi berakhir. Silakan masuk kembali." } }
    }

    suspend fun logout() = sessionOperations.withLock {
        val owner = preferences.sessionIdSync()
        pendingReportDao?.observeAll()?.first()?.filter {
            SessionAccessPolicy.canAccessOwnedReport(owner, preferences.reportOwnerSync(it.localId)) && it.status in setOf("PENDING", "SENDING")
        }?.forEach { pendingReportDao?.update(it.copy(status = "PAUSED", lastError = "Sesi berakhir; laporan tidak dikirim.")) }
        cancelContactSync()
        preferences.clearContactSyncMetadata()
        preferences.clearSession()
    }

    suspend fun clearLocalCache() {
        phoneTagDao.deleteAllServerCache()
        syncStateDao?.upsert(SyncStateEntity(id = 1))
    }

    suspend fun checkBackendHealth(): Result<String> = runCatching {
        val response = withTimeoutOrNull(2500L) { apiService.getHealth() }
            ?: error("Backend tidak merespons.")
        response.body()?.close()
        response.errorBody()?.close()
        check(response.isSuccessful) { "Backend bermasalah (HTTP ${response.code()})." }
        "Backend terhubung"
    }

    /**
     * Digunakan oleh CallTagScreeningService saat panggilan masuk berdering:
     * 1. Cek Room Database lokal terlebih dahulu (< 20 ms).
     * 2. Jika belum ada di Room DB dan perangkat online, panggil `GET /api/v1/phones/{e164}`
     *    dengan batas timeout ketat 800 ms, lalu simpan hasilnya bila `found == true`.
     */
    suspend fun screenIncomingPhone(rawPhone: String): ScreeningLookupResult? {
        if (rawPhone.contains('*')) return null
        val e164 = PhoneNormalizer.normalizeToE164(rawPhone)
        if (e164.isEmpty()) return null
        if (PhoneNormalizer.isEmergencyOrShortCode(rawPhone)) return null

        val now = System.currentTimeMillis()
        var cached: CachedPhoneTag? = null
        val elapsedNanos = measureNanoTime {
            cached = phoneTagDao.getByPhone(e164)
        }
        val localMs = (elapsedNanos / 1_000_000.0)
        val localHit = cached?.takeUnless { it.source.equals("FIXTURE", ignoreCase = true) }
        val cacheFreshEnough = localHit != null && (
            localHit.reputationLevel.equals(ReputationLevels.DANGER_SCAM, ignoreCase = true) ||
                (now - localHit.fetchedAtEpochMs) <= 5L * 60L * 1000L
            )
        if (cacheFreshEnough && localHit != null) {
            val resolved = resolveLookupResult(e164, LookupAvailability.AVAILABLE, localHit.copy(verifiedLabel = null), now)
            return ScreeningLookupResult(
                phoneTag = localHit,
                source = localHit.source,
                lookupLatencyMs = localMs,
                availability = resolved.availability,
                displayStatus = resolved.displayStatus,
                isStale = resolved.isStale
            )
        }

        // Batas timeout ketat 800 ms ke endpoint resmi GET /api/v1/phones/{e164}
        val remoteDto = withTimeoutOrNull(800L) {
            runCatching {
                fastScreeningApiService.getPhoneDetails(e164).data
            }.getOrNull()
        }

        if (remoteDto == null) {
            if (localHit != null) {
                val resolved = resolveLookupResult(e164, LookupAvailability.AVAILABLE, localHit.copy(verifiedLabel = null), now)
                return ScreeningLookupResult(
                    phoneTag = localHit,
                    source = localHit.source,
                    lookupLatencyMs = localMs,
                    availability = resolved.availability,
                    displayStatus = resolved.displayStatus,
                    isStale = resolved.isStale
                )
            }
            return null
        }

        if (!remoteDto.found) {
            if (localHit != null) {
                phoneTagDao.deleteByPhone(e164)
            }
            return null
        }

        val entity = mapLookupDtoToEntity(e164, remoteDto, now)
        phoneTagDao.upsert(entity)
        val resolved = resolveLookupResult(
            e164 = e164,
            availability = LookupAvailability.AVAILABLE,
            entity = entity,
            nowEpochMs = now,
            hasPositiveCommunityTags = remoteDto.tags.any { it.count > 0 }
        )
        return ScreeningLookupResult(
            phoneTag = entity,
            source = "SERVER",
            lookupLatencyMs = localMs,
            availability = LookupAvailability.AVAILABLE,
            displayStatus = resolved.displayStatus,
            isStale = false
        )
    }

    /**
     * Pencarian manual nomor telepon dari HomeScreen (model 2 dimensi T-303):
     * - Tidak pernah mengarang status `CLEAN` atau `"Nomor Aman"` ketika nomor belum terdaftar atau offline.
     */
    suspend fun lookupPhoneFull(rawPhone: String): FullPhoneLookupResult? {
        if (rawPhone.contains('*')) return null
        val e164 = PhoneNormalizer.normalizeToE164(rawPhone)
        if (e164.isEmpty()) return null

        val now = System.currentTimeMillis()
        var localTag: CachedPhoneTag? = null
        val localNanos = measureNanoTime {
            localTag = phoneTagDao.getByPhone(e164)
        }
        val localLatencyMs = (localNanos / 1_000_000.0)

        var networkUnavailable = false
        val remoteDetails: LookupDataDto? = withTimeoutOrNull(1800L) {
            try {
                apiService.getPhoneDetails(e164).data
            } catch (e: HttpException) {
                if (e.code() == 404) {
                    LookupDataDto(phoneE164 = e164, found = false)
                } else {
                    networkUnavailable = true
                    null
                }
            } catch (_: Exception) {
                networkUnavailable = true
                null
            }
        } ?: run {
            networkUnavailable = true
            null
        }

        if (remoteDetails != null && remoteDetails.found) {
            val remoteReports = withTimeoutOrNull(1800L) {
                runCatching { apiService.getPhoneReports(e164).data }.getOrNull()
            }
            val entity = mapLookupDtoToEntity(e164, remoteDetails, now)
            phoneTagDao.upsert(entity)
            val reportsList = remoteReports?.reports?.ifEmpty { remoteDetails.recentReports }
                ?: remoteDetails.recentReports
            val verificationActive = remoteDetails.isWhitelistedVerified &&
                PhoneNormalizer.isVerificationUnexpired(remoteDetails.verifiedExpiresAt, now)
            return resolveLookupResult(
                e164 = e164,
                availability = LookupAvailability.AVAILABLE,
                entity = entity.copy(verifiedLabel = remoteDetails.verifiedLabel.takeIf { verificationActive }
                    ?: "Nomor Resmi Terverifikasi".takeIf { verificationActive }),
                nowEpochMs = now,
                categoryBreakdown = remoteDetails.categoryBreakdown,
                recentReports = reportsList,
                lookupLatencyMs = localLatencyMs,
                hasPositiveCommunityTags = remoteDetails.tags.any { it.count > 0 }
            ).copy(
                verifiedSourceUrl = remoteDetails.verifiedSourceUrl,
                verifiedAt = remoteDetails.verifiedAt,
                verifiedExpiresAt = remoteDetails.verifiedExpiresAt,
                tags = remoteDetails.tags
            )
        }

        if (!networkUnavailable && remoteDetails != null && !remoteDetails.found) {
            val currentLocal = localTag
            if (currentLocal != null && !currentLocal.source.equals("FIXTURE", ignoreCase = true)) {
                phoneTagDao.deleteByPhone(e164)
            }
            return resolveLookupResult(
                e164 = e164,
                availability = LookupAvailability.NOT_FOUND,
                entity = null,
                nowEpochMs = now,
                lookupLatencyMs = localLatencyMs
            )
        }

        // Perangkat offline atau server tidak terjangkau
        val currentLocal = localTag
        return if (currentLocal != null) {
            resolveLookupResult(
                e164 = e164,
                availability = LookupAvailability.UNAVAILABLE,
                entity = currentLocal,
                nowEpochMs = now,
                categoryBreakdown = if (currentLocal.source == "FIXTURE") {
                    OfflineSeedData.getOfflineBreakdownForPhone(currentLocal)
                } else emptyMap(),
                recentReports = if (currentLocal.source == "FIXTURE") {
                    OfflineSeedData.getOfflineCommentsForPhone(currentLocal)
                } else emptyList(),
                lookupLatencyMs = localLatencyMs
            )
        } else {
            resolveLookupResult(
                e164 = e164,
                availability = LookupAvailability.UNAVAILABLE,
                entity = null,
                nowEpochMs = now,
                lookupLatencyMs = localLatencyMs
            )
        }
    }

    /**
     * Mengirim laporan spam/scam & tag nama baru ke `POST /api/v1/reports` (T-304).
     * Laporan disimpan di outbox `pending_reports` dengan `Idempotency-Key` stabil, dan
     * TIDAK pernah memanipulasi skor agregat lokal pada `cached_phone_tags` (mitigasi A04).
     */
    suspend fun submitSpamReport(
        phone: String,
        categoryCode: String,
        tagName: String,
        comment: String,
        callType: String = "CELLULAR_CALL",
        deviceId: String? = null,
        occurredOn: LocalDate? = null,
        evidenceJpeg: ByteArray? = null
    ): Result<ReportResponseDto> = sessionOperations.withLock { runCatching {
        val token = ensureDeviceAuthenticated().getOrThrow()
        val owner = preferences.sessionIdSync()
        val normalizedE164 = PhoneNormalizer.normalizeToE164(phone)
        require(normalizedE164.length >= 8) { "Nomor telepon tidak valid (gunakan format 08xx atau +628xx)" }
        val trimmedTag = validateAndTrimReportTag(tagName)

        val validCat = if (categoryCode.uppercase() in ScamCategories.ALL) {
            categoryCode.uppercase()
        } else {
            ScamCategories.TELEMARKETING
        }
        val image = evidenceJpeg.takeUnless { validCat == ScamCategories.INFO_TAG }
        val eventDate = occurredOn.takeUnless { validCat == ScamCategories.INFO_TAG }
        require(image == null || image.size in 1..MAX_REPORT_EVIDENCE_BYTES) { "Ukuran lampiran melebihi batas." }
        require(eventDate == null || eventDate.year in 1..9999 && eventDate <= LocalDate.now()) { "Tanggal kejadian tidak valid." }

        val now = System.currentTimeMillis()
        val idempotencyKey = UUID.randomUUID().toString()
        val installId = deviceId?.takeIf { it.isNotBlank() } ?: preferences.getOrCreateInstallIdSync()

        var outboxId = 0L
        val outboxEntry = PendingReportEntity(
            idempotencyKey = idempotencyKey,
            phoneE164 = normalizedE164,
            categoryCode = validCat,
            customTag = trimmedTag,
            comment = comment.trim(),
            callType = callType,
            status = "SENDING",
            attempts = 1,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            occurredOn = eventDate?.toString(),
            hasEvidenceImage = image != null
        )
        if (image != null) {
            check(pendingReportDao != null && reportEvidenceStore != null) { "Penyimpanan lampiran tidak tersedia." }
            reportEvidenceStore.save(idempotencyKey, image)
        }
        if (pendingReportDao != null) {
            try {
                outboxId = withContext(NonCancellable) {
                    pendingReportDao.insert(outboxEntry).also { preferences.ownReport(it, owner) }
                }
            } catch (error: Exception) {
                if (image != null) reportEvidenceStore?.delete(idempotencyKey)
                throw error
            }
        }

        val bearer = if (token.isNotBlank()) "Bearer $token" else null
        val remoteResult = try {
            apiService.submitReport(
                bearerToken = bearer,
                deviceId = installId,
                idempotencyKey = idempotencyKey,
                request = outboxEntry.toReportRequest(image)
            ).data ?: error("Respons server kosong")
        } catch (e: CancellationException) {
            if (outboxId > 0L) runCatching(schedulePendingReports)
            throw e
        } catch (e: HttpException) {
            val code = e.code()
            val serverMessage = extractServerErrorMessage(e)
            val permanentClientReject = code in 400..499 && code != 401 && code != 408 && code != 429
            if (permanentClientReject) {
                if (outboxEntry.hasEvidenceImage) {
                    runCatching { reportEvidenceStore?.delete(idempotencyKey) }
                }
                if (pendingReportDao != null && outboxId > 0L) {
                    pendingReportDao.update(
                        outboxEntry.copy(
                            localId = outboxId,
                            status = "FAILED",
                            attempts = 99,
                            hasEvidenceImage = false,
                            lastError = serverMessage ?: "Ditolak server (HTTP $code)",
                            updatedAtEpochMs = System.currentTimeMillis()
                        )
                    )
                }
                throw IllegalStateException(
                    serverMessage ?: "Laporan ditolak server (HTTP $code): periksa isi laporan atau batas kuota"
                )
            }

            if (pendingReportDao != null && outboxId > 0L) {
                pendingReportDao.update(
                    outboxEntry.copy(
                        localId = outboxId,
                        status = "PENDING",
                        lastError = serverMessage ?: "Menunggu koneksi / server (HTTP $code)",
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
            return@runCatching buildQueuedReportResponse(normalizedE164, validCat, tagName.trim(), idempotencyKey)
        } catch (_: Exception) {
            if (pendingReportDao != null && outboxId > 0L) {
                pendingReportDao.update(
                    outboxEntry.copy(
                        localId = outboxId,
                        status = "PENDING",
                        lastError = "Offline, menunggu jaringan",
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
            return@runCatching buildQueuedReportResponse(normalizedE164, validCat, tagName.trim(), idempotencyKey)
        }

        markReportSent(outboxEntry.copy(localId = outboxId), remoteResult, attempts = 1)
        cacheSubmittedReport(remoteResult.phoneTag, normalizedE164, outboxEntry.customTag)
        remoteResult
    } }

    private fun PendingReportEntity.toReportRequest(image: ByteArray?) = ReportRequestDto(
        phone = phoneE164,
        categoryCode = categoryCode,
        customTag = customTag,
        comment = comment,
        callType = callType,
        occurredOn = occurredOn,
        evidenceImage = image?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
    )

    private suspend fun markReportSent(item: PendingReportEntity, response: ReportResponseDto, attempts: Int) {
        if (item.localId == 0L) return
        withContext(NonCancellable) {
            pendingReportDao?.update(
                item.copy(
                    status = "SENT",
                    attempts = attempts,
                    remoteReportId = response.reportId,
                    lastError = "",
                    updatedAtEpochMs = System.currentTimeMillis(),
                    occurredOn = null,
                    hasEvidenceImage = false
                )
            )
            if (item.hasEvidenceImage) reportEvidenceStore?.delete(item.idempotencyKey)
        }
    }

    private suspend fun cacheSubmittedReport(pt: PhoneTagDto, phoneE164: String, fallbackTag: String = "") {
        val now = System.currentTimeMillis()
        try {
            val resolvedPhone = pt.phoneE164.ifBlank { phoneE164 }
            phoneTagDao.upsert(
                CachedPhoneTag(
                    phoneE164 = resolvedPhone,
                    carrier = pt.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(resolvedPhone) },
                    reputationLevel = pt.reputationLevel,
                    spamScore = pt.spamScore,
                    isDanger = pt.isDanger,
                    primaryCategory = pt.primaryCategory,
                    primaryCategoryLabel = pt.primaryCategoryLabel.ifBlank {
                        PhoneNormalizer.getCategoryDisplayLabel(pt.primaryCategory)
                    },
                    topCommunityLabel = pt.topCommunityLabel.ifBlank { fallbackTag },
                    tagsSummary = pt.tags.joinToString(", ") { "${it.tag} (${it.count})" },
                    uniqueReporters = pt.uniqueReporters,
                    syncVersion = pt.syncVersion,
                    cachedAtEpochMs = now,
                    availability = LookupAvailability.AVAILABLE.name,
                    source = "SERVER",
                    fetchedAtEpochMs = now,
                    expiresAtEpochMs = now + PhoneNormalizer.CACHE_DISPLAY_TTL_MS,
                    serverVersion = pt.syncVersion,
                    verifiedLabel = if (pt.isWhitelistedVerified) "Nomor Resmi Terverifikasi" else null,
                    pendingDangerReview = pt.pendingDangerReview && !pt.isWhitelistedVerified,
                    moderatorConfirmedDanger = pt.moderatorConfirmedDanger && !pt.isWhitelistedVerified,
                    moderatorConfirmedAt = pt.moderatorConfirmedAt
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Status kirim tetap tersimpan jika cache reputasi gagal diperbarui.
        }
    }

    private fun buildQueuedReportResponse(
        normalizedE164: String,
        validCat: String,
        tagName: String,
        idempotencyKey: String
    ): ReportResponseDto {
        if (pendingReportDao != null) runCatching(schedulePendingReports)
        val recommended = OfflineSeedData.getInitialOfficialChannels().filter {
            validCat in it.relatedCategories
        }.ifEmpty { OfflineSeedData.getInitialOfficialChannels() }
        return ReportResponseDto(
            reportId = "PENDING:$idempotencyKey",
            phoneTag = PhoneTagDto(
                phoneE164 = normalizedE164,
                carrier = PhoneNormalizer.detectCarrierContext(normalizedE164),
                reputationLevel = "PENDING_QUEUE",
                spamScore = 0.0,
                primaryCategory = validCat,
                primaryCategoryLabel = PhoneNormalizer.getCategoryDisplayLabel(validCat),
                isDanger = false,
                topCommunityLabel = tagName,
                uniqueReporters = 0,
                totalReports = 0,
                syncVersion = 0L
            ),
            recommendedOfficialHub = recommended
        )
    }

    /**
     * Mengirim ulang seluruh laporan offline pada tabel `pending_reports` secara idempoten (T-304).
     */
    suspend fun flushPendingReports(): Int = sessionOperations.withLock {
        if (!preferences.isLoggedInSync()) return@withLock 0
        val owner = preferences.sessionIdSync()
        val dao = pendingReportDao ?: return@withLock 0
        dao.recoverSendingToPending()
        val retryable = dao.getRetryable(maxAttempts = 8).filter { SessionAccessPolicy.canAccessOwnedReport(owner, preferences.reportOwnerSync(it.localId)) }
        if (retryable.isEmpty()) return@withLock 0

        val installId = preferences.getOrCreateInstallIdSync()
        var sentCount = 0

        for (item in retryable) {
            dao.update(item.copy(status = "SENDING", updatedAtEpochMs = System.currentTimeMillis()))
            val token = preferences.getAccessTokenSync()
            val bearer = if (token.isNotBlank()) "Bearer $token" else null
            val remote = try {
                val image = if (item.hasEvidenceImage) reportEvidenceStore?.read(item.idempotencyKey) else null
                if (item.hasEvidenceImage && image == null) {
                    dao.update(item.copy(
                        status = "FAILED",
                        attempts = 99,
                        lastError = "Lampiran tidak tersedia di perangkat. Hapus entri ini dan buat laporan baru.",
                        updatedAtEpochMs = System.currentTimeMillis()
                    ))
                    continue
                }
                apiService.submitReport(
                    bearerToken = bearer,
                    deviceId = installId,
                    idempotencyKey = item.idempotencyKey,
                    request = item.toReportRequest(image)
                ).data ?: error("Respons server kosong")
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                val code = e.code()
                val serverMessage = extractServerErrorMessage(e)
                val permanentReject = code in 400..499 && code != 401 && code != 408 && code != 429
                val nextAttempts = if (permanentReject) 99 else item.attempts + 1
                val nextStatus = if (permanentReject || nextAttempts >= 8) "FAILED" else "PENDING"
                if ((permanentReject || nextStatus == "FAILED") && item.hasEvidenceImage) {
                    runCatching { reportEvidenceStore?.delete(item.idempotencyKey) }
                }
                dao.update(
                    item.copy(
                        status = nextStatus,
                        attempts = nextAttempts,
                        hasEvidenceImage = if (permanentReject || nextStatus == "FAILED") false else item.hasEvidenceImage,
                        lastError = serverMessage ?: "HTTP $code",
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
                continue
            } catch (_: Exception) {
                val nextAttempts = item.attempts + 1
                val nextStatus = if (nextAttempts >= 8) "FAILED" else "PENDING"
                dao.update(
                    item.copy(
                        status = nextStatus,
                        attempts = nextAttempts,
                        lastError = "Gagal mengirim ulang",
                        updatedAtEpochMs = System.currentTimeMillis()
                    )
                )
                continue
            }

            markReportSent(item, remote, attempts = item.attempts + 1)
            if (remote.phoneTag.phoneE164.isNotBlank()) cacheSubmittedReport(remote.phoneTag, item.phoneE164)
            sentCount++
        }
        sentCount
    }

    suspend fun retryPendingReport(localId: Long): Int {
        sessionOperations.withLock {
            val dao = pendingReportDao ?: return 0
            val owner = preferences.sessionIdSync()
            if (!SessionAccessPolicy.canAccessOwnedReport(owner, preferences.reportOwnerSync(localId))) return 0
            val current = dao.getById(localId) ?: return 0
            if (current.status == "SENT") return 0
            dao.update(current.copy(status = "PENDING", attempts = 0, lastError = "", updatedAtEpochMs = System.currentTimeMillis()))
        }
        return flushPendingReports()
    }

    suspend fun deletePendingReport(localId: Long) = sessionOperations.withLock {
        val owner = preferences.sessionIdSync()
        if (!SessionAccessPolicy.canAccessOwnedReport(owner, preferences.reportOwnerSync(localId))) return@withLock
        val dao = pendingReportDao ?: return@withLock
        val item = dao.getById(localId) ?: return@withLock
        withContext(NonCancellable) {
            dao.deleteById(localId)
            if (item.hasEvidenceImage) reportEvidenceStore?.delete(item.idempotencyKey)
        }
    }

    suspend fun cleanUpReportEvidence() = sessionOperations.withLock {
        val store = reportEvidenceStore ?: return@withLock
        val dao = pendingReportDao ?: return@withLock
        store.deleteUnused(dao.getAttachedEvidenceKeys().toSet())
    }

    fun observePendingReports(): Flow<List<PendingReportEntity>> = combine(
        preferences.sessionRevision, pendingReportDao?.observeAll() ?: flowOf(emptyList())
    ) { _, reports ->
        val owner = preferences.sessionIdSync()
        reports.asSequence().filter {
            SessionAccessPolicy.canAccessOwnedReport(owner, preferences.reportOwnerSync(it.localId))
        }.take(50).toList()
    }

    private fun disputeOwnerScope(): String =
        preferences.sessionIdSync().takeIf { it.isNotBlank() }?.let { "account:$it" } ?: "unregistered"

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePendingDisputes(): Flow<List<PendingDisputeEntity>> =
        preferences.sessionRevision.flatMapLatest {
            pendingDisputeDao?.observeAll(disputeOwnerScope()) ?: flowOf(emptyList())
        }

    /**
     * Mengajukan sanggahan (dispute) nomor telepon ke `POST /api/v1/disputes` (US-05 / T-307).
     * Menyimpan `tracking_token` secara lokal di `pending_disputes` untuk pelacakan status tanpa login.
     */
    suspend fun submitDispute(
        phone: String,
        ownerName: String,
        reason: String,
        contactRef: String
    ): Result<DisputeResponseDto> = sessionOperations.withLock {
        runCatching {
            val e164 = PhoneNormalizer.normalizeToE164(phone)
            require(e164.length >= 8) { "Nomor telepon yang diajukan tidak valid" }
            require(ownerName.isNotBlank()) { "Nama pemilik/usaha wajib diisi" }
            require(reason.isNotBlank()) { "Alasan sanggahan wajib diisi" }

            val now = System.currentTimeMillis()
            val entry = PendingDisputeEntity(
                ownerScope = disputeOwnerScope(),
                phoneE164 = e164,
                ownerName = ownerName.trim(),
                reason = reason.trim(),
                contactRef = contactRef.trim(),
                status = "SENDING",
                attempts = 1,
                createdAtEpochMs = now
            )
            val localId = pendingDisputeDao?.insert(entry) ?: 0L

            val token = preferences.getAccessTokenSync()
            val bearer = if (token.isNotBlank()) "Bearer $token" else null
            val installId = preferences.getOrCreateInstallIdSync()
            val req = DisputeRequestDto(
                phone = e164,
                ownerName = ownerName.trim(),
                reason = reason.trim(),
                contactRef = contactRef.trim()
            )

            try {
                val remote = apiService.submitDispute(
                    bearerToken = bearer,
                    deviceId = installId,
                    request = req
                ).data ?: error("Respons sanggahan kosong")

                if (pendingDisputeDao != null && localId > 0L) {
                    pendingDisputeDao.update(
                        entry.copy(
                            localId = localId,
                            status = remote.status.ifBlank { "UNDER_REVIEW" },
                            disputeId = remote.disputeId,
                            trackingToken = remote.trackingToken,
                            lastError = ""
                        )
                    )
                }
                remote
            } catch (e: HttpException) {
                val code = e.code()
                val serverMessage = extractServerErrorMessage(e)
                val permanentReject = code in 400..499 && code != 401 && code != 408 && code != 429
                if (permanentReject) {
                    if (pendingDisputeDao != null && localId > 0L) {
                        pendingDisputeDao.update(
                            entry.copy(
                                localId = localId,
                                status = "FAILED",
                                attempts = 99,
                                lastError = serverMessage ?: "HTTP $code"
                            )
                        )
                    }
                    val msg = serverMessage ?: if (code == 409) {
                        "Sudah terdapat pengajuan sanggahan aktif untuk nomor ini (409 Conflict)."
                    } else {
                        "Pengajuan sanggahan ditolak server (HTTP $code)."
                    }
                    throw IllegalStateException(msg)
                }
                if (pendingDisputeDao != null && localId > 0L) {
                    pendingDisputeDao.update(
                        entry.copy(localId = localId, status = "PENDING", lastError = serverMessage ?: "HTTP $code")
                    )
                    runCatching(schedulePendingReports)
                }
                DisputeResponseDto(
                    disputeId = "PENDING_$localId",
                    phoneE164 = e164,
                    ownerName = ownerName.trim(),
                    reason = reason.trim(),
                    status = "PENDING",
                    submittedAt = "Tersimpan di antrean offline CallTag"
                )
            } catch (e: Exception) {
                if (pendingDisputeDao != null && localId > 0L) {
                    pendingDisputeDao.update(
                        entry.copy(
                            localId = localId,
                            status = "PENDING",
                            lastError = e.message ?: "Offline"
                        )
                    )
                    runCatching(schedulePendingReports)
                }
                DisputeResponseDto(
                    disputeId = "PENDING_$localId",
                    phoneE164 = e164,
                    ownerName = ownerName.trim(),
                    reason = reason.trim(),
                    status = "PENDING",
                    submittedAt = "Tersimpan di antrean offline CallTag"
                )
            }
        }
    }

    suspend fun flushPendingDisputes(): Int = sessionOperations.withLock {
        val dao = pendingDisputeDao ?: return@withLock 0
        val ownerScope = disputeOwnerScope()
        dao.recoverSendingToPending(ownerScope)
        val retryable = dao.getRetryable(ownerScope, maxAttempts = 8)
        if (retryable.isEmpty()) return@withLock 0

        val installId = preferences.getOrCreateInstallIdSync()
        var synced = 0
        for (item in retryable) {
            dao.update(item.copy(status = "SENDING"))
            val token = preferences.getAccessTokenSync()
            val bearer = if (token.isNotBlank()) "Bearer $token" else null
            val req = DisputeRequestDto(
                phone = item.phoneE164,
                ownerName = item.ownerName,
                reason = item.reason,
                contactRef = item.contactRef
            )
            try {
                val remote = apiService.submitDispute(bearer, installId, req).data ?: error("Kosong")
                dao.update(
                    item.copy(
                        status = remote.status.ifBlank { "UNDER_REVIEW" },
                        disputeId = remote.disputeId,
                        trackingToken = remote.trackingToken,
                        attempts = item.attempts + 1,
                        lastError = ""
                    )
                )
                synced++
            } catch (e: HttpException) {
                val serverMessage = extractServerErrorMessage(e)
                val permanentReject = e.code() in 400..499 && e.code() != 401 && e.code() != 408 && e.code() != 429
                val nextAttempts = if (permanentReject) 99 else item.attempts + 1
                dao.update(
                    item.copy(
                        status = if (permanentReject || nextAttempts >= 8) "FAILED" else "PENDING",
                        attempts = nextAttempts,
                        lastError = serverMessage ?: "HTTP ${e.code()}"
                    )
                )
            } catch (e: Exception) {
                val nextAttempts = item.attempts + 1
                dao.update(
                    item.copy(
                        status = if (nextAttempts >= 8) "FAILED" else "PENDING",
                        attempts = nextAttempts,
                        lastError = e.message ?: "Gagal kirim"
                    )
                )
            }
        }
        synced
    }

    /**
     * Memeriksa status sanggahan via `GET /api/v1/disputes/{id}` beserta header opsional `X-Tracking-Token`.
     */
    suspend fun checkDisputeStatus(
        disputeId: String,
        trackingToken: String? = null
    ): Result<DisputeResponseDto> = runCatching {
        val ownerScope = disputeOwnerScope()
        val cleanedId = disputeId.trim()
        require(cleanedId.isNotBlank()) { "ID sanggahan wajib diisi" }
        val token = preferences.getAccessTokenSync()
        val bearer = if (token.isNotBlank()) "Bearer $token" else null
        val tracking = trackingToken?.trim()?.takeIf { it.isNotBlank() }
        val resp = try {
            apiService.getDisputeStatus(
                disputeId = cleanedId,
                trackingToken = tracking,
                bearerToken = bearer
            )
        } catch (e: HttpException) {
            throw IllegalStateException(
                extractServerErrorMessage(e) ?: "Gagal memeriksa status sanggahan (HTTP ${e.code()})"
            )
        }
        val result = resp.data ?: error("Data status sanggahan tidak ditemukan")
        if (result.disputeId == cleanedId && result.status.isNotBlank()) {
            pendingDisputeDao?.updateTrackedStatus(ownerScope, cleanedId, result.status)
        }
        result
    }

    /**
     * Sinkronisasi delta menggunakan cursor opak `GET /api/v1/sync/changes?cursor=&limit=` (T-304).
     * Menangani HTTP `409 FULL_RESYNC_REQUIRED` dengan membersihkan cache server lokal lalu resync.
     */
    suspend fun syncDeltaChanges(): Result<OfflineCacheStats> = runCatching {
        val stateDao = syncStateDao
        val currentState = stateDao?.get() ?: SyncStateEntity()
        var cursor = currentState.cursor
        var generation = currentState.generation
        var lastSyncedAt = currentState.lastSuccessAtEpochMs
        var page = 0
        var resetRetried = false

        while (page < 20) {
            val response = apiService.getSyncChanges(cursor = cursor.ifBlank { null }, limit = 200)
            if (response.code() == 409) {
                if (resetRetried) error("FULL_RESYNC_REQUIRED berulang saat sinkronisasi")
                resetRetried = true
                phoneTagDao.deleteAllServerCache()
                cursor = ""
                stateDao?.upsert(
                    SyncStateEntity(
                        id = 1,
                        cursor = "",
                        generation = generation + 1,
                        lastSuccessAtEpochMs = lastSyncedAt,
                        lastError = "FULL_RESYNC_REQUIRED"
                    )
                )
                continue
            }

            if (!response.isSuccessful) {
                val msg = "Sync gagal HTTP ${response.code()}"
                stateDao?.upsert(
                    SyncStateEntity(
                        id = 1,
                        cursor = cursor,
                        generation = generation,
                        lastSuccessAtEpochMs = lastSyncedAt,
                        lastError = msg
                    )
                )
                error(msg)
            }

            val data = response.body()?.data ?: break
            val now = System.currentTimeMillis()
            generation = data.generation

            for (item in data.items) {
                if (item.kind.equals("VERIFIED_NUMBER", ignoreCase = true)) {
                    if (item.op.equals("DELETE", ignoreCase = true)) {
                        verifiedNumberDao?.deleteByPhone(item.key)
                        continue
                    }
                    val payload = item.payload ?: continue
                    val vPhone = (payload["phone_e164"] as? String)?.ifBlank { item.key } ?: item.key
                    if (vPhone.isBlank()) continue
                    val vEntity = CachedVerifiedNumber(
                        phoneE164 = vPhone,
                        kind = (payload["kind"] as? String).orEmpty().ifBlank { "OFFICIAL" },
                        displayLabel = (payload["display_label"] as? String).orEmpty().ifBlank { "Nomor Terverifikasi" },
                        sourceUrl = (payload["source_url"] as? String).orEmpty(),
                        verifiedAtEpochMs = parseIsoMillis(payload["verified_at"] as? String, now),
                        expiresAtEpochMs = parseIsoMillis(payload["expires_at"] as? String, now + 30L * 24 * 60 * 60 * 1000L),
                        status = (payload["status"] as? String).orEmpty().ifBlank { "ACTIVE" }
                    )
                    verifiedNumberDao?.upsertAll(listOf(vEntity))
                    continue
                }
                if (!item.kind.equals("PHONE_TAG", ignoreCase = true)) continue
                if (item.op.equals("DELETE", ignoreCase = true)) {
                    phoneTagDao.deleteByPhone(item.key)
                    continue
                }
                val payload = item.payload ?: continue
                val phoneE164 = (payload["phone_e164"] as? String)?.ifBlank { item.key } ?: item.key
                if (phoneE164.isBlank()) continue
                val repLevel = (payload["reputation_level"] as? String).orEmpty().ifBlank { ReputationLevels.SUSPICIOUS }
                val score = (payload["risk_score"] as? Number)?.toDouble()
                    ?: (payload["spam_score"] as? Number)?.toDouble()
                    ?: 0.0
                val isDanger = (payload["is_danger"] as? Boolean)
                    ?: (repLevel == ReputationLevels.DANGER_SCAM)
                val primaryCat = (payload["primary_category"] as? String).orEmpty()
                val primaryCatLabel = (payload["primary_category_label"] as? String)
                    ?.ifBlank { PhoneNormalizer.getCategoryDisplayLabel(primaryCat) }
                    ?: PhoneNormalizer.getCategoryDisplayLabel(primaryCat)
                val topLabel = (payload["top_community_label"] as? String).orEmpty()
                val reporters = (payload["unique_reporters"] as? Number)?.toInt() ?: 0
                val syncVer = (payload["sync_version"] as? Number)?.toLong() ?: item.seq

                val resolvedCarrier = (payload["carrier"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: PhoneNormalizer.detectCarrierContext(phoneE164)
                phoneTagDao.upsert(
                    CachedPhoneTag(
                        phoneE164 = phoneE164,
                        carrier = resolvedCarrier,
                        reputationLevel = repLevel,
                        spamScore = score,
                        isDanger = isDanger,
                        primaryCategory = primaryCat,
                        primaryCategoryLabel = primaryCatLabel,
                        topCommunityLabel = topLabel,
                        tagsSummary = topLabel,
                        uniqueReporters = reporters,
                        syncVersion = syncVer,
                        cachedAtEpochMs = now,
                        availability = LookupAvailability.AVAILABLE.name,
                        source = "SERVER",
                        fetchedAtEpochMs = now,
                        expiresAtEpochMs = now + PhoneNormalizer.CACHE_DISPLAY_TTL_MS,
                        serverVersion = syncVer,
                        pendingDangerReview = payload["pending_danger_review"] == true,
                        moderatorConfirmedDanger = payload["moderator_confirmed_danger"] == true,
                        moderatorConfirmedAt = payload["moderator_confirmed_at"] as? String
                    )
                )
            }

            if (data.nextCursor.isNotBlank()) {
                cursor = data.nextCursor
            }
            lastSyncedAt = now
            stateDao?.upsert(
                SyncStateEntity(
                    id = 1,
                    cursor = cursor,
                    generation = generation,
                    lastSuccessAtEpochMs = lastSyncedAt,
                    lastError = ""
                )
            )
            page++
            if (!data.hasMore || data.nextCursor.isBlank()) break
        }

        // Segarkan kontak darurat nasional & daftar nomor terverifikasi resmi secara best-effort
        val natContacts = runCatching { apiService.getNationalEmergencyDirectory().data?.nationalNumbers }.getOrNull()
        if (!natContacts.isNullOrEmpty()) {
            emergencyContactDao.upsertAll(natContacts.map { mapEmergencyDtoToEntity(it) })
        }
        runCatching { refreshVerifiedNumbersCache() }

        getLocalCacheStats()
    }

    /**
     * Alias kompatibilitas yang memicu sinkronisasi delta cursor-based `/api/v1/sync/changes`.
     */
    suspend fun syncTopScammersToLocalCache(): Result<OfflineCacheStats> = syncDeltaChanges()

    suspend fun getLocalCacheStats(): OfflineCacheStats {
        if (emergencyContactDao.count() == 0) {
            emergencyContactDao.upsertAll(OfflineSeedData.getInitialEmergencyContacts())
        }
        if (BuildConfig.DEBUG && phoneTagDao.count() == 0) {
            phoneTagDao.upsertAll(OfflineSeedData.getInitialTopScammers())
        }
        return OfflineCacheStats(
            syncVersion = phoneTagDao.getLatestSyncVersion(),
            cachedPhoneCount = phoneTagDao.count(),
            emergencyContactsCount = emergencyContactDao.count()
        )
    }

    /**
     * Mengambil daftar kanal pelaporan resmi pemerintah (`GET /api/v1/official-channels`)
     */
    suspend fun getOfficialChannels(category: String? = null): List<OfficialChannelDto> {
        val remote = withTimeoutOrNull(1500L) {
            runCatching {
                apiService.getOfficialChannels(category = category).data
            }.getOrNull()
        }
        if (remote != null) return remote

        val seeded = OfflineSeedData.getInitialOfficialChannels()
        if (category.isNullOrBlank()) return seeded
        return seeded.filter { category in it.relatedCategories }.ifEmpty { seeded }
    }

    /**
     * Sinkronisasi daftar nasional dan lokal dari `GET /api/v1/emergency/local` ke Room DB.
     */
    suspend fun syncEmergencyDirectory(): Result<Unit> = runCatching {
        val response = withTimeoutOrNull(2500L) {
            apiService.getLocalEmergencyDirectory().data
        } ?: error("Direktori darurat dari server tidak tersedia")

        // Respons tanpa filter berisi daftar lengkap. Pertahankan kontak cadangan offline
        // jika server tidak mengirim daftar nasional atau lokal yang dapat dipakai.
        val national = response.nationalNumbers.map(::mapEmergencyDtoToEntity)
        if (national.isNotEmpty()) emergencyContactDao.replaceScope("NATIONAL", national)
        val local = response.localDirectory.map(::mapEmergencyDtoToEntity)
        if (local.isNotEmpty()) emergencyContactDao.replaceScope("LOCAL", local)
    }

    suspend fun authenticateGoogle(idToken: String): Result<Unit> = sessionOperations.withLock {
        runCatching {
            val apiUrl = android.net.Uri.parse(BuildConfig.BASE_API_URL)
            val developmentLoopback = BuildConfig.DEBUG &&
                apiUrl.host in setOf("127.0.0.1", "localhost", "10.0.2.2")
            require(apiUrl.scheme == "https" || developmentLoopback) {
                "Untuk masuk dengan Google, gunakan koneksi USB saat tes lokal atau API HTTPS."
            }
            val response = apiService.authenticateGoogle(GoogleLoginRequestDto(idToken))
            val data = response.data ?: error("Respons login kosong.")
            val access = data.accessToken.ifBlank { data.token }
            require(access.isNotBlank() && data.refreshToken.isNotBlank() && data.user.id.isNotBlank()) {
                "Sesi CallTag belum lengkap."
            }
            preferences.startExplicitSession(
                access, data.refreshToken, data.user.displayName,
                preferences.getOrCreateInstallIdSync(), data.user.id
            )
        }
    }

    /**
     * Mengambil profil & sisa kuota pengguna dari `GET /api/v1/me` (T-307).
     */
    suspend fun fetchAccountProfile(): Result<MeResponseDto> = runCatching {
        val token = ensureDeviceAuthenticated().getOrThrow()
        val bearer = if (token.isNotBlank()) "Bearer $token" else null
        val resp = apiService.getMe(
            bearerToken = bearer,
            deviceId = preferences.getOrCreateInstallIdSync()
        )
        resp.data ?: error("Data profil akun kosong")
    }

    suspend fun refreshVerifiedNumbersCache(): Result<Int> = runCatching {
        val resp = withTimeoutOrNull(3500L) {
            apiService.getVerifiedNumbers().data
        } ?: error("Daftar nomor terverifikasi tidak tersedia")
        val now = System.currentTimeMillis()
        val entities = resp.items.mapNotNull { dto ->
            if (dto.phoneE164.isBlank()) return@mapNotNull null
            CachedVerifiedNumber(
                phoneE164 = dto.phoneE164,
                kind = dto.kind.ifBlank { "OFFICIAL" },
                displayLabel = dto.displayLabel,
                sourceUrl = dto.sourceUrl,
                verifiedAtEpochMs = parseIsoMillis(dto.verifiedAt, now),
                expiresAtEpochMs = parseIsoMillis(dto.expiresAt, now + 180L * 24 * 60 * 60 * 1000L),
                status = dto.status.ifBlank { "ACTIVE" }
            )
        }
        verifiedNumberDao?.replaceAll(entities)
        entities.size
    }

    fun observeActiveVerifiedNumbers(nowEpochMs: Long = System.currentTimeMillis()): Flow<List<CachedVerifiedNumber>> =
        verifiedNumberDao?.observeActive(nowEpochMs) ?: flowOf(emptyList())

    suspend fun syncContactsBatch(request: ContactSyncRequestDto): ContactSyncResponseDto {
        ensureDeviceAuthenticated().getOrThrow()
        val resp = apiService.syncContacts(request)
        return resp.data ?: error("Respons sinkronisasi kontak kosong")
    }

    suspend fun getContactSyncStatus(): Result<ContactSyncStatusDto> = runCatching {
        ensureDeviceAuthenticated().getOrThrow()
        apiService.getContactSyncStatus().data ?: ContactSyncStatusDto()
    }

    suspend fun deleteSyncedContacts(): Result<ContactSyncDeleteDto> = runCatching {
        ensureDeviceAuthenticated().getOrThrow()
        val res = apiService.deleteSyncedContacts().data ?: ContactSyncDeleteDto()
        cancelContactSync()
        preferences.clearContactSyncMetadata()
        res
    }

    /**
     * Mengajukan penghapusan data akun (UU PDP) melalui `DELETE /api/v1/me` (T-307).
     * Laporan teragregasi tetap dianonimkan di server sementara sesi perangkat dihapus.
     */
    suspend fun requestAccountDeletion(): Result<String> = runCatching {
        val owner = preferences.sessionIdSync()
        val token = ensureDeviceAuthenticated().getOrThrow()
        val bearer = if (token.isNotBlank()) "Bearer $token" else null
        val resp = apiService.deleteMe(
            bearerToken = bearer,
            deviceId = preferences.getOrCreateInstallIdSync()
        )
        if (!resp.isSuccessful) {
            error("Permintaan penghapusan gagal (HTTP ${resp.code()})")
        }
        withContext(kotlinx.coroutines.NonCancellable) {
            sessionOperations.withLock {
                cancelContactSync()
                val ownedReports = pendingReportDao?.observeAll()?.first().orEmpty().filter {
                    SessionAccessPolicy.canAccessOwnedReport(owner, preferences.reportOwnerSync(it.localId))
                }
                ownedReports.forEach { rep ->
                    if (rep.hasEvidenceImage) {
                        runCatching { reportEvidenceStore?.delete(rep.idempotencyKey) }
                    }
                    pendingReportDao?.deleteById(rep.localId)
                }
                if (owner.isNotBlank()) {
                    pendingDisputeDao?.deleteByOwner(owner)
                    callScreeningLogDao.deleteByOwner(owner)
                }
                callScreeningLogDao.deleteByOwner("local_device")
                preferences.purgeAccountPreferences(owner, ownedReports.map { it.localId })
                preferences.clearSession()
            }
        }
        "Permintaan penghapusan akun diterima (UU PDP). Seluruh data akun dan lampiran lokal telah dihapus dari perangkat."
    }

    fun observeNationalEmergencyContacts(): Flow<List<EmergencyContact>> =
        emergencyContactDao.observeNationalContacts()

    fun observeLocalEmergencyContacts(
        province: String = "",
        city: String = "",
        agencyType: String = ""
    ): Flow<List<EmergencyContact>> =
        emergencyContactDao.observeLocalContacts(province, city, agencyType)

    fun observeDangerScammers(): Flow<List<CachedPhoneTag>> =
        phoneTagDao.observeDangerPhoneTags()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeRecentScreeningLogs(): Flow<List<CallScreeningLog>> =
        preferences.sessionRevision.flatMapLatest {
            val owner = preferences.sessionIdSync().ifBlank { "local_device" }
            callScreeningLogDao.observeRecentLogs(owner)
        }

    suspend fun recordScreeningLog(log: CallScreeningLog, owner: String) {
        val scope = owner.ifBlank { "local_device" }
        val normalizedPhone = PhoneNormalizer.normalizeToE164(log.phoneE164).ifBlank { log.phoneE164 }
        callScreeningLogDao.insert(log.copy(phoneE164 = normalizedPhone, ownerScope = scope))
    }

    private fun mapLookupDtoToEntity(
        e164: String,
        dto: LookupDataDto,
        nowEpochMs: Long = System.currentTimeMillis()
    ): CachedPhoneTag {
        val label = dto.topCommunityLabel.ifBlank {
            PhoneNormalizer.getCategoryDisplayLabel(dto.primaryCategory)
        }
        return CachedPhoneTag(
            phoneE164 = dto.phoneE164.ifBlank { e164 },
            carrier = dto.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(e164) },
            reputationLevel = dto.reputationLevel.ifBlank { ReputationLevels.SUSPICIOUS },
            spamScore = dto.spamScore,
            isDanger = dto.isDanger,
            primaryCategory = dto.primaryCategory,
            primaryCategoryLabel = dto.primaryCategoryLabel.ifBlank {
                PhoneNormalizer.getCategoryDisplayLabel(dto.primaryCategory)
            },
            topCommunityLabel = label,
            tagsSummary = dto.tags.joinToString(", ") { "${it.tag} (${it.count})" },
            uniqueReporters = dto.uniqueReporters,
            syncVersion = 0L,
            cachedAtEpochMs = nowEpochMs,
            availability = LookupAvailability.AVAILABLE.name,
            source = "SERVER",
            fetchedAtEpochMs = nowEpochMs,
            expiresAtEpochMs = nowEpochMs + PhoneNormalizer.CACHE_DISPLAY_TTL_MS,
            serverVersion = 0L,
            verifiedLabel = dto.verifiedLabel?.takeIf { dto.isWhitelistedVerified && it.isNotBlank() },
            pendingDangerReview = dto.pendingDangerReview && !dto.isWhitelistedVerified,
            moderatorConfirmedDanger = dto.moderatorConfirmedDanger && !dto.isWhitelistedVerified,
            moderatorConfirmedAt = dto.moderatorConfirmedAt,
            contactTagCount = dto.contactTagCount
        )
    }

    private fun parseIsoMillis(iso: String?, fallback: Long): Long {
        if (iso.isNullOrBlank()) return fallback
        return runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrDefault(fallback)
    }

    private fun mapEmergencyDtoToEntity(dto: EmergencyDirectoryDto): EmergencyContact {
        val phones = dto.contacts.phoneNumbers.orEmpty()
        val primary = phones.firstOrNull() ?: dto.contacts.shortCode.orEmpty()
        val secondary = phones.drop(1).firstOrNull().orEmpty()
        val coordinates = dto.location?.coordinates?.takeIf {
            dto.location.type == "Point" && it.size == 2 && it[0] in -180.0..180.0 && it[1] in -90.0..90.0
        }
        return EmergencyContact(
            code = dto.code,
            scope = dto.scope,
            agencyType = dto.agencyType,
            name = dto.name,
            province = dto.province.orEmpty(),
            cityRegency = dto.cityRegency.orEmpty(),
            shortCode = dto.contacts.shortCode.orEmpty(),
            primaryPhone = primary,
            secondaryPhone = secondary,
            whatsappNumber = dto.contacts.whatsappNumber.orEmpty(),
            whatsappTemplate = dto.contacts.whatsappTemplate.orEmpty(),
            capabilitiesSummary = dto.capabilities.orEmpty().joinToString(" • "),
            address = dto.address.orEmpty(),
            is24Hours = dto.is24Hours,
            sourceUrl = dto.sourceUrl.orEmpty(),
            verifiedAt = dto.verifiedAt.orEmpty(),
            serverVersion = dto.syncVersion,
            latitude = coordinates?.get(1),
            longitude = coordinates?.get(0)
        )
    }

    companion object {
        /**
         * Memvalidasi batas panjang dan kekosongan custom_tag sesuai kontrak OpenAPI (1..40 karakter).
         */
        fun validateAndTrimReportTag(tagName: String): String {
            val trimmed = tagName.trim()
            require(trimmed.isNotEmpty()) { "Label tag komunitas wajib diisi" }
            require(trimmed.length <= PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH) {
                "Nama #Tag maksimal ${PhoneNormalizer.MAX_CUSTOM_TAG_LENGTH} karakter"
            }
            return trimmed
        }

        /**
         * Resolusi status pencarian 2-dimensi (Availability x Risk/Confidence) secara deterministik (T-303).
         * Fungsi murni tanpa ketergantungan Android Context agar mudah diuji di JVM unit test.
         */
        fun resolveLookupResult(
            e164: String,
            availability: LookupAvailability,
            entity: CachedPhoneTag?,
            nowEpochMs: Long = System.currentTimeMillis(),
            categoryBreakdown: Map<String, Int> = emptyMap(),
            recentReports: List<SpamReportItemDto> = emptyList(),
            lookupLatencyMs: Double = 0.0,
            hasPositiveCommunityTags: Boolean = false
        ): FullPhoneLookupResult {
            if (availability == LookupAvailability.NOT_FOUND || (availability == LookupAvailability.AVAILABLE && entity == null)) {
                val unknownEntity = CachedPhoneTag(
                    phoneE164 = e164,
                    carrier = PhoneNormalizer.detectCarrierContext(e164),
                    reputationLevel = "UNKNOWN",
                    spamScore = 0.0,
                    isDanger = false,
                    primaryCategory = "",
                    primaryCategoryLabel = "Belum Ada Data",
                    topCommunityLabel = "Belum ada data tentang nomor ini",
                    tagsSummary = "",
                    uniqueReporters = 0,
                    syncVersion = 0L,
                    cachedAtEpochMs = nowEpochMs,
                    availability = LookupAvailability.NOT_FOUND.name,
                    source = "SERVER",
                    fetchedAtEpochMs = nowEpochMs,
                    expiresAtEpochMs = nowEpochMs
                )
                return FullPhoneLookupResult(
                    phoneTag = unknownEntity,
                    categoryBreakdown = categoryBreakdown,
                    recentReports = recentReports,
                    source = "SERVER",
                    lookupLatencyMs = lookupLatencyMs,
                    availability = LookupAvailability.NOT_FOUND,
                    displayStatus = LookupDisplayStatus.UNKNOWN,
                    confidence = ConfidenceTier.NONE,
                    isStale = false,
                    statusHeadline = "Belum ada data tentang nomor ini",
                    statusSubtext = "Nomor ini belum pernah dilaporkan komunitas CallTag. Ketidakadaan laporan bukan jaminan aman.",
                    verifiedLabel = null,
                    fetchedAtEpochMs = nowEpochMs
                )
            }

            if (entity == null) {
                val offlineEntity = CachedPhoneTag(
                    phoneE164 = e164,
                    carrier = PhoneNormalizer.detectCarrierContext(e164),
                    reputationLevel = "UNKNOWN",
                    spamScore = 0.0,
                    isDanger = false,
                    primaryCategory = "",
                    primaryCategoryLabel = "Offline",
                    topCommunityLabel = "Tidak dapat mengecek nomor saat ini (offline)",
                    tagsSummary = "",
                    uniqueReporters = 0,
                    syncVersion = 0L,
                    cachedAtEpochMs = nowEpochMs,
                    availability = LookupAvailability.UNAVAILABLE.name,
                    source = "OFFLINE",
                    fetchedAtEpochMs = 0L,
                    expiresAtEpochMs = 0L
                )
                return FullPhoneLookupResult(
                    phoneTag = offlineEntity,
                    categoryBreakdown = categoryBreakdown,
                    recentReports = recentReports,
                    source = "OFFLINE",
                    lookupLatencyMs = lookupLatencyMs,
                    availability = LookupAvailability.UNAVAILABLE,
                    displayStatus = LookupDisplayStatus.OFFLINE,
                    confidence = ConfidenceTier.NONE,
                    isStale = false,
                    statusHeadline = "Tidak dapat mengecek nomor saat ini (offline)",
                    statusSubtext = "Koneksi server tidak tersedia dan nomor belum ada di cache lokal. Tetap waspada terhadap panggilan tak dikenal.",
                    verifiedLabel = null,
                    fetchedAtEpochMs = 0L
                )
            }

            val ageMs = if (entity.fetchedAtEpochMs > 0L) (nowEpochMs - entity.fetchedAtEpochMs).coerceAtLeast(0L) else 0L
            val staleByAge = entity.fetchedAtEpochMs > 0L && ageMs > PhoneNormalizer.CACHE_DISPLAY_TTL_MS
            val staleByExpiry = entity.expiresAtEpochMs in 1L..nowEpochMs
            val isStale = !entity.source.equals("FIXTURE", ignoreCase = true) && (staleByAge || staleByExpiry)
            val ageDays = ageMs / (24L * 60 * 60 * 1000L)

            val hasCurrentVerification = availability == LookupAvailability.AVAILABLE && !isStale &&
                entity.source.equals("SERVER", ignoreCase = true) && !entity.verifiedLabel.isNullOrBlank()
            val confidence = when {
                hasCurrentVerification -> ConfidenceTier.HIGH
                entity.uniqueReporters >= 5 -> ConfidenceTier.HIGH
                entity.uniqueReporters >= 2 -> ConfidenceTier.MEDIUM
                entity.uniqueReporters == 1 -> ConfidenceTier.LOW
                else -> ConfidenceTier.NONE
            }

            val hasCommunityTags = entity.contactTagCount > 0 || hasPositiveCommunityTags
            val displayStatus = when {
                hasCurrentVerification -> LookupDisplayStatus.VERIFIED
                entity.reputationLevel.equals(ReputationLevels.DANGER_SCAM, ignoreCase = true) -> LookupDisplayStatus.DANGER_SCAM
                entity.reputationLevel.equals(ReputationLevels.SPAM, ignoreCase = true) -> LookupDisplayStatus.SPAM
                entity.reputationLevel.equals(ReputationLevels.SUSPICIOUS, ignoreCase = true) -> LookupDisplayStatus.SUSPICIOUS
                entity.reputationLevel.equals(ReputationLevels.CLEAN, ignoreCase = true) && entity.uniqueReporters > 0 -> LookupDisplayStatus.CLEAN_OBSERVED
                entity.reputationLevel.equals(ReputationLevels.CLEAN, ignoreCase = true) && hasCommunityTags -> LookupDisplayStatus.COMMUNITY_TAGGED
                else -> LookupDisplayStatus.UNKNOWN
            }

            val headline = when (displayStatus) {
                LookupDisplayStatus.VERIFIED -> "Terverifikasi Resmi: ${entity.verifiedLabel}"
                LookupDisplayStatus.DANGER_SCAM -> if (entity.moderatorConfirmedDanger) {
                    "Risiko penipuan dikonfirmasi moderator"
                } else {
                    "Terdeteksi Berbahaya (${entity.uniqueReporters} pelapor)"
                }
                LookupDisplayStatus.SPAM -> if (entity.pendingDangerReview) {
                    "Dilaporkan, belum terverifikasi"
                } else {
                    "Dilaporkan Sebagai Spam (${entity.uniqueReporters} pelapor)"
                }
                LookupDisplayStatus.SUSPICIOUS -> "Perlu Waspada (${entity.uniqueReporters} pelapor)"
                LookupDisplayStatus.COMMUNITY_TAGGED -> entity.topCommunityLabel.ifBlank { "Identitas Komunitas" }
                LookupDisplayStatus.CLEAN_OBSERVED -> "Pernah Dicek (Laporan Historis Rendah)"
                LookupDisplayStatus.UNKNOWN -> "Belum ada data tentang nomor ini"
                LookupDisplayStatus.OFFLINE -> "Tidak dapat mengecek nomor saat ini (offline)"
            }

            val lowConfidenceNote = if (confidence == ConfidenceTier.LOW) {
                " Baru dilaporkan 1 pengguna (keyakinan rendah), belum cukup bukti kuat."
            } else {
                ""
            }
            val staleNote = if (isStale) {
                " Data cache offline berusia $ageDays hari dan mungkin kedaluwarsa."
            } else {
                ""
            }
            val sourceNote = when {
                entity.source.equals("FIXTURE", ignoreCase = true) -> " [Data contoh lokal DEBUG]."
                availability == LookupAvailability.UNAVAILABLE -> " [Sumber: cache offline]."
                else -> ""
            }

            val baseSubtext = when (displayStatus) {
                LookupDisplayStatus.VERIFIED -> "Nomor tercatat pada direktori resmi terverifikasi."
                LookupDisplayStatus.DANGER_SCAM -> "Skor risiko ${entity.spamScore.toInt()}/100. Jangan pernah bagikan OTP, PIN, atau pasang file APK."
                LookupDisplayStatus.SPAM -> if (entity.pendingDangerReview) {
                    "Skor risiko ${entity.spamScore.toInt()}/100. Indikasi penipuan masih menunggu peninjauan moderator."
                } else {
                    "Skor risiko ${entity.spamScore.toInt()}/100. Panggilan promosi/spam berulang dilaporkan komunitas."
                }
                LookupDisplayStatus.SUSPICIOUS -> "Ada indikasi mencurigakan dari komunitas.${lowConfidenceNote}"
                LookupDisplayStatus.COMMUNITY_TAGGED -> if (entity.contactTagCount > 0) {
                    "Tersimpan di buku kontak ${entity.contactTagCount} anggota komunitas. Belum ada laporan pelanggaran."
                } else {
                    "Diberi label komunitas tanpa laporan pelanggaran."
                }
                LookupDisplayStatus.CLEAN_OBSERVED -> "Skor saat ini ${entity.spamScore.toInt()}/100 dari ${entity.uniqueReporters} pelapor historis.${lowConfidenceNote}"
                LookupDisplayStatus.UNKNOWN -> "Belum ada laporan komunitas. Ketidakadaan laporan bukan jaminan aman."
                LookupDisplayStatus.OFFLINE -> "Perangkat sedang offline."
            }

            val effectiveSource = when {
                entity.source.equals("FIXTURE", ignoreCase = true) -> "FIXTURE"
                availability == LookupAvailability.UNAVAILABLE -> "CACHE"
                else -> entity.source.ifBlank { "SERVER" }
            }

            return FullPhoneLookupResult(
                phoneTag = entity.copy(
                    carrier = entity.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(e164) },
                    verifiedLabel = entity.verifiedLabel.takeIf { hasCurrentVerification }
                ),
                categoryBreakdown = categoryBreakdown,
                recentReports = recentReports,
                source = effectiveSource,
                lookupLatencyMs = lookupLatencyMs,
                availability = availability,
                displayStatus = displayStatus,
                confidence = confidence,
                isStale = isStale,
                statusHeadline = headline,
                statusSubtext = (baseSubtext + staleNote + sourceNote).trim(),
                verifiedLabel = entity.verifiedLabel.takeIf { hasCurrentVerification },
                fetchedAtEpochMs = entity.fetchedAtEpochMs
            )
        }
    }

    suspend fun submitUserFeedback(request: FeedbackRequestDto): Result<FeedbackResponseDto> = runCatching {
        val token = preferences.getAccessTokenSync()
        val bearer = if (token.isNotBlank()) "Bearer $token" else null
        val installId = preferences.getOrCreateInstallIdSync()
        try {
            apiService.submitFeedback(
                bearerToken = bearer,
                deviceId = installId,
                request = request
            ).data ?: error("Respons feedback dari server kosong")
        } catch (e: HttpException) {
            val serverMessage = extractServerErrorMessage(e)
            val msg = when (e.code()) {
                429 -> serverMessage ?: "Batas pengiriman feedback harian tercapai (maksimal 5 masukan/24 jam)."
                else -> serverMessage ?: "Gagal mengirim feedback ke server (HTTP ${e.code()})."
            }
            throw IllegalStateException(msg)
        } catch (e: java.io.IOException) {
            throw IllegalStateException("Tidak dapat terhubung ke server. Periksa koneksi internet Anda atau salin cadangan di bawah.", e)
        }
    }
}
