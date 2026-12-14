package id.calltag.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.datastore.preferences.core.stringSetPreferencesKey
import id.calltag.app.util.AppUpdatePolicy
import id.calltag.app.util.PhoneNormalizer
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "calltag_settings")

/**
 * Mengelola pengaturan pengguna & kredensial perangkat:
 * - auto_block_scammer: Default OFF (opt-in) sesuai T-302 / OD-01.
 * - show_heads_up_alert: Notifikasi & overlay Caller ID saat panggilan berdering.
 * - auth_token / refresh_token / install_id: Sesi perangkat tanpa nomor telepon (OD-02 / T-305),
 *   disinkronkan dengan SharedPreferences privat agar OkHttp Interceptor dapat membaca secara sinkron.
 */
class CallTagPreferences(private val context: Context) {

    private val authPrefs by lazy {
        context.applicationContext.getSharedPreferences("calltag_secure_auth", Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedAccessToken: String? = null

    @Volatile
    private var cachedRefreshToken: String? = null

    @Volatile
    private var cachedInstallId: String? = null

    private val _sessionRevision = MutableStateFlow(0)
    val sessionRevision = _sessionRevision.asStateFlow()
    private val _isLoggedIn = MutableStateFlow(isLoggedInSync())
    val isLoggedInFlow = _isLoggedIn.asStateFlow()
    private val _displayName = MutableStateFlow(if (isLoggedInSync()) authPrefs.getString("display_name", "").orEmpty() else "")
    val sessionDisplayNameFlow = _displayName.asStateFlow()

    fun isLoggedInSync(): Boolean = SessionAccessPolicy.isLoggedIn(
        authPrefs.getBoolean("google_login", false), authPrefs.getString(PREF_ACCESS_TOKEN, "").orEmpty()
    )

    fun sessionIdSync(): String = if (isLoggedInSync()) authPrefs.getString("session_id", "").orEmpty() else ""

    fun reportOwnerSync(localId: Long): String = authPrefs.getString("report_owner_$localId", "").orEmpty()

    fun ownReport(localId: Long, sessionId: String) {
        authPrefs.edit().putString("report_owner_$localId", sessionId).commit()
    }

    suspend fun startExplicitSession(access: String, refresh: String, displayName: String, installId: String, userId: String) {
        synchronized(this) {
            authPrefs.edit().putBoolean("google_login", true)
                .putString("session_id", userId.ifBlank { UUID.randomUUID().toString() })
                .putString("session_generation", UUID.randomUUID().toString())
                .putString("display_name", displayName)
                .putString(PREF_ACCESS_TOKEN, access)
                .putString(PREF_REFRESH_TOKEN, refresh).commit()
            cachedAccessToken = access
            cachedRefreshToken = refresh
        }
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTH_TOKEN] = access
            prefs[KEY_REFRESH_TOKEN] = refresh
            prefs[KEY_INSTALL_ID] = installId
        }
        _displayName.value = displayName
        _isLoggedIn.value = true
        _sessionRevision.value++
    }

    val darkModeFlow: Flow<Boolean> = context.dataStore.data.map { it[KEY_DARK_MODE] ?: false }
    suspend fun setDarkMode(enabled: Boolean) { context.dataStore.edit { it[KEY_DARK_MODE] = enabled } }

    private fun whitelistKey(): Preferences.Key<Set<String>> {
        val scope = sessionIdSync().ifBlank { "local_device" }
        return stringSetPreferencesKey("personal_whitelist_$scope")
    }

    val personalWhitelistFlow: Flow<Set<String>> = combine(sessionRevision, context.dataStore.data) { _, prefs ->
        prefs[whitelistKey()] ?: emptySet()
    }

    suspend fun addPersonalWhitelist(rawPhone: String) {
        val phone = PhoneNormalizer.normalizeToE164(rawPhone)
        require(phone.length >= 8) { "Nomor telepon tidak valid." }
        val key = whitelistKey()
        val wasLoggedIn = isLoggedInSync()
        val generation = sessionGenerationSync()
        context.dataStore.edit {
            if (wasLoggedIn) {
                check(isLoggedInSync() && generation == sessionGenerationSync()) { "Sesi berubah. Silakan coba kembali." }
            }
            it[key] = (it[key] ?: emptySet()) + phone
        }
    }

    suspend fun removePersonalWhitelist(rawPhone: String) {
        val phone = PhoneNormalizer.normalizeToE164(rawPhone)
        val key = whitelistKey()
        val wasLoggedIn = isLoggedInSync()
        val generation = sessionGenerationSync()
        context.dataStore.edit {
            if (wasLoggedIn) {
                check(isLoggedInSync() && generation == sessionGenerationSync()) { "Sesi berubah. Silakan coba kembali." }
            }
            it[key] = (it[key] ?: emptySet()) - phone
        }
    }

    suspend fun isPersonallyWhitelisted(phone: String): Boolean =
        PhoneNormalizer.normalizeToE164(phone) in personalWhitelistFlow.first()

    companion object {
        private val KEY_DARK_MODE = booleanPreferencesKey("dark_mode")
        private val KEY_AUTO_BLOCK_SCAMMER = booleanPreferencesKey("auto_block_scammer")
        private val KEY_SHOW_HEADS_UP_ALERT = booleanPreferencesKey("show_heads_up_alert")
        private val KEY_AUTH_TOKEN = stringPreferencesKey("auth_token")
        private val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        private val KEY_INSTALL_ID = stringPreferencesKey("install_id")
        private val KEY_SELECTED_CITY = stringPreferencesKey("selected_city")

        private val KEY_ONBOARDING_VERSION = intPreferencesKey("onboarding_completed_version")
        private val KEY_CONTACT_SYNC_CONSENT = booleanPreferencesKey("contact_sync_consent_accepted")
        private val KEY_CONTACT_SYNC_AUTO = booleanPreferencesKey("contact_sync_auto_enabled")
        private val KEY_LAST_CONTACT_SYNC_AT = longPreferencesKey("last_contact_sync_at_ms")
        private val KEY_LAST_CONTACT_SYNC_COUNT = intPreferencesKey("last_contact_sync_count")
        private val KEY_UNKNOWN_CALL_MODE = stringPreferencesKey("unknown_call_mode")
        private val KEY_REPEAT_CALLER_BYPASS = booleanPreferencesKey("repeat_caller_bypass")
        private val KEY_COURIER_TAG_BYPASS = booleanPreferencesKey("courier_tag_bypass")
        private val KEY_FOCUS_MODE_UNTIL_MS = longPreferencesKey("focus_mode_until_epoch_ms")
        private val KEY_IGNORED_UPDATE_VERSION = stringPreferencesKey("ignored_update_version")
        private val KEY_UPDATE_SNOOZED_UNTIL_MS = longPreferencesKey("update_snoozed_until_epoch_ms")

        const val UNKNOWN_MODE_OFF = "OFF"
        const val UNKNOWN_MODE_SILENCE = "SILENCE_UNSAVED"
        const val UNKNOWN_MODE_BLOCK = "BLOCK_UNSAVED"

        private const val PREF_ACCESS_TOKEN = "access_token"
        private const val PREF_REFRESH_TOKEN = "refresh_token"
        private const val PREF_INSTALL_ID = "install_id"
        private const val PREF_CONTACT_SYNC_AUTO = "contact_sync_auto_sync"
    }

    val onboardingCompletedVersionFlow: Flow<Int> = context.dataStore.data.map { it[KEY_ONBOARDING_VERSION] ?: 0 }
    val contactSyncConsentAcceptedFlow: Flow<Boolean> = context.dataStore.data.map { it[KEY_CONTACT_SYNC_CONSENT] ?: false }
    val contactSyncAutoEnabledFlow: Flow<Boolean> = context.dataStore.data.map { it[KEY_CONTACT_SYNC_AUTO] ?: false }
    val lastContactSyncAtFlow: Flow<Long> = context.dataStore.data.map { it[KEY_LAST_CONTACT_SYNC_AT] ?: 0L }
    val lastContactSyncCountFlow: Flow<Int> = context.dataStore.data.map { it[KEY_LAST_CONTACT_SYNC_COUNT] ?: 0 }
    val unknownCallModeFlow: Flow<String> = context.dataStore.data.map { it[KEY_UNKNOWN_CALL_MODE] ?: UNKNOWN_MODE_OFF }
    val repeatCallerBypassFlow: Flow<Boolean> = context.dataStore.data.map { it[KEY_REPEAT_CALLER_BYPASS] ?: true }
    val courierTagBypassFlow: Flow<Boolean> = context.dataStore.data.map { it[KEY_COURIER_TAG_BYPASS] ?: true }
    val focusModeUntilEpochMsFlow: Flow<Long> = context.dataStore.data.map { it[KEY_FOCUS_MODE_UNTIL_MS] ?: 0L }
    val ignoredUpdateVersionFlow: Flow<String> = context.dataStore.data.map { it[KEY_IGNORED_UPDATE_VERSION] ?: "" }
    val updateSnoozedUntilMsFlow: Flow<Long> = context.dataStore.data.map { it[KEY_UPDATE_SNOOZED_UNTIL_MS] ?: 0L }

    fun contactSyncAutoEnabledSync(): Boolean = authPrefs.getBoolean(PREF_CONTACT_SYNC_AUTO, false)

    suspend fun setOnboardingCompletedVersion(version: Int) {
        context.dataStore.edit { it[KEY_ONBOARDING_VERSION] = version }
    }

    suspend fun setContactSyncConsentAccepted(accepted: Boolean) {
        context.dataStore.edit { it[KEY_CONTACT_SYNC_CONSENT] = accepted }
    }

    suspend fun setContactSyncAutoEnabled(enabled: Boolean) {
        authPrefs.edit().putBoolean(PREF_CONTACT_SYNC_AUTO, enabled).apply()
        context.dataStore.edit { it[KEY_CONTACT_SYNC_AUTO] = enabled }
    }

    suspend fun recordContactSyncResult(syncedAtMs: Long, totalContributed: Int, autoEnabled: Boolean) {
        authPrefs.edit().putBoolean(PREF_CONTACT_SYNC_AUTO, autoEnabled).apply()
        context.dataStore.edit {
            it[KEY_LAST_CONTACT_SYNC_AT] = syncedAtMs
            it[KEY_LAST_CONTACT_SYNC_COUNT] = totalContributed
            it[KEY_CONTACT_SYNC_AUTO] = autoEnabled
        }
    }

    suspend fun clearContactSyncMetadata() {
        authPrefs.edit().putBoolean(PREF_CONTACT_SYNC_AUTO, false).apply()
        context.dataStore.edit {
            it[KEY_CONTACT_SYNC_AUTO] = false
            it[KEY_LAST_CONTACT_SYNC_AT] = 0L
            it[KEY_LAST_CONTACT_SYNC_COUNT] = 0
        }
    }

    suspend fun setUnknownCallMode(mode: String) {
        val normalized = when (mode.uppercase()) {
            UNKNOWN_MODE_SILENCE -> UNKNOWN_MODE_SILENCE
            UNKNOWN_MODE_BLOCK -> UNKNOWN_MODE_BLOCK
            else -> UNKNOWN_MODE_OFF
        }
        context.dataStore.edit { it[KEY_UNKNOWN_CALL_MODE] = normalized }
    }

    suspend fun setRepeatCallerBypass(enabled: Boolean) {
        context.dataStore.edit { it[KEY_REPEAT_CALLER_BYPASS] = enabled }
    }

    suspend fun setCourierTagBypass(enabled: Boolean) {
        context.dataStore.edit { it[KEY_COURIER_TAG_BYPASS] = enabled }
    }

    suspend fun setFocusModeUntilEpochMs(untilEpochMs: Long) {
        context.dataStore.edit { it[KEY_FOCUS_MODE_UNTIL_MS] = untilEpochMs }
    }

    suspend fun ignoreUpdateVersion(version: String) {
        val normalized = AppUpdatePolicy.normalizeVersion(version)
        context.dataStore.edit { it[KEY_IGNORED_UPDATE_VERSION] = normalized }
    }

    suspend fun snoozeUpdatePromptUntil(untilEpochMs: Long) {
        context.dataStore.edit { it[KEY_UPDATE_SNOOZED_UNTIL_MS] = untilEpochMs }
    }

    val autoBlockScammerFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUTO_BLOCK_SCAMMER] ?: false
    }

    val showHeadsUpAlertFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_SHOW_HEADS_UP_ALERT] ?: true
    }

    val authTokenFlow: Flow<String> = context.dataStore.data.map {
        getAccessTokenSync()
    }

    val selectedCityFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_SELECTED_CITY] ?: "Kota Bandung"
    }

    suspend fun isAutoBlockScammerEnabled(): Boolean {
        return autoBlockScammerFlow.first()
    }

    suspend fun setAutoBlockScammer(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTO_BLOCK_SCAMMER] = enabled
        }
    }

    suspend fun setShowHeadsUpAlert(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SHOW_HEADS_UP_ALERT] = enabled
        }
    }

    fun getOrCreateInstallIdSync(): String {
        val current = cachedInstallId ?: authPrefs.getString(PREF_INSTALL_ID, null)
        if (!current.isNullOrBlank()) {
            cachedInstallId = current
            return current
        }
        val created = "and-" + UUID.randomUUID().toString()
        cachedInstallId = created
        authPrefs.edit().putString(PREF_INSTALL_ID, created).apply()
        return created
    }

    fun getAccessTokenSync(): String {
        if (!isLoggedInSync()) return ""
        val token = cachedAccessToken ?: authPrefs.getString(PREF_ACCESS_TOKEN, "") ?: ""
        cachedAccessToken = token
        return token
    }

    fun getRefreshTokenSync(): String {
        if (!isLoggedInSync()) return ""
        val token = cachedRefreshToken ?: authPrefs.getString(PREF_REFRESH_TOKEN, "") ?: ""
        cachedRefreshToken = token
        return token
    }

    fun sessionGenerationSync(): String = authPrefs.getString("session_generation", "").orEmpty()

    @Synchronized
    fun updateRefreshedTokensSync(generation: String, access: String, refresh: String): Boolean {
        if (!isLoggedInSync() || generation != sessionGenerationSync()) return false
        saveSessionTokensSync(access, refresh)
        return true
    }

    @Synchronized
    fun saveSessionTokensSync(accessToken: String, refreshToken: String) {
        cachedAccessToken = accessToken
        cachedRefreshToken = refreshToken
        authPrefs.edit()
            .putString(PREF_ACCESS_TOKEN, accessToken)
            .putString(PREF_REFRESH_TOKEN, refreshToken)
            .apply()
    }

    @Synchronized
    fun clearSessionSync() {
        cachedAccessToken = ""
        cachedRefreshToken = ""
        authPrefs.edit()
            .remove("explicit_login")
            .remove("google_login")
            .remove("session_id")
            .remove("session_generation")
            .remove("display_name")
            .remove(PREF_ACCESS_TOKEN)
            .remove(PREF_REFRESH_TOKEN)
            .commit()
        _isLoggedIn.value = false
        _displayName.value = ""
        _sessionRevision.value++
    }

    suspend fun saveSessionTokens(accessToken: String, refreshToken: String, installId: String = getOrCreateInstallIdSync()) {
        saveSessionTokensSync(accessToken, refreshToken)
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTH_TOKEN] = accessToken
            prefs[KEY_REFRESH_TOKEN] = refreshToken
            prefs[KEY_INSTALL_ID] = installId
        }
    }

    suspend fun clearSession() {
        clearSessionSync()
        context.dataStore.edit { prefs ->
            prefs.remove(KEY_AUTH_TOKEN)
            prefs.remove(KEY_REFRESH_TOKEN)
        }
    }

    suspend fun purgeAccountPreferences(sessionId: String, ownedReportIds: List<Long>) {
        if (ownedReportIds.isNotEmpty()) {
            authPrefs.edit().apply {
                ownedReportIds.forEach { remove("report_owner_$it") }
            }.commit()
        }
        clearContactSyncMetadata()
        context.dataStore.edit { prefs ->
            if (sessionId.isNotBlank()) {
                prefs.remove(stringSetPreferencesKey("personal_whitelist_$sessionId"))
            }
            prefs.remove(stringSetPreferencesKey("personal_whitelist_local_device"))
        }
    }

    suspend fun saveAuthToken(token: String) {
        cachedAccessToken = token
        authPrefs.edit().putString(PREF_ACCESS_TOKEN, token).apply()
        context.dataStore.edit { prefs ->
            prefs[KEY_AUTH_TOKEN] = token
        }
    }

    suspend fun getAuthToken(): String = getAccessTokenSync()

    suspend fun setSelectedCity(city: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SELECTED_CITY] = city
        }
    }
}
