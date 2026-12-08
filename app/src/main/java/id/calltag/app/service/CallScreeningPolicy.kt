package id.calltag.app.service

import id.calltag.app.data.local.entity.CachedPhoneTag
import id.calltag.app.data.local.entity.CachedVerifiedNumber
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.data.remote.dto.ReputationLevels
import id.calltag.app.util.PhoneNormalizer

enum class ScreeningAction {
    ALLOW,
    SILENCE,
    BLOCK
}

enum class ScreeningReason {
    EMERGENCY,
    SAVED_CONTACT,
    VERIFIED,
    WHITELIST,
    SCAM_AUTO_BLOCK,
    REPEAT_CALLER_BYPASS,
    COURIER_BYPASS,
    UNSAVED_SILENCED,
    UNSAVED_BLOCKED,
    REPORTED_CALLER_ID,
    COMMUNITY_CALLER_ID,
    NORMAL
}

data class ScreeningInput(
    val phoneE164: String,
    val isEmergencyOrShortCode: Boolean,
    val hasContactsPermission: Boolean,
    val isSavedInContacts: Boolean,
    val isPersonallyWhitelisted: Boolean,
    val cachedPhoneTag: CachedPhoneTag?,
    val offlineVerified: CachedVerifiedNumber?,
    val autoBlockScammer: Boolean,
    val unknownCallMode: String,
    val focusModeActive: Boolean,
    val repeatCallerBypass: Boolean,
    val courierTagBypass: Boolean,
    val hasRecentCallWithin3Min: Boolean,
    val nowEpochMs: Long = System.currentTimeMillis()
)

data class ScreeningDecision(
    val action: ScreeningAction,
    val reason: ScreeningReason,
    val showAlert: Boolean,
    val shouldRecordLog: Boolean,
    val alertTag: CachedPhoneTag?
)

object CallScreeningPolicy {

    private val COURIER_KEYWORDS = listOf(
        "kurir", "paket", "jne", "j&t", "jnt", "sicepat", "shopee",
        "grab", "gojek", "maxim", "anteraja", "ninja", "ojol", "pos", "tiki", "lion parcel"
    )

    fun matchesCourierKeyword(label: String?, tagsSummary: String?): Boolean {
        val combined = listOfNotNull(label, tagsSummary).joinToString(" ").lowercase()
        if (combined.isBlank()) return false
        return COURIER_KEYWORDS.any { combined.contains(it) }
    }

    fun evaluateIncomingCall(input: ScreeningInput): ScreeningDecision {
        // 1. Kode pendek & darurat nasional selalu lolos tanpa interupsi
        if (input.isEmergencyOrShortCode || PhoneNormalizer.isEmergencyOrShortCode(input.phoneE164)) {
            return ScreeningDecision(ScreeningAction.ALLOW, ScreeningReason.EMERGENCY, false, false, null)
        }

        // 2. Tersimpan di buku kontak HP -> selalu lolos
        if (input.hasContactsPermission && input.isSavedInContacts) {
            return ScreeningDecision(ScreeningAction.ALLOW, ScreeningReason.SAVED_CONTACT, false, false, null)
        }

        val liveVerified = input.cachedPhoneTag != null && !input.cachedPhoneTag.verifiedLabel.isNullOrBlank()
        val offlineVerified = input.offlineVerified != null &&
            input.offlineVerified.status == "ACTIVE" &&
            input.offlineVerified.expiresAtEpochMs > input.nowEpochMs

        // 3. Nomor resmi terverifikasi atau daftar pengecualian pribadi -> selalu lolos
        if (liveVerified || offlineVerified) {
            val alertEntity = input.cachedPhoneTag ?: input.offlineVerified?.let { v ->
                CachedPhoneTag(
                    phoneE164 = v.phoneE164,
                    carrier = PhoneNormalizer.detectCarrierContext(v.phoneE164),
                    reputationLevel = ReputationLevels.CLEAN,
                    spamScore = 0.0,
                    isDanger = false,
                    primaryCategory = "",
                    primaryCategoryLabel = v.kind,
                    topCommunityLabel = v.displayLabel,
                    tagsSummary = v.displayLabel,
                    uniqueReporters = 0,
                    syncVersion = 0L,
                    source = "CACHE",
                    verifiedLabel = v.kind
                )
            }
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.VERIFIED,
                showAlert = alertEntity != null,
                shouldRecordLog = alertEntity != null,
                alertTag = alertEntity
            )
        }

        if (input.isPersonallyWhitelisted) {
            return ScreeningDecision(ScreeningAction.ALLOW, ScreeningReason.WHITELIST, false, false, null)
        }

        val pt = input.cachedPhoneTag
        // 4. Auto-Block Scammer (konservatif DANGER_SCAM + SERVER + <= 14 hari + opt-in)
        if (pt != null && PhoneNormalizer.shouldAutoBlock(
                reputationLevel = pt.reputationLevel,
                spamScore = pt.spamScore,
                primaryCategory = pt.primaryCategory,
                autoBlockEnabled = input.autoBlockScammer,
                source = pt.source,
                fetchedAtEpochMs = pt.fetchedAtEpochMs,
                nowEpochMs = input.nowEpochMs,
                isWhitelisted = false,
                phoneE164 = pt.phoneE164
            )
        ) {
            return ScreeningDecision(
                action = ScreeningAction.BLOCK,
                reason = ScreeningReason.SCAM_AUTO_BLOCK,
                showAlert = true,
                shouldRecordLog = true,
                alertTag = pt
            )
        }

        val rep = pt?.reputationLevel?.uppercase().orEmpty()
        val isCleanOrUnknown = pt == null || rep == ReputationLevels.CLEAN || rep == "UNKNOWN"
        val hasCommunityLabel = pt != null && (pt.contactTagCount > 0 || pt.topCommunityLabel.isNotBlank() || pt.tagsSummary.isNotBlank())

        // 5. Anti Asal Nelpon & Mode Fokus Kuliah (WAJIB fallback OFF jika izin kontak dicabut)
        val effectiveUnsavedMode = if (!input.hasContactsPermission) {
            CallTagPreferences.UNKNOWN_MODE_OFF
        } else {
            val baseMode = input.unknownCallMode.uppercase()
            when {
                baseMode == CallTagPreferences.UNKNOWN_MODE_BLOCK -> CallTagPreferences.UNKNOWN_MODE_BLOCK
                input.focusModeActive || baseMode == CallTagPreferences.UNKNOWN_MODE_SILENCE -> CallTagPreferences.UNKNOWN_MODE_SILENCE
                else -> CallTagPreferences.UNKNOWN_MODE_OFF
            }
        }

        if (effectiveUnsavedMode != CallTagPreferences.UNKNOWN_MODE_OFF) {
            val fallbackEntity = pt ?: CachedPhoneTag(
                phoneE164 = input.phoneE164,
                carrier = PhoneNormalizer.detectCarrierContext(input.phoneE164),
                reputationLevel = "UNKNOWN",
                spamScore = 0.0,
                isDanger = false,
                primaryCategory = "",
                primaryCategoryLabel = "Nomor Belum Disimpan",
                topCommunityLabel = "Nomor belum tersimpan",
                tagsSummary = "",
                uniqueReporters = 0,
                syncVersion = 0L,
                source = "LOCAL"
            )

            // Smart Bypass HANYA untuk CLEAN / UNKNOWN — tidak pernah meloloskan spammer
            if (isCleanOrUnknown && input.repeatCallerBypass && input.hasRecentCallWithin3Min) {
                return ScreeningDecision(
                    action = ScreeningAction.ALLOW,
                    reason = ScreeningReason.REPEAT_CALLER_BYPASS,
                    showAlert = true,
                    shouldRecordLog = true,
                    alertTag = fallbackEntity
                )
            }
            if (isCleanOrUnknown && input.courierTagBypass && hasCommunityLabel &&
                matchesCourierKeyword(pt?.topCommunityLabel, pt?.tagsSummary)
            ) {
                return ScreeningDecision(
                    action = ScreeningAction.ALLOW,
                    reason = ScreeningReason.COURIER_BYPASS,
                    showAlert = true,
                    shouldRecordLog = true,
                    alertTag = fallbackEntity
                )
            }

            return if (effectiveUnsavedMode == CallTagPreferences.UNKNOWN_MODE_BLOCK) {
                ScreeningDecision(
                    action = ScreeningAction.BLOCK,
                    reason = ScreeningReason.UNSAVED_BLOCKED,
                    showAlert = true,
                    shouldRecordLog = true,
                    alertTag = fallbackEntity
                )
            } else {
                ScreeningDecision(
                    action = ScreeningAction.SILENCE,
                    reason = ScreeningReason.UNSAVED_SILENCED,
                    showAlert = true,
                    shouldRecordLog = true,
                    alertTag = fallbackEntity
                )
            }
        }

        // 6. Caller ID untuk nomor terlapor (SUSPICIOUS / SPAM / DANGER_SCAM) atau nomor CLEAN bertag komunitas
        if (pt != null && (rep == ReputationLevels.DANGER_SCAM || rep == ReputationLevels.SPAM || rep == ReputationLevels.SUSPICIOUS)) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.REPORTED_CALLER_ID,
                showAlert = true,
                shouldRecordLog = true,
                alertTag = pt
            )
        }
        if (pt != null && rep == ReputationLevels.CLEAN && hasCommunityLabel) {
            return ScreeningDecision(
                action = ScreeningAction.ALLOW,
                reason = ScreeningReason.COMMUNITY_CALLER_ID,
                showAlert = true,
                shouldRecordLog = true,
                alertTag = pt
            )
        }

        return ScreeningDecision(ScreeningAction.ALLOW, ScreeningReason.NORMAL, false, false, null)
    }
}

