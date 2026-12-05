package id.calltag.app.service

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import id.calltag.app.BuildConfig
import id.calltag.app.CallTagApplication
import id.calltag.app.data.local.entity.CallScreeningLog
import id.calltag.app.util.LocalContactChecker
import id.calltag.app.util.PhoneNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Layanan sistem Android (turunan CallScreeningService) untuk mendeteksi Caller ID
 * dan melakukan pemblokiran otomatis (Spam Guard) pada panggilan masuk.
 *
 * Alur eksekusi:
 * 1. Saat onScreenCall dipanggil, ekstrak nomor penelepon dan normalisasi ke E.164 (misal 08xx -> +628xx).
 * 2. Lakukan pengecekan ke Room Database (Local Cache) terlebih dahulu. Jika belum ada, panggil
 *    `GET /api/v1/phones/{e164}` dengan batas timeout ketat (800 ms).
 * 3. Jika nomor teridentifikasi memiliki skor bahaya tinggi (Pinjol Ilegal / Penipuan APK / CS Palsu / Judol)
 *    dan opsi "Auto-Block Scammer" aktif di DataStore, tolak panggilan secara otomatis menggunakan
 *    CallResponse.Builder().setDisallowCall(true).setRejectCall(true).
 * 4. Tampilkan Heads-Up Notification berprioritas tinggi & Overlay Caller ID berisi Nama Tag Penelepon,
 *    Skor Bahaya, dan Kategori Scam-nya.
 */
class CallTagScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(callDetails: Call.Details) {
        // Hanya saring panggilan masuk (DIRECTION_INCOMING pada API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
                allowIncomingCall(callDetails)
                return
            }
        }

        if (BuildConfig.DEBUG) Log.d(TAG, "Callback penyaringan panggilan masuk diterima")

        val rawNumber = callDetails.handle?.schemeSpecificPart
        val normalizedE164 = PhoneNormalizer.normalizeToE164(rawNumber)

        if (normalizedE164.isEmpty()) {
            allowIncomingCall(callDetails)
            return
        }

        val app = applicationContext as? CallTagApplication
        if (app == null) {
            allowIncomingCall(callDetails)
            return
        }

        val historyOwner = app.preferences.sessionIdSync()
        serviceScope.launch {
            val responded = AtomicBoolean(false)
            try {
                withTimeoutOrNull(4_200L) {
                    if (PhoneNormalizer.isEmergencyOrShortCode(rawNumber)) {
                        if (responded.compareAndSet(false, true)) {
                            allowIncomingCall(callDetails)
                        }
                        return@withTimeoutOrNull
                    }

                    val repository = app.repository
                    val preferences = app.preferences
                    val now = System.currentTimeMillis()
                    val hasContactsPerm = LocalContactChecker.hasContactsPermission(applicationContext)
                    val savedInContacts = hasContactsPerm && LocalContactChecker.isSavedInContacts(applicationContext, rawNumber)

                    if (savedInContacts) {
                        if (responded.compareAndSet(false, true)) {
                            allowIncomingCall(callDetails)
                        }
                        return@withTimeoutOrNull
                    }

                    val lookupResult = runCatching {
                        repository.screenIncomingPhone(normalizedE164)
                    }.getOrNull()

                    val offlineVerified = runCatching {
                        app.database.verifiedNumberDao().findActiveByPhone(normalizedE164, now)
                    }.getOrNull()

                    val recentCallsCount = runCatching {
                        app.database.callScreeningLogDao().countRecentForPhone(
                            normalizedE164,
                            now - 180_000L
                        )
                    }.getOrDefault(0)

                    val autoBlockEnabled = preferences.isAutoBlockScammerEnabled()
                    val showAlert = preferences.showHeadsUpAlertFlow.first()
                    val unknownMode = preferences.unknownCallModeFlow.first()
                    val focusUntil = preferences.focusModeUntilEpochMsFlow.first()
                    val repeatBypass = preferences.repeatCallerBypassFlow.first()
                    val courierBypass = preferences.courierTagBypassFlow.first()
                    val personallyWhitelisted = preferences.isPersonallyWhitelisted(normalizedE164)

                    val decision = CallScreeningPolicy.evaluateIncomingCall(
                        ScreeningInput(
                            phoneE164 = normalizedE164,
                            isEmergencyOrShortCode = false,
                            hasContactsPermission = hasContactsPerm,
                            isSavedInContacts = false,
                            isPersonallyWhitelisted = personallyWhitelisted,
                            cachedPhoneTag = lookupResult?.phoneTag,
                            offlineVerified = offlineVerified,
                            autoBlockScammer = autoBlockEnabled,
                            unknownCallMode = unknownMode,
                            focusModeActive = focusUntil > now,
                            repeatCallerBypass = repeatBypass,
                            courierTagBypass = courierBypass,
                            hasRecentCallWithin3Min = recentCallsCount > 0,
                            nowEpochMs = now
                        )
                    )

                    val maskedPhone = PhoneNormalizer.maskPhone(normalizedE164)
                    if (BuildConfig.DEBUG) {
                        Log.i(
                            TAG,
                            "Screened call from $maskedPhone: action=${decision.action}, reason=${decision.reason}"
                        )
                    }

                    if (responded.compareAndSet(false, true)) {
                        when (decision.action) {
                            ScreeningAction.BLOCK -> {
                                val rejectResponse = CallResponse.Builder()
                                    .setDisallowCall(true)
                                    .setRejectCall(true)
                                    .setSkipCallLog(false)
                                    .setSkipNotification(false)
                                    .build()
                                respondToCall(callDetails, rejectResponse)
                            }
                            ScreeningAction.SILENCE -> {
                                val builder = CallResponse.Builder()
                                    .setDisallowCall(false)
                                    .setRejectCall(false)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    builder.setSilenceCall(true)
                                }
                                respondToCall(callDetails, builder.build())
                            }
                            ScreeningAction.ALLOW -> allowIncomingCall(callDetails)
                        }
                    }

                    val alertTag = decision.alertTag
                    if (decision.shouldRecordLog && alertTag != null) {
                        val appContext = applicationContext
                        val logLabel = when (decision.reason) {
                            ScreeningReason.UNSAVED_SILENCED -> alertTag.topCommunityLabel.ifBlank { "Disenyapkan · Nomor belum disimpan" }
                            ScreeningReason.UNSAVED_BLOCKED -> alertTag.topCommunityLabel.ifBlank { "Ditolak · Nomor belum disimpan" }
                            ScreeningReason.REPEAT_CALLER_BYPASS -> "${alertTag.topCommunityLabel} (Panggilan berulang)"
                            else -> alertTag.topCommunityLabel
                        }
                        val repLabel = if (!alertTag.verifiedLabel.isNullOrBlank()) "VERIFIED" else alertTag.reputationLevel
                        app.applicationScope.launch {
                            runCatching {
                                repository.recordScreeningLog(
                                    CallScreeningLog(
                                        phoneE164 = alertTag.phoneE164,
                                        tagLabel = logLabel,
                                        categoryCode = alertTag.primaryCategory,
                                        reputationLevel = repLabel,
                                        spamScore = alertTag.spamScore,
                                        wasBlocked = decision.action == ScreeningAction.BLOCK,
                                        detectionSource = lookupResult?.source ?: alertTag.source,
                                        actionTaken = when (decision.reason) {
                                            ScreeningReason.UNSAVED_SILENCED -> "SILENCED"
                                            ScreeningReason.REPEAT_CALLER_BYPASS -> "REPEAT_BYPASS"
                                            ScreeningReason.COURIER_BYPASS -> "COURIER_BYPASS"
                                            else -> if (decision.action == ScreeningAction.BLOCK) "BLOCKED" else "ALLOWED"
                                        }
                                    ),
                                    owner = historyOwner
                                )
                            }
                            if (decision.showAlert) {
                                CallerIdNotifier.showCallerAlert(
                                    context = appContext,
                                    phoneTag = alertTag,
                                    wasAutoBlocked = decision.action == ScreeningAction.BLOCK,
                                    showNotification = showAlert,
                                    screeningReason = decision.reason
                                )
                            }
                        }
                    }
                }
            } finally {
                if (responded.compareAndSet(false, true)) {
                    allowIncomingCall(callDetails)
                }
            }
        }
    }

    private fun allowIncomingCall(callDetails: Call.Details) {
        val allowResponse = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(callDetails, allowResponse)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "CallTagScreeningSvc"
    }
}
