package id.calltag.app.ui.viewmodel

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import id.calltag.app.BuildConfig
import id.calltag.app.data.local.OfflineSeedData
import id.calltag.app.data.local.entity.CachedPhoneTag
import id.calltag.app.data.local.entity.CachedVerifiedNumber
import id.calltag.app.data.local.entity.CallScreeningLog
import id.calltag.app.data.local.entity.EmergencyContact
import id.calltag.app.data.local.entity.PendingDisputeEntity
import id.calltag.app.data.local.entity.PendingReportEntity
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.data.remote.dto.DisputeResponseDto
import id.calltag.app.data.remote.dto.FeedbackRequestDto
import id.calltag.app.data.remote.dto.FeedbackResponseDto
import id.calltag.app.data.remote.dto.MeResponseDto
import id.calltag.app.data.remote.dto.OfficialChannelDto
import id.calltag.app.data.remote.dto.ReportResponseDto
import id.calltag.app.data.remote.dto.ScamCategories
import id.calltag.app.data.repository.CallTagRepository
import id.calltag.app.data.repository.ContactSyncManager
import id.calltag.app.data.repository.ContactSyncProgress
import id.calltag.app.data.repository.ContactSyncSummary
import id.calltag.app.data.repository.FullPhoneLookupResult
import id.calltag.app.data.repository.LookupAvailability
import id.calltag.app.data.repository.OfflineCacheStats
import id.calltag.app.util.AppUpdateChecker
import id.calltag.app.util.AppUpdateInfo
import id.calltag.app.util.AppUpdatePolicy
import id.calltag.app.util.PhoneNormalizer
import id.calltag.app.util.ReportEvidenceImage
import id.calltag.app.util.ReportEvidenceImageException
import id.calltag.app.util.prepareReportEvidence
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

sealed interface UiLoadState<out T> {
    data object Idle : UiLoadState<Nothing>
    data object Loading : UiLoadState<Nothing>
    data class Success<T>(val data: T) : UiLoadState<T>
    data class Error(val message: String) : UiLoadState<Nothing>
}

sealed interface UpdateCheckStatus {
    data object Idle : UpdateCheckStatus
    data object Checking : UpdateCheckStatus
    data class Available(val info: AppUpdateInfo) : UpdateCheckStatus
    data class UpToDate(val currentVersion: String) : UpdateCheckStatus
    data class Error(val message: String) : UpdateCheckStatus
}

internal data class ReportEvidenceDraft(
    val occurredOn: LocalDate? = null,
    val image: ReportEvidenceImage? = null,
    val isLoadingImage: Boolean = false,
    val imageError: String? = null
)

class CallTagMainViewModel(
    private val repository: CallTagRepository,
    private val preferences: CallTagPreferences,
    private val contactSyncManager: ContactSyncManager? = null
) : ViewModel() {

    // Pengaturan Tema & Spam Guard
    val isDarkMode: StateFlow<Boolean> = preferences.darkModeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val onboardingCompletedVersion: StateFlow<Int> = preferences.onboardingCompletedVersionFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, -1)
    val contactSyncConsentAccepted: StateFlow<Boolean> = preferences.contactSyncConsentAcceptedFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val contactSyncAutoEnabled: StateFlow<Boolean> = preferences.contactSyncAutoEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val lastContactSyncAt: StateFlow<Long> = preferences.lastContactSyncAtFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)
    val lastContactSyncCount: StateFlow<Int> = preferences.lastContactSyncCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val unknownCallMode: StateFlow<String> = preferences.unknownCallModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CallTagPreferences.UNKNOWN_MODE_OFF)
    val repeatCallerBypass: StateFlow<Boolean> = preferences.repeatCallerBypassFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val courierTagBypass: StateFlow<Boolean> = preferences.courierTagBypassFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val focusModeUntilEpochMs: StateFlow<Long> = preferences.focusModeUntilEpochMsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private val _contactSyncProgress = MutableStateFlow<ContactSyncProgress?>(null)
    val contactSyncProgress: StateFlow<ContactSyncProgress?> = _contactSyncProgress.asStateFlow()

    private val _isContactSyncing = MutableStateFlow(false)
    val isContactSyncing: StateFlow<Boolean> = _isContactSyncing.asStateFlow()

    private val _contactSyncResult = MutableStateFlow<UiLoadState<ContactSyncSummary>>(UiLoadState.Idle)
    val contactSyncResult: StateFlow<UiLoadState<ContactSyncSummary>> = _contactSyncResult.asStateFlow()

    private val _feedbackSubmissionState = MutableStateFlow<UiLoadState<FeedbackResponseDto>>(UiLoadState.Idle)
    val feedbackSubmissionState: StateFlow<UiLoadState<FeedbackResponseDto>> = _feedbackSubmissionState.asStateFlow()

    private val _updateCheckStatus = MutableStateFlow<UpdateCheckStatus>(UpdateCheckStatus.Idle)
    val updateCheckStatus: StateFlow<UpdateCheckStatus> = _updateCheckStatus.asStateFlow()

    private val _pendingUpdateDialog = MutableStateFlow<AppUpdateInfo?>(null)
    val pendingUpdateDialog: StateFlow<AppUpdateInfo?> = _pendingUpdateDialog.asStateFlow()

    private var hasRunStartupUpdateCheck = false

    val verifiedDirectory: StateFlow<List<CachedVerifiedNumber>> =
        repository.observeActiveVerifiedNumbers()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val isLoggedIn: StateFlow<Boolean> = preferences.isLoggedInFlow
    val sessionDisplayName: StateFlow<String> = preferences.sessionDisplayNameFlow
    val sessionRevision = preferences.sessionRevision
    fun uiSessionKey(): String = preferences.sessionGenerationSync()
    val personalWhitelist: Flow<Set<String>> = preferences.personalWhitelistFlow
    private val _backendHealthState = MutableStateFlow<UiLoadState<String>>(UiLoadState.Idle)
    val backendHealthState: StateFlow<UiLoadState<String>> = _backendHealthState.asStateFlow()

    val autoBlockScammer: StateFlow<Boolean> = preferences.autoBlockScammerFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val showHeadsUpAlert: StateFlow<Boolean> = preferences.showHeadsUpAlertFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    // Layar 1: Home Lookup & Riwayat Panggilan
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _lookupState = MutableStateFlow<UiLoadState<FullPhoneLookupResult>>(UiLoadState.Idle)
    val lookupState: StateFlow<UiLoadState<FullPhoneLookupResult>> = _lookupState.asStateFlow()
    private var lookupJob: Job? = null

    private val _activeOverlayPreview = MutableStateFlow<FullPhoneLookupResult?>(null)
    val activeOverlayPreview: StateFlow<FullPhoneLookupResult?> = _activeOverlayPreview.asStateFlow()

    val recentScreeningLogs: Flow<List<CallScreeningLog>> = repository.observeRecentScreeningLogs()

    val dangerScammers: StateFlow<List<CachedPhoneTag>> = repository.observeDangerScammers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Layar 2: Direktori Darurat Nasional & Lokal
    val nationalEmergencyContacts: StateFlow<List<EmergencyContact>> =
        repository.observeNationalEmergencyContacts()
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                OfflineSeedData.getInitialEmergencyContacts().filter { it.scope == "NATIONAL" }
            )

    private val _selectedProvince = MutableStateFlow("")
    val selectedProvince: StateFlow<String> = _selectedProvince.asStateFlow()

    private val _selectedCity = MutableStateFlow("")
    val selectedCity: StateFlow<String> = _selectedCity.asStateFlow()

    private val _selectedAgencyType = MutableStateFlow("")
    val selectedAgencyType: StateFlow<String> = _selectedAgencyType.asStateFlow()

    val localEmergencyContacts = repository.observeLocalEmergencyContacts()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            OfflineSeedData.getInitialEmergencyContacts().filter { it.scope == "LOCAL" }
        )

    val filteredLocalEmergencyContacts: StateFlow<List<EmergencyContact>> = combine(
        localEmergencyContacts,
        _selectedProvince,
        _selectedCity,
        _selectedAgencyType
    ) { list, prov, city, agency ->
        list.filter { item ->
            val matchProv = prov.isBlank() || item.province.equals(prov, ignoreCase = true)
            val matchCity = city.isBlank() || item.cityRegency.equals(city, ignoreCase = true)
            val matchAgency = agency.isBlank() || item.agencyType.equals(agency, ignoreCase = true)
            matchProv && matchCity && matchAgency
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Layar 3: Lapor Komunitas, Official Reporting Hub, & Dispute
    private val _reportSubmissionState = MutableStateFlow<UiLoadState<ReportResponseDto>>(UiLoadState.Idle)
    val reportSubmissionState: StateFlow<UiLoadState<ReportResponseDto>> = _reportSubmissionState.asStateFlow()
    private val _reportEvidenceDraft = MutableStateFlow(ReportEvidenceDraft())
    internal val reportEvidenceDraft: StateFlow<ReportEvidenceDraft> = _reportEvidenceDraft.asStateFlow()
    private var reportImageJob: Job? = null

    private val _disputeSubmissionState = MutableStateFlow<UiLoadState<DisputeResponseDto>>(UiLoadState.Idle)
    val disputeSubmissionState: StateFlow<UiLoadState<DisputeResponseDto>> = _disputeSubmissionState.asStateFlow()

    val pendingReports: Flow<List<PendingReportEntity>> = repository.observePendingReports()

    val pendingDisputes: Flow<List<PendingDisputeEntity>> = repository.observePendingDisputes()

    private val _disputeLookupState = MutableStateFlow<UiLoadState<DisputeResponseDto>>(UiLoadState.Idle)
    val disputeLookupState: StateFlow<UiLoadState<DisputeResponseDto>> = _disputeLookupState.asStateFlow()
    private var disputeLookupJob: Job? = null

    private val _officialChannels = MutableStateFlow(OfflineSeedData.getInitialOfficialChannels())
    val officialChannels: StateFlow<List<OfficialChannelDto>> = _officialChannels.asStateFlow()

    private val _lastReportedPhoneForCopy = MutableStateFlow("")
    val lastReportedPhoneForCopy: StateFlow<String> = _lastReportedPhoneForCopy.asStateFlow()

    // Layar 4: Spam Guard, Akun UU PDP & Offline Delta Sync
    private val _accountProfileState = MutableStateFlow<UiLoadState<MeResponseDto>>(UiLoadState.Idle)
    val accountProfileState: StateFlow<UiLoadState<MeResponseDto>> = _accountProfileState.asStateFlow()

    private val _accountActionMessage = MutableStateFlow<String?>(null)
    val accountActionMessage: StateFlow<String?> = _accountActionMessage.asStateFlow()
    private val _cacheStats = MutableStateFlow(
        OfflineCacheStats(
            syncVersion = 6L,
            cachedPhoneCount = OfflineSeedData.getInitialTopScammers().size,
            emergencyContactsCount = OfflineSeedData.getInitialEmergencyContacts().size
        )
    )
    val cacheStats: StateFlow<OfflineCacheStats> = _cacheStats.asStateFlow()

    private val _syncStatusMessage = MutableStateFlow("Database perlindungan nomor siap digunakan tanpa internet.")
    val syncStatusMessage: StateFlow<String> = _syncStatusMessage.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    init {
        refreshCacheStats()
        loadOfficialChannels()
        viewModelScope.launch {
            sessionRevision.drop(1).collect { clearPrivateUi() }
        }
    }

    private fun clearPrivateUi() {
        disputeLookupJob?.cancel()
        _reportSubmissionState.value = UiLoadState.Idle
        clearReportEvidence()
        _disputeSubmissionState.value = UiLoadState.Idle
        _disputeLookupState.value = UiLoadState.Idle
        _activeOverlayPreview.value = null
        _lastReportedPhoneForCopy.value = ""
    }

    fun toggleDarkMode() = setDarkMode(!isDarkMode.value)

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { preferences.setDarkMode(enabled) }
    }

    fun loginWithGoogle(idToken: String) {
        if (_accountProfileState.value == UiLoadState.Loading) return
        _accountActionMessage.value = "Menghubungkan akun..."
        _accountProfileState.value = UiLoadState.Loading
        viewModelScope.launch {
            repository.authenticateGoogle(idToken).fold(
                onSuccess = { _accountActionMessage.value = "Berhasil masuk akun."; refreshAccountProfile() },
                onFailure = {
                    _accountActionMessage.value = it.message ?: "Gagal masuk akun."
                    _accountProfileState.value = UiLoadState.Error(_accountActionMessage.value.orEmpty())
                }
            )
        }
    }

    fun logout() {
        clearPrivateUi()
        _accountProfileState.value = UiLoadState.Idle
        viewModelScope.launch {
            repository.logout()
            _accountActionMessage.value = "Anda telah keluar."
        }
    }

    fun addToWhitelist(phone: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching { preferences.addPersonalWhitelist(phone) }.fold(
                onSuccess = {
                    _accountActionMessage.value = "Nomor ditambahkan ke pengecualian pribadi."
                    onSuccess()
                },
                onFailure = { _accountActionMessage.value = it.message }
            )
        }
    }

    fun removeFromWhitelist(phone: String) {
        viewModelScope.launch {
            runCatching { preferences.removePersonalWhitelist(phone) }.fold(
                onSuccess = { _accountActionMessage.value = "Nomor dihapus dari pengecualian pribadi." },
                onFailure = { _accountActionMessage.value = it.message }
            )
        }
    }

    fun addPersonalWhitelist(phone: String) = addToWhitelist(phone)
    fun removePersonalWhitelist(phone: String) = removeFromWhitelist(phone)

    fun clearCache() {
        viewModelScope.launch {
            repository.clearLocalCache()
            _lookupState.value = UiLoadState.Idle
            _activeOverlayPreview.value = null
            refreshCacheStats()
            _accountActionMessage.value = "Cache nomor lokal telah dibersihkan."
        }
    }

    fun checkBackendHealth() {
        _backendHealthState.value = UiLoadState.Loading
        viewModelScope.launch {
            repository.checkBackendHealth().fold(
                onSuccess = { _backendHealthState.value = UiLoadState.Success(it) },
                onFailure = { _backendHealthState.value = UiLoadState.Error(it.message ?: "Backend tidak terhubung.") }
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun performPhoneLookup(rawPhone: String = _searchQuery.value) {
        val cleaned = rawPhone.trim()
        lookupJob?.cancel()
        if (cleaned.isEmpty()) {
            _lookupState.value = UiLoadState.Error("Masukkan nomor telepon terlebih dahulu (contoh: 081299887766).")
            return
        }
        _searchQuery.value = cleaned
        _activeOverlayPreview.value = null
        _lookupState.value = UiLoadState.Loading

        lookupJob = viewModelScope.launch {
            val result = repository.lookupPhoneFull(cleaned)
            if (result != null) {
                _lookupState.value = UiLoadState.Success(result)
            } else {
                _lookupState.value = UiLoadState.Error("Format nomor telepon tidak valid.")
            }
        }
    }

    fun triggerOverlayPreview(lookupResult: FullPhoneLookupResult) {
        _activeOverlayPreview.value = lookupResult
    }

    fun simulateOverlayByLevel(level: String) {
        if (level.equals("COMMUNITY", ignoreCase = true)) {
            val now = System.currentTimeMillis()
            val sampleTag = CachedPhoneTag(
                phoneE164 = "+6281234567890",
                carrier = "Telkomsel (Simpati/Halo)",
                reputationLevel = "CLEAN",
                spamScore = 0.0,
                isDanger = false,
                primaryCategory = "",
                primaryCategoryLabel = "Identitas Komunitas",
                topCommunityLabel = "Budi Santoso (Rekan Kerja)",
                tagsSummary = "Budi Rekan Kerja (4), Pak Budi Kantor (1)",
                uniqueReporters = 0,
                syncVersion = 0L,
                source = "FIXTURE",
                fetchedAtEpochMs = now,
                expiresAtEpochMs = now + PhoneNormalizer.CACHE_DISPLAY_TTL_MS,
                contactTagCount = 5
            )
            _activeOverlayPreview.value = CallTagRepository.resolveLookupResult(
                e164 = sampleTag.phoneE164,
                availability = LookupAvailability.AVAILABLE,
                entity = sampleTag,
                lookupLatencyMs = 3.1
            )
            return
        }
        val sampleTag = when (level.uppercase()) {
            "DANGER_SCAM" -> OfflineSeedData.getInitialTopScammers().first { it.reputationLevel == "DANGER_SCAM" }
            "SPAM" -> OfflineSeedData.getInitialTopScammers().first { it.reputationLevel == "SPAM" }
            else -> OfflineSeedData.getInitialTopScammers().first { it.reputationLevel == "SUSPICIOUS" }
        }.copy(source = "FIXTURE")
        _activeOverlayPreview.value = CallTagRepository.resolveLookupResult(
            e164 = sampleTag.phoneE164,
            availability = LookupAvailability.AVAILABLE,
            entity = sampleTag,
            categoryBreakdown = OfflineSeedData.getOfflineBreakdownForPhone(sampleTag),
            recentReports = OfflineSeedData.getOfflineCommentsForPhone(sampleTag),
            lookupLatencyMs = 4.2
        )
    }

    fun dismissOverlayPreview() {
        _activeOverlayPreview.value = null
    }

    fun setEmergencyFilter(
        province: String = _selectedProvince.value,
        city: String = _selectedCity.value,
        agencyType: String = _selectedAgencyType.value
    ) {
        _selectedProvince.value = province
        _selectedCity.value = city
        _selectedAgencyType.value = agencyType
    }

    fun submitCommunityReport(
        phone: String,
        categoryCode: String,
        customTag: String,
        comment: String,
        callType: String
    ) {
        if (_reportSubmissionState.value == UiLoadState.Loading || _reportEvidenceDraft.value.isLoadingImage) return
        if (!isLoggedIn.value) {
            _reportSubmissionState.value = UiLoadState.Error("Masuk akun untuk mengirim #Tag laporan.")
            return
        }
        if (phone.isBlank()) {
            _reportSubmissionState.value = UiLoadState.Error("Nomor telepon wajib diisi.")
            return
        }
        val effectiveTag = customTag.trim().ifBlank {
            PhoneNormalizer.getCategoryDisplayLabel(categoryCode)
        }
        val evidence = _reportEvidenceDraft.value.takeUnless { categoryCode == ScamCategories.INFO_TAG }
        _reportSubmissionState.value = UiLoadState.Loading

        val session = uiSessionKey()
        viewModelScope.launch {
            val result = repository.submitSpamReport(
                phone = phone,
                categoryCode = categoryCode,
                tagName = effectiveTag,
                comment = comment.trim(),
                callType = callType,
                occurredOn = evidence?.occurredOn,
                evidenceJpeg = evidence?.image?.jpeg
            )
            if (session != uiSessionKey()) return@launch
            result.fold(
                onSuccess = { resp ->
                    clearReportEvidence()
                    if (categoryCode != ScamCategories.INFO_TAG) {
                        _lastReportedPhoneForCopy.value = resp.phoneTag.phoneE164
                    }
                    _reportSubmissionState.value = UiLoadState.Success(resp)
                    refreshCacheStats()
                    performPhoneLookup(resp.phoneTag.phoneE164)
                },
                onFailure = { err ->
                    _reportSubmissionState.value = UiLoadState.Error(
                        err.message ?: "Gagal mengirim laporan"
                    )
                }
            )
        }
    }

    fun resetReportState() {
        _reportSubmissionState.value = UiLoadState.Idle
        clearReportEvidence()
    }

    internal fun selectReportEvidence(resolver: ContentResolver, uri: Uri) {
        if (!isLoggedIn.value || _reportSubmissionState.value == UiLoadState.Loading) return
        reportImageJob?.cancel()
        _reportEvidenceDraft.value = _reportEvidenceDraft.value.copy(isLoadingImage = true, imageError = null)
        reportImageJob = viewModelScope.launch {
            try {
                val image = withContext(Dispatchers.IO) { prepareReportEvidence(resolver, uri) }
                _reportEvidenceDraft.value = _reportEvidenceDraft.value.copy(image = image, isLoadingImage = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ReportEvidenceImageException) {
                _reportEvidenceDraft.value = _reportEvidenceDraft.value.copy(
                    isLoadingImage = false,
                    imageError = e.message ?: "Pilih gambar lain dengan ukuran lebih kecil."
                )
            } catch (_: Exception) {
                _reportEvidenceDraft.value = _reportEvidenceDraft.value.copy(
                    isLoadingImage = false,
                    imageError = "Gambar tidak bisa digunakan. Pilih gambar lain."
                )
            }
        }
    }

    internal fun setReportOccurredOn(occurredOn: LocalDate?) {
        if (!isLoggedIn.value || _reportSubmissionState.value == UiLoadState.Loading) return
        _reportEvidenceDraft.value = _reportEvidenceDraft.value.copy(occurredOn = occurredOn)
    }

    internal fun removeReportEvidenceImage() {
        reportImageJob?.cancel()
        _reportEvidenceDraft.value = _reportEvidenceDraft.value.copy(image = null, isLoadingImage = false, imageError = null)
    }

    internal fun clearReportEvidence() {
        reportImageJob?.cancel()
        _reportEvidenceDraft.value = ReportEvidenceDraft()
    }

    fun submitNumberDispute(
        phone: String,
        ownerName: String,
        reason: String,
        contactRef: String
    ) {
        if (_disputeSubmissionState.value is UiLoadState.Loading) return
        if (phone.isBlank() || ownerName.isBlank() || reason.isBlank()) {
            _disputeSubmissionState.value = UiLoadState.Error(
                "Nomor telepon, nama pemilik, dan alasan sanggahan wajib diisi lengkap."
            )
            return
        }
        _disputeSubmissionState.value = UiLoadState.Loading

        val session = uiSessionKey()
        viewModelScope.launch {
            val result = repository.submitDispute(
                phone = phone,
                ownerName = ownerName,
                reason = reason,
                contactRef = contactRef
            )
            if (session != uiSessionKey()) return@launch
            result.fold(
                onSuccess = { resp ->
                    _disputeSubmissionState.value = UiLoadState.Success(resp)
                },
                onFailure = { err ->
                    _disputeSubmissionState.value = UiLoadState.Error(
                        err.message ?: "Gagal mengajukan sanggahan"
                    )
                }
            )
        }
    }

    fun resetDisputeState() {
        _disputeSubmissionState.value = UiLoadState.Idle
    }

    fun retryPendingReport(localId: Long) {
        viewModelScope.launch {
            repository.retryPendingReport(localId)
            refreshCacheStats()
        }
    }

    fun deletePendingReport(localId: Long) {
        viewModelScope.launch {
            repository.deletePendingReport(localId)
        }
    }

    fun checkDisputeStatus(disputeId: String, trackingToken: String = "") {
        disputeLookupJob?.cancel()
        if (disputeId.isBlank()) {
            _disputeLookupState.value = UiLoadState.Error("Masukkan ID sanggahan terlebih dahulu.")
            return
        }
        _disputeLookupState.value = UiLoadState.Loading
        val session = uiSessionKey()
        disputeLookupJob = viewModelScope.launch {
            val result = repository.checkDisputeStatus(disputeId, trackingToken)
            if (session != uiSessionKey()) return@launch
            result.fold(
                onSuccess = { dto -> _disputeLookupState.value = UiLoadState.Success(dto) },
                onFailure = { err ->
                    _disputeLookupState.value = UiLoadState.Error(
                        err.message ?: "Gagal memeriksa status sanggahan"
                    )
                }
            )
        }
    }

    fun refreshAccountProfile(showConfirmation: Boolean = false) {
        if (!isLoggedIn.value) {
            _accountProfileState.value = UiLoadState.Idle
            return
        }
        _accountProfileState.value = UiLoadState.Loading
        _accountActionMessage.value = null
        viewModelScope.launch {
            repository.fetchAccountProfile().fold(
                onSuccess = { me ->
                    if (isLoggedIn.value) {
                        _accountProfileState.value = UiLoadState.Success(me)
                        if (showConfirmation) _accountActionMessage.value = "Profil dan kuota dimuat ulang dari server."
                    }
                },
                onFailure = { err ->
                    if (!isLoggedIn.value) return@fold
                    _accountProfileState.value = UiLoadState.Error(
                        err.message ?: "Tidak dapat memuat profil akun saat ini"
                    )
                }
            )
        }
    }

    fun requestAccountDeletion() {
        _accountActionMessage.value = "Mengirim permintaan penghapusan data akun..."
        viewModelScope.launch {
            repository.requestAccountDeletion().fold(
                onSuccess = { msg ->
                    _accountActionMessage.value = msg
                    _accountProfileState.value = UiLoadState.Idle
                },
                onFailure = { err ->
                    _accountActionMessage.value = err.message ?: "Permintaan penghapusan gagal"
                }
            )
        }
    }

    fun setAutoBlockScammer(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoBlockScammer(enabled)
        }
    }

    fun setShowHeadsUpAlert(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setShowHeadsUpAlert(enabled)
        }
    }

    fun runOfflineDeltaSync() {
        if (_isSyncing.value) return
        _isSyncing.value = true
        _syncStatusMessage.value = "Memperbarui database nomor penipu terbaru..."

        viewModelScope.launch {
            val res = repository.syncTopScammersToLocalCache()
            repository.syncEmergencyDirectory()
            val stats = repository.getLocalCacheStats()
            _cacheStats.value = stats
            _isSyncing.value = false

            res.fold(
                onSuccess = {
                    _syncStatusMessage.value =
                        "Database perlindungan berhasil diperbarui (versi ${stats.syncVersion})."
                },
                onFailure = {
                    _syncStatusMessage.value =
                        "Menggunakan database perlindungan lokal di HP (versi ${stats.syncVersion})."
                }
            )
        }
    }

    private fun refreshCacheStats() {
        viewModelScope.launch {
            _cacheStats.value = repository.getLocalCacheStats()
        }
    }

    fun refreshEmergencyDirectory() {
        viewModelScope.launch {
            repository.syncEmergencyDirectory()
            repository.refreshVerifiedNumbersCache()
        }
    }

    fun setContactSyncConsent(accepted: Boolean) {
        viewModelScope.launch { preferences.setContactSyncConsentAccepted(accepted) }
    }

    fun completeOnboarding(version: Int = 1) {
        viewModelScope.launch { preferences.setOnboardingCompletedVersion(version) }
    }

    fun syncDeviceContacts() {
        val mgr = contactSyncManager ?: return
        if (_isContactSyncing.value) return
        _isContactSyncing.value = true
        _contactSyncResult.value = UiLoadState.Loading
        _contactSyncProgress.value = null
        viewModelScope.launch {
            val res = mgr.syncDeviceContacts { progress ->
                _contactSyncProgress.value = progress
            }
            _isContactSyncing.value = false
            res.fold(
                onSuccess = { summary ->
                    _contactSyncResult.value = UiLoadState.Success(summary)
                    _accountActionMessage.value = "${summary.totalContributed} tag kontak berhasil disinkronkan."
                },
                onFailure = { err ->
                    val msg = err.message ?: "Sinkronisasi kontak gagal."
                    _contactSyncResult.value = UiLoadState.Error(msg)
                    _accountActionMessage.value = msg
                }
            )
        }
    }

    fun setContactSyncAutoEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setContactSyncAutoEnabled(enabled)
            if (enabled) syncDeviceContacts()
        }
    }

    fun revokeAndDeleteSyncedContacts() {
        val mgr = contactSyncManager ?: return
        viewModelScope.launch {
            mgr.revokeAndDeleteSyncedContacts().fold(
                onSuccess = { deleted ->
                    _contactSyncResult.value = UiLoadState.Idle
                    _accountActionMessage.value = "Sinkronisasi dimatikan dan $deleted tag kontribusi Anda telah dihapus."
                },
                onFailure = { err ->
                    _accountActionMessage.value = err.message ?: "Gagal menghapus kontribusi tag kontak."
                }
            )
        }
    }

    fun setUnknownCallMode(mode: String) {
        viewModelScope.launch { preferences.setUnknownCallMode(mode) }
    }

    fun setRepeatCallerBypass(enabled: Boolean) {
        viewModelScope.launch { preferences.setRepeatCallerBypass(enabled) }
    }

    fun setCourierTagBypass(enabled: Boolean) {
        viewModelScope.launch { preferences.setCourierTagBypass(enabled) }
    }

    fun setFocusModeDurationMinutes(minutes: Int?) {
        viewModelScope.launch {
            val until = when {
                minutes == null -> 0L
                minutes < 0 -> Long.MAX_VALUE
                else -> System.currentTimeMillis() + minutes * 60_000L
            }
            preferences.setFocusModeUntilEpochMs(until)
        }
    }

    fun resetFeedbackSubmissionState() {
        _feedbackSubmissionState.value = UiLoadState.Idle
    }

    fun submitUserFeedback(request: FeedbackRequestDto) {
        viewModelScope.launch {
            _feedbackSubmissionState.value = UiLoadState.Loading
            repository.submitUserFeedback(request).fold(
                onSuccess = { response ->
                    _feedbackSubmissionState.value = UiLoadState.Success(response)
                },
                onFailure = { error ->
                    _feedbackSubmissionState.value = UiLoadState.Error(
                        error.message ?: "Gagal mengirim masukan. Silakan coba lagi."
                    )
                }
            )
        }
    }

    private fun loadOfficialChannels() {
        viewModelScope.launch {
            _officialChannels.value = repository.getOfficialChannels()
            repository.refreshVerifiedNumbersCache()
        }
    }

    fun checkForAppUpdate(manual: Boolean = false) {
        if (!manual && hasRunStartupUpdateCheck) return
        if (!manual) {
            hasRunStartupUpdateCheck = true
        } else {
            _updateCheckStatus.value = UpdateCheckStatus.Checking
        }

        viewModelScope.launch {
            val currentVersion = BuildConfig.VERSION_NAME
            AppUpdateChecker.fetchLatestUpdate(currentVersion).fold(
                onSuccess = { info ->
                    if (info == null) {
                        _updateCheckStatus.value = UpdateCheckStatus.UpToDate(
                            AppUpdatePolicy.normalizeVersion(currentVersion).ifEmpty { currentVersion }
                        )
                    } else {
                        _updateCheckStatus.value = UpdateCheckStatus.Available(info)
                        if (manual) {
                            _pendingUpdateDialog.value = info
                        } else {
                            val ignored = preferences.ignoredUpdateVersionFlow.first()
                            val snoozedUntil = preferences.updateSnoozedUntilMsFlow.first()
                            if (AppUpdatePolicy.shouldShowAutoPrompt(
                                    latestVersion = info.latestVersion,
                                    currentVersion = currentVersion,
                                    ignoredVersion = ignored,
                                    snoozedUntilMs = snoozedUntil,
                                    nowMs = System.currentTimeMillis()
                                )
                            ) {
                                _pendingUpdateDialog.value = info
                            }
                        }
                    }
                },
                onFailure = { error ->
                    if (manual) {
                        _updateCheckStatus.value = UpdateCheckStatus.Error(
                            error.message ?: "Gagal memeriksa pembaruan. Pastikan koneksi internet aktif."
                        )
                    }
                }
            )
        }
    }

    fun dismissUpdateDialog(dontRemindForThisVersion: Boolean) {
        val current = _pendingUpdateDialog.value
        _pendingUpdateDialog.value = null
        viewModelScope.launch {
            if (dontRemindForThisVersion && current != null) {
                preferences.ignoreUpdateVersion(current.latestVersion)
            } else {
                preferences.snoozeUpdatePromptUntil(
                    System.currentTimeMillis() + AppUpdatePolicy.REMIND_LATER_COOLDOWN_MS
                )
            }
        }
    }

    companion object {
        fun provideFactory(
            repository: CallTagRepository,
            preferences: CallTagPreferences,
            contactSyncManager: ContactSyncManager? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CallTagMainViewModel(repository, preferences, contactSyncManager) as T
            }
        }
    }
}
