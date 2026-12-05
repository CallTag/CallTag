package id.calltag.app

import android.app.Application
import id.calltag.app.data.local.CallTagDatabase
import id.calltag.app.data.local.ReportEvidenceStore
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.data.remote.NetworkModule
import id.calltag.app.data.repository.CallTagRepository
import id.calltag.app.data.repository.ContactSyncManager
import id.calltag.app.service.CallerIdNotifier
import id.calltag.app.work.ContactSyncWorker
import id.calltag.app.work.PendingReportWorker
import id.calltag.app.work.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CallTagApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: CallTagDatabase by lazy {
        CallTagDatabase.getInstance(this)
    }

    val preferences: CallTagPreferences by lazy {
        CallTagPreferences(this)
    }

    val repository: CallTagRepository by lazy {
        NetworkModule.init(preferences)
        CallTagRepository(
            phoneTagDao = database.phoneTagDao(),
            emergencyContactDao = database.emergencyContactDao(),
            callScreeningLogDao = database.callScreeningLogDao(),
            apiService = NetworkModule.apiService,
            fastScreeningApiService = NetworkModule.fastScreeningApiService,
            preferences = preferences,
            pendingReportDao = database.pendingReportDao(),
            pendingDisputeDao = database.pendingDisputeDao(),
            syncStateDao = database.syncStateDao(),
            reportEvidenceStore = ReportEvidenceStore(this),
            schedulePendingReports = { PendingReportWorker.enqueue(this) },
            verifiedNumberDao = database.verifiedNumberDao(),
            cancelContactSync = { ContactSyncWorker.cancel(this) }
        )
    }

    val contactSyncManager: ContactSyncManager by lazy {
        ContactSyncManager(
            context = this,
            repository = repository,
            preferences = preferences,
            schedulePeriodicSync = { ContactSyncWorker.schedulePeriodic(this) },
            cancelPeriodicSync = { ContactSyncWorker.cancel(this) }
        )
    }

    override fun onCreate() {
        super.onCreate()
        NetworkModule.init(preferences)
        // Inisialisasi database (memicu offline seed awal) & notification channel
        database
        applicationScope.launch {
            runCatching { repository.cleanUpReportEvidence() }
            runCatching { repository.refreshVerifiedNumbersCache() }
        }
        CallerIdNotifier.ensureNotificationChannel(this)
        SyncWorker.schedulePeriodic(this)
        PendingReportWorker.enqueue(this)
        if (preferences.isLoggedInSync() && preferences.contactSyncAutoEnabledSync()) {
            ContactSyncWorker.schedulePeriodic(this)
        }
    }
}
