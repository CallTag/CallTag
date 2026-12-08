package id.calltag.app

import id.calltag.app.data.local.entity.CachedPhoneTag
import id.calltag.app.data.local.entity.CachedVerifiedNumber
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.data.remote.dto.ReputationLevels
import id.calltag.app.service.CallScreeningPolicy
import id.calltag.app.service.ScreeningAction
import id.calltag.app.service.ScreeningInput
import id.calltag.app.service.ScreeningReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallScreeningPolicyTest {

    private fun baseInput(
        phone: String = "+6281200009999",
        now: Long = 1_760_000_000_000L
    ) = ScreeningInput(
        phoneE164 = phone,
        isEmergencyOrShortCode = false,
        hasContactsPermission = true,
        isSavedInContacts = false,
        isPersonallyWhitelisted = false,
        cachedPhoneTag = null,
        offlineVerified = null,
        autoBlockScammer = false,
        unknownCallMode = CallTagPreferences.UNKNOWN_MODE_OFF,
        focusModeActive = false,
        repeatCallerBypass = true,
        courierTagBypass = true,
        hasRecentCallWithin3Min = false,
        nowEpochMs = now
    )

    @Test
    fun emergencySavedAndVerifiedAlwaysAllowEvenUnderBlockUnsaved() {
        val now = 1_760_000_000_000L
        val emergency = CallScreeningPolicy.evaluateIncomingCall(
            baseInput(phone = "112", now = now).copy(
                isEmergencyOrShortCode = true,
                unknownCallMode = CallTagPreferences.UNKNOWN_MODE_BLOCK
            )
        )
        assertEquals(ScreeningAction.ALLOW, emergency.action)
        assertEquals(ScreeningReason.EMERGENCY, emergency.reason)

        val saved = CallScreeningPolicy.evaluateIncomingCall(
            baseInput(now = now).copy(
                isSavedInContacts = true,
                unknownCallMode = CallTagPreferences.UNKNOWN_MODE_BLOCK
            )
        )
        assertEquals(ScreeningAction.ALLOW, saved.action)
        assertEquals(ScreeningReason.SAVED_CONTACT, saved.reason)

        val verified = CallScreeningPolicy.evaluateIncomingCall(
            baseInput(phone = "+62222000101", now = now).copy(
                offlineVerified = CachedVerifiedNumber(
                    phoneE164 = "+62222000101",
                    kind = "CAMPUS",
                    displayLabel = "BAAK Kampus",
                    sourceUrl = "https://akademik.kampus.ac.id",
                    verifiedAtEpochMs = now - 1000,
                    expiresAtEpochMs = now + 86_400_000L,
                    status = "ACTIVE"
                ),
                unknownCallMode = CallTagPreferences.UNKNOWN_MODE_BLOCK
            )
        )
        assertEquals(ScreeningAction.ALLOW, verified.action)
        assertEquals(ScreeningReason.VERIFIED, verified.reason)
        assertTrue(verified.showAlert)
    }

    @Test
    fun revokedContactsPermissionFallsBackSafelyToOff() {
        val d = CallScreeningPolicy.evaluateIncomingCall(
            baseInput().copy(
                hasContactsPermission = false,
                unknownCallMode = CallTagPreferences.UNKNOWN_MODE_BLOCK,
                focusModeActive = true
            )
        )
        assertEquals(ScreeningAction.ALLOW, d.action)
        assertEquals(ScreeningReason.NORMAL, d.reason)
    }

    @Test
    fun repeatCallerAndCourierBypassWorkOnlyForCleanOrUnknownNeverSpammers() {
        val now = 1_760_000_000_000L
        val cleanRepeat = CallScreeningPolicy.evaluateIncomingCall(
            baseInput(now = now).copy(
                unknownCallMode = CallTagPreferences.UNKNOWN_MODE_BLOCK,
                hasRecentCallWithin3Min = true
            )
        )
        assertEquals(ScreeningAction.ALLOW, cleanRepeat.action)
        assertEquals(ScreeningReason.REPEAT_CALLER_BYPASS, cleanRepeat.reason)

        val courierClean = CallScreeningPolicy.evaluateIncomingCall(
            baseInput(now = now).copy(
                unknownCallMode = CallTagPreferences.UNKNOWN_MODE_SILENCE,
                cachedPhoneTag = CachedPhoneTag(
                    phoneE164 = "+6281200009999",
                    carrier = "Telkomsel",
                    reputationLevel = ReputationLevels.CLEAN,
                    spamScore = 0.0,
                    isDanger = false,
                    primaryCategory = "",
                    primaryCategoryLabel = "",
                    topCommunityLabel = "Kurir J&T Paket",
                    tagsSummary = "Kurir J&T Paket (3)",
                    uniqueReporters = 0,
                    syncVersion = 0L,
                    contactTagCount = 3
                )
            )
        )
        assertEquals(ScreeningAction.ALLOW, courierClean.action)
        assertEquals(ScreeningReason.COURIER_BYPASS, courierClean.reason)

        // Spammer yang menelepon berulang TETAP disenyapkan/ditolak mode Fokus/Anti Asal Nelpon (tidak di-bypass!)
        val spamRepeat = CallScreeningPolicy.evaluateIncomingCall(
            baseInput(now = now).copy(
                focusModeActive = true,
                hasRecentCallWithin3Min = true,
                cachedPhoneTag = CachedPhoneTag(
                    phoneE164 = "+6281200009999",
                    carrier = "Telkomsel",
                    reputationLevel = ReputationLevels.SPAM,
                    spamScore = 55.0,
                    isDanger = false,
                    primaryCategory = "TELEMARKETING",
                    primaryCategoryLabel = "Telemarketing",
                    topCommunityLabel = "Kurir Telemarketing",
                    tagsSummary = "Kurir Telemarketing (5)",
                    uniqueReporters = 5,
                    syncVersion = 1L,
                    fetchedAtEpochMs = now
                )
            )
        )
        assertEquals(ScreeningAction.SILENCE, spamRepeat.action)
        assertEquals(ScreeningReason.UNSAVED_SILENCED, spamRepeat.reason)
    }

    @Test
    fun cleanWithCommunityTagShowsCallerIdWithoutBlocking() {
        val d = CallScreeningPolicy.evaluateIncomingCall(
            baseInput().copy(
                cachedPhoneTag = CachedPhoneTag(
                    phoneE164 = "+6281200009999",
                    carrier = "Telkomsel",
                    reputationLevel = ReputationLevels.CLEAN,
                    spamScore = 0.0,
                    isDanger = false,
                    primaryCategory = "",
                    primaryCategoryLabel = "",
                    topCommunityLabel = "Budi TI-5A",
                    tagsSummary = "Budi TI-5A (4)",
                    uniqueReporters = 0,
                    syncVersion = 0L,
                    contactTagCount = 4
                )
            )
        )
        assertEquals(ScreeningAction.ALLOW, d.action)
        assertEquals(ScreeningReason.COMMUNITY_CALLER_ID, d.reason)
        assertTrue(d.showAlert)
        assertTrue(d.shouldRecordLog)
    }

    @Test
    fun cleanWithoutTagsStaysQuietAndFocusModeSilencesUnsaved() {
        val normal = CallScreeningPolicy.evaluateIncomingCall(baseInput())
        assertEquals(ScreeningAction.ALLOW, normal.action)
        assertFalse(normal.showAlert)

        val silenced = CallScreeningPolicy.evaluateIncomingCall(
            baseInput().copy(focusModeActive = true)
        )
        assertEquals(ScreeningAction.SILENCE, silenced.action)
        assertEquals(ScreeningReason.UNSAVED_SILENCED, silenced.reason)
        assertTrue(silenced.showAlert)
        assertTrue(silenced.shouldRecordLog)
    }
}

