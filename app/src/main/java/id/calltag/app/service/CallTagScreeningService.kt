package id.calltag.app.service

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import id.calltag.app.BuildConfig
import id.calltag.app.CallTagApplication
import id.calltag.app.data.local.entity.CallScreeningLog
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

                    val lookupResult = runCatching {
                        repository.screenIncomingPhone(normalizedE164)
                    }.getOrNull()

                    val isVerified = !lookupResult?.phoneTag?.verifiedLabel.isNullOrBlank()
                    if (lookupResult == null ||
                        (!isVerified && (
                            lookupResult.phoneTag.reputationLevel.equals("CLEAN", ignoreCase = true) ||
                                lookupResult.phoneTag.reputationLevel.equals("UNKNOWN", ignoreCase = true)
                            ))
                    ) {
                        if (responded.compareAndSet(false, true)) {
                            allowIncomingCall(callDetails)
                        }
                        return@withTimeoutOrNull
                    }

                    val phoneTag = lookupResult.phoneTag
                    val autoBlockEnabled = preferences.isAutoBlockScammerEnabled()
                    val showAlert = preferences.showHeadsUpAlertFlow.first()
                    val shouldBlock = PhoneNormalizer.shouldAutoBlock(
                        reputationLevel = phoneTag.reputationLevel,
                        spamScore = phoneTag.spamScore,
                        primaryCategory = phoneTag.primaryCategory,
                        autoBlockEnabled = autoBlockEnabled,
                        source = phoneTag.source,
                        fetchedAtEpochMs = phoneTag.fetchedAtEpochMs,
                        isWhitelisted = isVerified ||
                            preferences.isPersonallyWhitelisted(normalizedE164),
                        phoneE164 = phoneTag.phoneE164
                    )

                    val maskedPhone = PhoneNormalizer.maskPhone(phoneTag.phoneE164)
                    if (BuildConfig.DEBUG) {
                        Log.i(
                            TAG,
                            "Screened call from $maskedPhone: level=${phoneTag.reputationLevel}, " +
                                "verified=$isVerified, source=${phoneTag.source}, blocked=$shouldBlock"
                        )
                    }

                    if (responded.compareAndSet(false, true)) {
                        if (shouldBlock) {
                            val rejectResponse = CallResponse.Builder()
                                .setDisallowCall(true)
                                .setRejectCall(true)
                                .setSkipCallLog(false)
                                .setSkipNotification(false)
                                .build()
                            respondToCall(callDetails, rejectResponse)
                        } else {
                            allowIncomingCall(callDetails)
                        }
                    }

                    // Jalankan pencatatan riwayat & alert di scope aplikasi agar tidak terpotong onDestroy() Telecom.
                    // Simpan E.164 asli secara lokal (allowBackup=false & dibersihkan saat hapus akun)
                    // agar riwayat panggilan dapat diklik untuk cek ulang, lapor, atau pengecualian.
                    val appContext = applicationContext
                    app.applicationScope.launch {
                        runCatching {
                            repository.recordScreeningLog(
                                CallScreeningLog(
                                    phoneE164 = phoneTag.phoneE164,
                                    tagLabel = phoneTag.topCommunityLabel,
                                    categoryCode = phoneTag.primaryCategory,
                                    reputationLevel = if (isVerified) "VERIFIED" else phoneTag.reputationLevel,
                                    spamScore = phoneTag.spamScore,
                                    wasBlocked = shouldBlock,
                                    detectionSource = lookupResult.source
                                ),
                                owner = historyOwner
                            )
                        }
                        CallerIdNotifier.showCallerAlert(
                            context = appContext,
                            phoneTag = phoneTag,
                            wasAutoBlocked = shouldBlock,
                            showNotification = showAlert
                        )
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
