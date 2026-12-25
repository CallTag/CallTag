package id.calltag.app.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import id.calltag.app.util.LocalContactChecker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.calltag.app.ui.components.CallTagIcons
import id.calltag.app.ui.components.SettingsGroupHeader
import id.calltag.app.ui.components.StatusPill
import id.calltag.app.ui.components.TonalIconBox
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.ClearCredentialException
import androidx.lifecycle.Lifecycle
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.launch
import androidx.lifecycle.LifecycleEventObserver
import id.calltag.app.BuildConfig
import id.calltag.app.data.remote.dto.FeedbackCategories
import id.calltag.app.data.remote.dto.FeedbackFeatures
import id.calltag.app.data.remote.dto.FeedbackRequestDto
import id.calltag.app.ui.theme.*
import id.calltag.app.ui.viewmodel.CallTagMainViewModel
import id.calltag.app.ui.viewmodel.UiLoadState
import id.calltag.app.ui.viewmodel.UpdateCheckStatus
import id.calltag.app.util.AppUpdatePolicy
import id.calltag.app.util.FeedbackDiagnostics
import id.calltag.app.util.RolePermissionManager
import id.calltag.app.util.shareCallTagInvite

private enum class AccountPage(val title: String) {
    Overview("Akun"),
    Profile("Profil"),
    ContactSync("Sinkronisasi Kontak"),
    Permissions("Izin perlindungan"),
    Exceptions("Daftar pengecualian"),
    Appearance("Tampilan & penyimpanan"),
    Help("Bantuan & masukan"),
    Guide("Panduan CallTag"),
    Feedback("Kirim masukan");

    val parent: AccountPage
        get() = when (this) {
            Guide, Feedback -> Help
            else -> Overview
        }
}

@Composable
fun AccountSettingsScreen(
    viewModel: CallTagMainViewModel,
    modifier: Modifier = Modifier,
    onOpenProtection: () -> Unit = {}
) {
    val colors = CallTagDesign.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val loggedIn by viewModel.isLoggedIn.collectAsState()
    val displayName by viewModel.sessionDisplayName.collectAsState()
    val dark by viewModel.isDarkMode.collectAsState()
    val profile by viewModel.accountProfileState.collectAsState()
    val message by viewModel.accountActionMessage.collectAsState()
    val health by viewModel.backendHealthState.collectAsState()
    val whitelist by viewModel.personalWhitelist.collectAsState(initial = emptySet())
    val contactSyncAuto by viewModel.contactSyncAutoEnabled.collectAsState()
    val lastSyncAt by viewModel.lastContactSyncAt.collectAsState()
    val lastSyncCount by viewModel.lastContactSyncCount.collectAsState()
    val isContactSyncing by viewModel.isContactSyncing.collectAsState()
    var page by rememberSaveable { mutableStateOf(AccountPage.Overview) }
    var showTutorialDialog by remember { mutableStateOf(false) }
    var confirmRevokeSync by remember { mutableStateOf(false) }
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val coroutineScope = rememberCoroutineScope()
    var choosingGoogleAccount by remember { mutableStateOf(false) }
    var googleError by rememberSaveable { mutableStateOf<String?>(null) }

    fun signInWithGoogle() {
        if (choosingGoogleAccount || profile is UiLoadState.Loading) return
        choosingGoogleAccount = true
        googleError = null
        coroutineScope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_CLIENT_ID).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val credential = credentialManager.getCredential(context, request).credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    viewModel.loginWithGoogle(GoogleIdTokenCredential.createFrom(credential.data).idToken)
                } else {
                    googleError = "Akun Google tidak dapat dibaca."
                }
            } catch (_: GetCredentialCancellationException) {
                // Pengguna membatalkan pemilihan akun.
            } catch (_: GetCredentialException) {
                googleError = "Tidak bisa membuka akun Google. Pastikan akun ditambahkan di pengaturan Android."
            } catch (_: GoogleIdTokenParsingException) {
                googleError = "Identitas Google tidak dapat dibaca. Coba masuk lagi."
            } finally {
                choosingGoogleAccount = false
            }
        }
    }
    var whitelistPhone by rememberSaveable { mutableStateOf("") }
    var deleteConfirmation by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf("Evaluasi Umum") }
    var feedbackCategory by rememberSaveable { mutableStateOf(FeedbackCategories.EVALUATION) }
    var feedbackRating by rememberSaveable { mutableIntStateOf(5) }
    var easeOfUseScore by rememberSaveable { mutableIntStateOf(0) }
    var tagUsefulnessScore by rememberSaveable { mutableIntStateOf(0) }
    var guardUsefulnessScore by rememberSaveable { mutableIntStateOf(0) }
    var favoriteFeatures by rememberSaveable { mutableStateOf(listOf<String>()) }
    var sendAnonymous by rememberSaveable { mutableStateOf(false) }
    var includeDeviceInfo by rememberSaveable { mutableStateOf(true) }
    var description by rememberSaveable { mutableStateOf("") }
    var copied by rememberSaveable { mutableStateOf(false) }
    val feedbackState by viewModel.feedbackSubmissionState.collectAsState()
    val updateCheckStatus by viewModel.updateCheckStatus.collectAsState()
    var role by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(false) }
    var contactsPerm by remember { mutableStateOf(false) }
    val contactsSyncPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        contactsPerm = granted
        if (granted) viewModel.syncDeviceContacts()
        else Toast.makeText(context, "Izin kontak dibutuhkan untuk menyinkronkan buku kontak.", Toast.LENGTH_SHORT).show()
    }
    BackHandler(enabled = page != AccountPage.Overview) { page = page.parent }
    LaunchedEffect(loggedIn, page) {
        if (page == AccountPage.Profile) {
            if (!loggedIn) page = AccountPage.Overview
            else if (profile is UiLoadState.Idle) viewModel.refreshAccountProfile()
        }
    }
    LaunchedEffect(loggedIn) {
        if (!loggedIn) {
            whitelistPhone = ""
            description = ""
            deleteConfirmation = false
            copied = false
        }
    }
    fun refreshPermissions() {
        role = RolePermissionManager.isCallScreeningRoleHeld(context)
        overlay = RolePermissionManager.canDrawOverlays(context)
        notifications = RolePermissionManager.areNotificationsEnabled(context)
        contactsPerm = LocalContactChecker.hasContactsPermission(context)
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshPermissions()
    }
    val onPermissionsPage by rememberUpdatedState(page == AccountPage.Permissions)
    LaunchedEffect(page) {
        if (page == AccountPage.Permissions) viewModel.checkBackendHealth()
    }
    LaunchedEffect(feedbackState) {
        when (val st = feedbackState) {
            is UiLoadState.Success -> {
                Toast.makeText(context, "Terima kasih! Feedback berhasil terkirim.", Toast.LENGTH_SHORT).show()
            }
            is UiLoadState.Error -> {
                Toast.makeText(context, st.message, Toast.LENGTH_LONG).show()
            }
            else -> Unit
        }
    }
    DisposableEffect(lifecycleOwner) {
        refreshPermissions()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
                if (onPermissionsPage) viewModel.checkBackendHealth()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun openSettings(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(RolePermissionManager.createAppSettingsIntent(context)) }
                .onFailure { Toast.makeText(context, "Pengaturan tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show() }
        }
    }
    key(page) {
        LazyColumn(
            modifier = modifier.fillMaxSize().background(colors.backgroundPrimary),
            contentPadding = PaddingValues(CallTagSpacing.md),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
        ) {
            item { SettingsHeading(page.title, if (page == AccountPage.Overview) null else ({ page = page.parent })) }
            when (page) {
                AccountPage.Overview -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(CallTagRadius.lg),
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.borderSubtle)
                        ) {
                            if (loggedIn) {
                                val resolvedName = displayName.ifBlank { "Akun aktif" }
                                val initials = CallTagDesign.callerInitials(resolvedName, "CLEAN")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(CallTagSpacing.md),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(colors.brandSolid),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = initials,
                                            color = colors.onBrand,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = resolvedName,
                                            color = colors.textPrimary,
                                            fontSize = CallTagType.title,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        StatusPill(
                                            text = "Terhubung Google",
                                            fg = colors.brandPrimary,
                                            bg = colors.brandContainer,
                                            icon = CallTagIcons.Check
                                        )
                                    }
                                    Surface(
                                        onClick = { page = AccountPage.Profile },
                                        shape = RoundedCornerShape(CallTagRadius.pill),
                                        color = colors.surfaceCard,
                                        border = BorderStroke(1.dp, colors.borderStrong)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text("Profil", color = colors.textPrimary, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
                                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.padding(CallTagSpacing.md),
                                    verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                                ) {
                                    Text("Belum masuk", color = colors.textPrimary, fontSize = CallTagType.title, fontWeight = FontWeight.Bold)
                                    AccountBody("Masuk untuk mengirim #Tag dan mengelola pengecualian.")
                                    AccountButton(
                                        text = if (profile is UiLoadState.Loading) "Sedang masuk…" else "Masuk dengan Google",
                                        enabled = !choosingGoogleAccount && profile !is UiLoadState.Loading,
                                        onClick = ::signInWithGoogle
                                    )
                                    (googleError ?: (profile as? UiLoadState.Error)?.message)?.let { AccountBody(it) }
                                    message?.takeIf { profile !is UiLoadState.Error }?.let { AccountBody(it) }
                                }
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                            SettingsGroupHeader("Perlindungan & Data")
                            SettingsMenu {
                                SettingsMenuRow(
                                    title = AccountPage.ContactSync.title,
                                    summary = if (contactSyncAuto) "$lastSyncCount tag aktif · Sinkron otomatis harian" else null,
                                    leadingIcon = CallTagIcons.Users,
                                    badgeText = if (contactSyncAuto) "Aktif" else "Nonaktif",
                                    badgeFg = if (contactSyncAuto) colors.brandPrimary else colors.textSecondary,
                                    badgeBg = if (contactSyncAuto) colors.brandContainer else colors.surfaceSubtle,
                                    onClick = { page = AccountPage.ContactSync }
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                                SettingsMenuRow(
                                    title = AccountPage.Permissions.title,
                                    leadingIcon = CallTagIcons.Shield,
                                    badgeText = if (role) "Caller ID aktif" else "Belum aktif",
                                    badgeFg = if (role) colors.brandPrimary else colors.suspiciousAmber,
                                    badgeBg = if (role) colors.brandContainer else colors.suspiciousAmberContainer,
                                    onClick = { page = AccountPage.Permissions }
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                                SettingsMenuRow(
                                    title = AccountPage.Exceptions.title,
                                    leadingIcon = CallTagIcons.UserCheck,
                                    onClick = { page = AccountPage.Exceptions }
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                                SettingsMenuRow(
                                    title = AccountPage.Appearance.title,
                                    leadingIcon = CallTagIcons.Palette,
                                    onClick = { page = AccountPage.Appearance }
                                )
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                            SettingsGroupHeader("Bantuan & Komunitas")
                            SettingsMenu {
                                SettingsMenuRow(
                                    title = "Panduan Penggunaan (Tutorial Singkat)",
                                    leadingIcon = CallTagIcons.BookOpen,
                                    onClick = { showTutorialDialog = true }
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                                SettingsMenuRow(
                                    title = "Ajak Teman & Keluarga Pakai CallTag",
                                    summary = "Bagikan link unduh ke WhatsApp atau teman",
                                    leadingIcon = CallTagIcons.Share2,
                                    onClick = { shareCallTagInvite(context) }
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                                SettingsMenuRow(
                                    title = "Kirim Feedback & Evaluasi",
                                    summary = "Beri rating & masukan untuk laporan CallTag",
                                    leadingIcon = CallTagIcons.MessageCircle,
                                    onClick = {
                                        viewModel.resetFeedbackSubmissionState()
                                        page = AccountPage.Feedback
                                    }
                                )
                                HorizontalDivider(color = colors.borderSubtle)
                                SettingsMenuRow(
                                    title = AccountPage.Help.title,
                                    leadingIcon = CallTagIcons.Building,
                                    onClick = { page = AccountPage.Help }
                                )
                            }
                        }
                    }
                    item {
                        val installedVersion = AppUpdatePolicy.normalizeVersion(BuildConfig.VERSION_NAME)
                            .ifEmpty { BuildConfig.VERSION_NAME }
                        val updateSubtitle = when (val st = updateCheckStatus) {
                            UpdateCheckStatus.Checking -> "Memeriksa pembaruan…"
                            is UpdateCheckStatus.Available -> "Tersedia ${st.info.tagName} · Ketuk untuk unduh"
                            is UpdateCheckStatus.UpToDate -> "Sudah terbaru"
                            is UpdateCheckStatus.Error -> st.message
                            UpdateCheckStatus.Idle -> "Ketuk untuk memeriksa"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                            SettingsGroupHeader("Aplikasi")
                            SettingsMenu {
                                SettingsMenuRow(
                                    title = "Pembaruan Aplikasi",
                                    summary = updateSubtitle,
                                    leadingIcon = CallTagIcons.Download,
                                    badgeText = "v$installedVersion",
                                    badgeFg = colors.brandPrimary,
                                    badgeBg = colors.brandContainer,
                                    badgeMonospace = true,
                                    onClick = { viewModel.checkForAppUpdate(manual = true) }
                                )
                            }
                        }
                    }
                }
                AccountPage.ContactSync -> item {
                    AccountSection("Sinkronisasi Buku Kontak Komunitas") {
                        AccountBody("CallTag hanya membaca nomor telepon dan nama tampilan kontak atas persetujuan Anda untuk membantu komunitas mengenali penelepon asing. Foto, email, catatan, dan SMS tidak pernah dibaca.")
                        val lastLabel = if (lastSyncAt > 0L) {
                            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date(lastSyncAt))
                        } else {
                            "Belum pernah disinkronkan"
                        }
                        AccountBody("Status terakhir: $lastSyncCount tag tersimpan · $lastLabel")
                        if (!loggedIn) {
                            AccountBody("Masuk akun Google terlebih dahulu untuk menyinkronkan atau mencabut tag kontak.")
                            AccountButton("Masuk dengan Google", enabled = !choosingGoogleAccount && profile !is UiLoadState.Loading, onClick = ::signInWithGoogle)
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action)
                            ) {
                                Text("Sinkronisasi otomatis harian", color = colors.textPrimary, modifier = Modifier.weight(1f))
                                Switch(
                                    checked = contactSyncAuto,
                                    onCheckedChange = { enabled ->
                                        if (enabled && !contactsPerm) {
                                            contactsSyncPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                        }
                                        viewModel.setContactSyncAutoEnabled(enabled)
                                    }
                                )
                            }
                            AccountButton(
                                text = if (isContactSyncing) "Menyinkronkan…" else "Sinkronkan Sekarang",
                                enabled = !isContactSyncing
                            ) {
                                if (contactsPerm) viewModel.syncDeviceContacts()
                                else contactsSyncPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                            TextButton(
                                onClick = { confirmRevokeSync = true },
                                modifier = Modifier.heightIn(min = CallTagTouch.action)
                            ) {
                                Text("Matikan & Hapus Tag Kontak Saya", color = colors.dangerScam)
                            }
                        }
                        message?.let { AccountBody(it) }
                    }
                }
                AccountPage.Profile -> if (loggedIn) item {
                    AccountSection((profile as? UiLoadState.Success)?.data?.displayName.orEmpty().ifBlank { displayName.ifBlank { "Akun aktif" } }) {
                        when (val state = profile) {
                            UiLoadState.Loading -> AccountBody("Memuat profil…")
                            is UiLoadState.Error -> AccountBody(state.message)
                            is UiLoadState.Success -> {
                                state.data.email.takeIf { it.isNotBlank() }?.let { AccountBody(it) }
                                val quota = state.data.quotaRemaining
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(CallTagRadius.md),
                                    color = colors.surfaceSubtle,
                                    border = BorderStroke(1.dp, colors.borderSubtle)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(CallTagSpacing.sm),
                                        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
                                    ) {
                                        Text(
                                            text = "Sisa kuota pengiriman",
                                            color = colors.textPrimary,
                                            fontSize = CallTagType.label,
                                            fontWeight = FontWeight.Bold
                                        )
                                        QuotaRow("Laporan (5 menit terakhir)", quota.reports5mRemaining)
                                        QuotaRow("Laporan (24 jam terakhir)", quota.reports24hRemaining)
                                        QuotaRow("Sanggahan (24 jam terakhir)", quota.disputes24hRemaining)
                                    }
                                }
                            }
                            else -> AccountBody("Profil akun belum dimuat.")
                        }
                        AccountButton(
                            text = if (profile is UiLoadState.Loading) "Memuat profil…" else "Muat ulang profil",
                            outlined = true,
                            enabled = profile !is UiLoadState.Loading
                        ) { viewModel.refreshAccountProfile(showConfirmation = true) }
                        AccountButton("Keluar akun", outlined = true) {
                            viewModel.logout()
                            coroutineScope.launch {
                                try {
                                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                                } catch (_: ClearCredentialException) {
                                    // Sesi CallTag sudah ditutup meski penyedia kredensial gagal dibersihkan.
                                }
                            }
                        }
                        TextButton(onClick = { deleteConfirmation = true }, modifier = Modifier.heightIn(min = CallTagTouch.action)) {
                            Text("Hapus data akun", color = colors.dangerScam)
                        }
                        message?.let { AccountBody(it) }
                    }
                }
                AccountPage.Appearance -> item {
                    AccountSection("Preferensi perangkat") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action)) {
                            Text("Tema gelap", color = colors.textPrimary, modifier = Modifier.weight(1f))
                            Switch(
                                checked = dark,
                                onCheckedChange = viewModel::setDarkMode,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.onBrand,
                                    checkedTrackColor = colors.brandSolid,
                                    checkedBorderColor = colors.brandSolid,
                                    uncheckedThumbColor = colors.textSecondary,
                                    uncheckedTrackColor = colors.surfaceSubtle,
                                    uncheckedBorderColor = colors.borderStrong
                                )
                            )
                        }
                        AccountBody("Pilihan tema tersimpan di perangkat ini. Bersihkan cache pencarian tanpa menghapus data bawaan darurat.")
                        AccountButton("Bersihkan cache pencarian", outlined = true) { viewModel.clearCache() }
                        message?.let { AccountBody(it) }
                    }
                }
                AccountPage.Permissions -> item {
                    AccountSection("Izin Android") {
                        AccountBody("Pilih CallTag sebagai aplikasi Caller ID di Android. Izin popup dan notifikasi diatur terpisah.")
                        PermissionSetting("Caller ID / penyaring panggilan", role) {
                            val roleIntent = RolePermissionManager.createCallScreeningRoleIntent(context)
                            if (roleIntent != null) {
                                runCatching { roleLauncher.launch(roleIntent) }
                                    .onFailure { openSettings(RolePermissionManager.createDefaultAppsSettingsIntent()) }
                            } else {
                                openSettings(RolePermissionManager.createDefaultAppsSettingsIntent())
                            }
                        }
                        PermissionSetting("Popup di atas aplikasi lain", overlay) { openSettings(RolePermissionManager.createOverlayPermissionIntent(context)) }
                        PermissionSetting("Notifikasi", notifications) { openSettings(RolePermissionManager.createNotificationSettingsIntent(context)) }
                        PermissionSetting("Akses buku kontak", contactsPerm) {
                            contactsSyncPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                        AccountBody(when (val state = health) {
                            is UiLoadState.Success -> state.data
                            is UiLoadState.Error -> "Backend tidak terhubung: ${state.message}. Data offline tetap tersedia."
                            UiLoadState.Loading -> "Memeriksa koneksi backend…"
                            else -> "Backend belum diperiksa."
                        })
                        AccountButton("Periksa koneksi backend", outlined = true, enabled = health !is UiLoadState.Loading) { viewModel.checkBackendHealth() }
                        AccountButton("Buka tab Proteksi", outlined = true) {
                            page = AccountPage.Overview
                            onOpenProtection()
                        }
                    }
                }
                AccountPage.Exceptions -> item {
                    AccountSection("Nomor yang dikecualikan") {
                        AccountBody("Nomor dalam daftar ini melewati blokir otomatis dan Anti Asal Nelpon. Tersimpan lokal di perangkat, bukan tanda terverifikasi resmi.")
                        OutlinedTextField(value = whitelistPhone, onValueChange = { whitelistPhone = it }, label = { Text("Nomor kenalan, kurir, atau kantor") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, shape = RoundedCornerShape(CallTagRadius.md), modifier = Modifier.fillMaxWidth())
                        AccountButton("Tambah pengecualian", enabled = whitelistPhone.isNotBlank()) {
                            viewModel.addToWhitelist(whitelistPhone) { whitelistPhone = "" }
                        }
                        if (whitelist.isEmpty()) AccountBody("Belum ada nomor dalam daftar pengecualian.")
                        message?.let { AccountBody(it) }
                        whitelist.sorted().forEach { number ->
                            Column {
                                Text(number, style = CallTagDesign.monoStyle(CallTagType.body), color = colors.textPrimary)
                                AccountButton("Hapus dari whitelist", outlined = true) { viewModel.removeFromWhitelist(number) }
                            }
                        }
                    }
                }
                AccountPage.Help -> item {
                    SettingsMenu {
                        SettingsMenuRow(AccountPage.Guide.title) { page = AccountPage.Guide }
                        HorizontalDivider(color = colors.borderSubtle)
                        SettingsMenuRow(AccountPage.Feedback.title, "Saran, kritik, atau laporan bug") { page = AccountPage.Feedback }
                    }
                }
                AccountPage.Guide -> item {
                    AccountSection("Langkah penggunaan") {
                        AccountBody("1. Aktifkan Caller ID / penyaring panggilan di halaman Izin perlindungan.")
                        AccountBody("2. Izinkan popup dan notifikasi agar identitas panggilan dapat tampil saat telepon masuk.")
                        AccountBody("3. Buka Proteksi untuk mengatur blokir otomatis dan memperbarui data offline.")
                        AccountBody("4. Cari nomor sebelum membalas. Kirim #Tag setelah masuk akun, atau ajukan sanggahan jika data keliru.")
                        Text("Arti reputasi nomor", color = colors.textPrimary, fontWeight = FontWeight.Bold)
                        ReputationGuide("CLEAN · Risiko rendah, bukan jaminan aman.", colors.cleanEmerald)
                        ReputationGuide("SUSPICIOUS · Dilaporkan komunitas, berhati-hati.", colors.suspiciousAmber)
                        ReputationGuide("SPAM · Indikasi panggilan mengganggu.", colors.spamOrange)
                        ReputationGuide("DANGER_SCAM · Indikasi risiko penipuan tinggi.", colors.dangerScam)
                        AccountBody("VERIFIED berarti cocok dengan sumber resmi. UNKNOWN berarti data belum tersedia, bukan berarti aman.")
                    }
                }
                AccountPage.Feedback -> item {
                    val categoryOptions = listOf(
                        FeedbackCategories.EVALUATION to "Evaluasi Umum",
                        FeedbackCategories.FEATURE_REQUEST to "Permintaan Fitur",
                        FeedbackCategories.UI_UX to "Masukan UI/UX",
                        FeedbackCategories.BUG_REPORT to "Laporan Bug"
                    )
                    val featureOptions = listOf(
                        FeedbackFeatures.CONTACT_TAGS to "Tag Kontak Komunitas",
                        FeedbackFeatures.ANTI_UNSAVED_CALL to "Anti Nomor Asing",
                        FeedbackFeatures.FOCUS_MODE to "Mode Fokus",
                        FeedbackFeatures.PASTE_CHECK to "Cek Clipboard",
                        FeedbackFeatures.EMERGENCY_CAMPUS to "Darurat & Nomor Resmi",
                        FeedbackFeatures.CALLER_ID to "Overlay Caller ID"
                    )
                    val diagnosticLabel = categoryOptions.firstOrNull { it.first == feedbackCategory }?.second ?: category
                    val feedbackTemplate = FeedbackDiagnostics.create(
                        diagnosticLabel,
                        description,
                        BuildConfig.VERSION_NAME,
                        Build.MODEL,
                        Build.VERSION.RELEASE
                    )

                    val successState = feedbackState as? UiLoadState.Success
                    if (successState != null) {
                        AccountSection("Masukan Terkirim") {
                            Text(
                                "Terima kasih! Feedback Anda berhasil tersimpan di server.",
                                color = colors.brandPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            AccountBody(
                                "ID: ${successState.data.feedbackId} · Pengirim: ${successState.data.authorLabel} · Rating: ${successState.data.rating}/5 ★"
                            )
                            AccountButton("Kembali ke Pengaturan") {
                                viewModel.resetFeedbackSubmissionState()
                                page = AccountPage.Overview
                            }
                            AccountButton("Kirim Masukan Lain", outlined = true) {
                                description = ""
                                easeOfUseScore = 0
                                tagUsefulnessScore = 0
                                guardUsefulnessScore = 0
                                favoriteFeatures = emptyList()
                                viewModel.resetFeedbackSubmissionState()
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.md)) {
                            AccountSection("Kuesioner Singkat & Esai (Hybrid)") {
                            AccountBody("Bantu evaluasi CallTag melalui rating terstruktur dan pendapat singkat. Data otomatis masuk ke rekap laporan admin.")

                            Text("1. Kategori masukan", color = colors.textPrimary, fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                            ) {
                                categoryOptions.forEach { (code, label) ->
                                    FilterChip(
                                        selected = feedbackCategory == code,
                                        onClick = {
                                            feedbackCategory = code
                                            category = label
                                            copied = false
                                        },
                                        label = { Text(label, fontSize = CallTagType.bodySmall) }
                                    )
                                }
                            }

                            Text("2. Kepuasan keseluruhan (wajib)", color = colors.textPrimary, fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                            ) {
                                (1..5).forEach { star ->
                                    val selected = star == feedbackRating
                                    val filled = star <= feedbackRating
                                    OutlinedButton(
                                        onClick = { feedbackRating = star },
                                        modifier = Modifier.weight(1f).heightIn(min = CallTagTouch.compact),
                                        contentPadding = PaddingValues(0.dp),
                                        shape = RoundedCornerShape(CallTagRadius.md),
                                        border = BorderStroke(1.dp, if (filled) colors.brandPrimary else colors.borderSubtle),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = when {
                                                selected -> colors.brandSolid
                                                filled -> colors.brandContainer
                                                else -> colors.surfaceCard
                                            },
                                            contentColor = when {
                                                selected -> colors.onBrand
                                                filled -> colors.brandPrimary
                                                else -> colors.textSecondary
                                            }
                                        )
                                    ) {
                                        Text(if (filled) "★$star" else "☆$star", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Text("3. Penilaian fitur utama 1–5 (opsional)", color = colors.textPrimary, fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                            FeedbackSubScoreRow("Kemudahan pemakaian", easeOfUseScore) { tapped ->
                                easeOfUseScore = if (easeOfUseScore == tapped) 0 else tapped
                            }
                            FeedbackSubScoreRow("Manfaat tag kontak teman", tagUsefulnessScore) { tapped ->
                                tagUsefulnessScore = if (tagUsefulnessScore == tapped) 0 else tapped
                            }
                            FeedbackSubScoreRow("Manfaat pelindung panggilan", guardUsefulnessScore) { tapped ->
                                guardUsefulnessScore = if (guardUsefulnessScore == tapped) 0 else tapped
                            }

                            Text("4. Fitur paling bermanfaat (pilih bebas)", color = colors.textPrimary, fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                            ) {
                                featureOptions.forEach { (code, label) ->
                                    val selected = favoriteFeatures.contains(code)
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            favoriteFeatures = if (selected) favoriteFeatures - code else (favoriteFeatures + code).take(6)
                                        },
                                        label = { Text(label, fontSize = CallTagType.bodySmall) }
                                    )
                                }
                            }

                            Text("5. Esai / saran perbaikan (opsional)", color = colors.textPrimary, fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                value = description,
                                onValueChange = {
                                    description = it.take(1500)
                                    copied = false
                                },
                                label = { Text("Tulis pengalaman, kendala, atau ide fitur (opsional)") },
                                placeholder = { Text("Contoh: Fitur tag kontak sangat membantu saat kurir menelpon, tapi akan lebih baik jika...") },
                                minLines = 3,
                                shape = RoundedCornerShape(CallTagRadius.md),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "${description.trim().length} / 1500 karakter (opsional)",
                                color = colors.textSecondary,
                                fontSize = CallTagType.bodySmall
                            )

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(CallTagRadius.md),
                                color = colors.surfaceSubtle
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TonalIconBox(
                                            icon = Icons.Default.Person,
                                            tint = colors.brandPrimary,
                                            containerColor = colors.brandContainer,
                                            size = 34.dp,
                                            iconSize = 18.dp,
                                            radius = CallTagRadius.sm
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Kirim sebagai Anonim", color = colors.textPrimary, fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                if (sendAnonymous) "Nama Anda disembunyikan sebagai Anonim"
                                                else if (loggedIn) "Menampilkan nama akun: $displayName"
                                                else "Terkirim sebagai Pengguna Tamu",
                                                color = colors.textSecondary,
                                                fontSize = CallTagType.caption
                                            )
                                        }
                                        Switch(
                                            checked = sendAnonymous,
                                            onCheckedChange = { sendAnonymous = it },
                                            colors = SwitchDefaults.colors(checkedThumbColor = colors.onBrand, checkedTrackColor = colors.brandSolid)
                                        )
                                    }
                                    HorizontalDivider(color = colors.borderSubtle)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TonalIconBox(
                                            icon = CallTagIcons.Smartphone,
                                            tint = colors.brandPrimary,
                                            containerColor = colors.brandContainer,
                                            size = 34.dp,
                                            iconSize = 18.dp,
                                            radius = CallTagRadius.sm
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Sertakan info perangkat", color = colors.textPrimary, fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "CallTag ${BuildConfig.VERSION_NAME} · ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
                                                style = CallTagDesign.monoStyle(fontSize = 11.sp, fontWeight = FontWeight.Normal, color = colors.textSecondary)
                                            )
                                        }
                                        Switch(
                                            checked = includeDeviceInfo,
                                            onCheckedChange = { includeDeviceInfo = it },
                                            colors = SwitchDefaults.colors(checkedThumbColor = colors.onBrand, checkedTrackColor = colors.brandSolid)
                                        )
                                    }
                                }
                            }

                            (feedbackState as? UiLoadState.Error)?.let { err ->
                                Surface(
                                    color = colors.dangerScam.copy(alpha = 0.1f),
                                    shape = RoundedCornerShape(CallTagRadius.md),
                                    border = BorderStroke(1.dp, colors.dangerScam),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        err.message,
                                        color = colors.dangerScam,
                                        fontSize = CallTagType.bodySmall,
                                        modifier = Modifier.padding(CallTagSpacing.md)
                                    )
                                }
                            }

                            AccountButton(
                                text = if (feedbackState is UiLoadState.Loading) "Mengirim ke server..." else "Kirim Feedback ke Server",
                                enabled = feedbackState !is UiLoadState.Loading
                            ) {
                                viewModel.submitUserFeedback(
                                    FeedbackRequestDto(
                                        category = feedbackCategory,
                                        rating = feedbackRating,
                                        easeOfUseScore = easeOfUseScore.takeIf { it in 1..5 },
                                        tagUsefulnessScore = tagUsefulnessScore.takeIf { it in 1..5 },
                                        guardUsefulnessScore = guardUsefulnessScore.takeIf { it in 1..5 },
                                        favoriteFeatures = favoriteFeatures,
                                        comment = description.trim(),
                                        isAnonymous = sendAnonymous,
                                        appVersion = BuildConfig.VERSION_NAME.takeIf { includeDeviceInfo },
                                        deviceModel = Build.MODEL.takeIf { includeDeviceInfo },
                                        androidVersion = Build.VERSION.RELEASE.takeIf { includeDeviceInfo }
                                    )
                                )
                            }
                        }

                        Surface(
                            color = colors.surfaceCard,
                            shape = RoundedCornerShape(CallTagRadius.lg),
                            border = BorderStroke(1.dp, colors.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                Modifier.padding(CallTagSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                                ) {
                                    TonalIconBox(
                                        icon = CallTagIcons.WifiOff,
                                        tint = colors.textSecondary,
                                        containerColor = colors.surfaceSubtle,
                                        size = 38.dp,
                                        iconSize = 18.dp
                                    )
                                    Text(
                                        "Cadangan Offline (Salin / Bagikan Manual)",
                                        color = colors.textPrimary,
                                        fontSize = CallTagType.subtitle,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                AccountBody("Jika sedang tidak ada internet, Anda tetap dapat menyalin template diagnostik yang aman tanpa data sensitif.")
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        if (clipboard != null) {
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Feedback CallTag", feedbackTemplate))
                                            copied = true
                                        } else {
                                            Toast.makeText(context, "Clipboard tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                                    shape = RoundedCornerShape(CallTagRadius.md),
                                    border = BorderStroke(1.dp, colors.brandPrimary)
                                ) {
                                    Icon(CallTagIcons.Copy, contentDescription = null, tint = colors.brandPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(CallTagSpacing.xs))
                                    Text(if (copied) "Template tersalin" else "Salin template", color = colors.brandPrimary, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "CallTag — $diagnosticLabel")
                                            putExtra(Intent.EXTRA_TEXT, feedbackTemplate)
                                        }
                                        runCatching { context.startActivity(Intent.createChooser(intent, "Bagikan feedback CallTag")) }
                                            .onFailure { Toast.makeText(context, "Aplikasi berbagi tidak tersedia. Salin template untuk mengirim manual.", Toast.LENGTH_LONG).show() }
                                    },
                                    enabled = description.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                                    shape = RoundedCornerShape(CallTagRadius.md),
                                    border = BorderStroke(1.dp, colors.brandPrimary.copy(alpha = if (description.isNotBlank()) 1f else 0.4f))
                                ) {
                                    Icon(CallTagIcons.Share2, contentDescription = null, tint = colors.brandPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(CallTagSpacing.xs))
                                    Text("Bagikan via Email / WhatsApp", color = colors.brandPrimary, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
    if (confirmRevokeSync) AlertDialog(
        onDismissRequest = { confirmRevokeSync = false },
        title = { Text("Matikan & hapus tag kontak?") },
        text = { Text("Seluruh tag kontak yang pernah Anda kontribusikan akan dihapus dari server dan sinkronisasi otomatis dimatikan.") },
        confirmButton = {
            TextButton(onClick = {
                confirmRevokeSync = false
                viewModel.revokeAndDeleteSyncedContacts()
            }) { Text("Hapus Kontribusi", color = colors.dangerScam) }
        },
        dismissButton = {
            TextButton(onClick = { confirmRevokeSync = false }) { Text("Batal") }
        }
    )
    if (showTutorialDialog) QuickTutorialDialog(onDismiss = { showTutorialDialog = false })
    if (deleteConfirmation && loggedIn && page == AccountPage.Profile) AlertDialog(
        onDismissRequest = { deleteConfirmation = false },
        title = { Text("Hapus data akun?") },
        text = { Text("Permintaan penghapusan dikirim ke server untuk akun aktif. Tindakan ini tidak dapat dibatalkan. Data yang wajib disimpan dapat mengikuti kebijakan retensi layanan.") },
        confirmButton = { TextButton(onClick = { deleteConfirmation = false; viewModel.requestAccountDeletion() }) { Text("Hapus data", color = colors.dangerScam) } },
        dismissButton = { TextButton(onClick = { deleteConfirmation = false }) { Text("Batal") } }
    )
}

@Composable
internal fun SettingsHeading(title: String, onBack: (() -> Unit)? = null) {
    val colors = CallTagDesign.colors
    Row(
        modifier = Modifier.heightIn(min = CallTagTouch.compact),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = colors.textPrimary)
            }
        }
        Text(
            text = title,
            color = colors.textPrimary,
            fontSize = if (onBack == null) CallTagType.display else CallTagType.titleLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun SettingsMenu(content: @Composable ColumnScope.() -> Unit) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceCard,
        shape = RoundedCornerShape(CallTagRadius.lg),
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(content = content)
    }
}

@Composable
internal fun SettingsMenuRow(
    title: String,
    summary: String? = null,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = CallTagDesign.colors.brandPrimary,
    leadingIconContainer: Color = CallTagDesign.colors.brandContainer,
    badgeText: String? = null,
    badgeFg: Color = CallTagDesign.colors.brandPrimary,
    badgeBg: Color = CallTagDesign.colors.brandContainer,
    badgeMonospace: Boolean = false,
    onClick: () -> Unit
) {
    val colors = CallTagDesign.colors
    Surface(
        onClick = onClick,
        color = colors.surfaceCard,
        shape = RoundedCornerShape(CallTagRadius.md)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CallTagTouch.action)
                .padding(horizontal = CallTagSpacing.md, vertical = CallTagSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
        ) {
            if (leadingIcon != null) {
                TonalIconBox(
                    icon = leadingIcon,
                    tint = leadingIconTint,
                    containerColor = leadingIconContainer,
                    size = 36.dp,
                    iconSize = 18.dp
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = colors.textPrimary, fontSize = CallTagType.subtitle, fontWeight = FontWeight.SemiBold)
                if (summary != null) Text(summary, color = colors.textSecondary, fontSize = CallTagType.bodySmall)
            }
            if (badgeText != null) {
                Surface(
                    shape = RoundedCornerShape(CallTagRadius.pill),
                    color = badgeBg
                ) {
                    Text(
                        text = badgeText,
                        modifier = Modifier.padding(horizontal = CallTagSpacing.xs, vertical = 4.dp),
                        style = if (badgeMonospace) {
                            CallTagDesign.monoStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = badgeFg)
                        } else {
                            LocalTextStyle.current.copy(color = badgeFg, fontSize = CallTagType.caption, fontWeight = FontWeight.Bold)
                        }
                    )
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.textSecondary)
        }
    }
}

@Composable
private fun AccountSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = CallTagDesign.colors
    Surface(color = colors.surfaceCard, shape = RoundedCornerShape(CallTagRadius.lg), border = BorderStroke(1.dp, colors.borderSubtle), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(CallTagSpacing.md), verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
            Text(title, color = colors.textPrimary, fontSize = CallTagType.title, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun AccountBody(text: String) = Text(text, color = CallTagDesign.colors.textSecondary, fontSize = CallTagType.body)

@Composable
private fun AccountButton(text: String, outlined: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = CallTagDesign.colors
    val modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action)
    if (outlined) OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier, shape = RoundedCornerShape(CallTagRadius.md), colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.brandPrimary)) { Text(text) }
    else Button(onClick = onClick, enabled = enabled, modifier = modifier, shape = RoundedCornerShape(CallTagRadius.md), colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)) { Text(text) }
}

@Composable
private fun PermissionSetting(label: String, active: Boolean, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
        Text("$label · ${if (active) "Aktif" else "Belum aktif"}", color = if (active) CallTagDesign.colors.brandPrimary else CallTagDesign.colors.textPrimary, fontSize = CallTagType.body, fontWeight = FontWeight.SemiBold)
        AccountButton("Atur $label", outlined = true, onClick = onClick)
    }
}

@Composable
private fun ReputationGuide(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, color = color, fontSize = CallTagType.body)
}

@Composable
private fun QuotaRow(label: String, remaining: Int) {
    val colors = CallTagDesign.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = colors.textSecondary, fontSize = CallTagType.bodySmall)
        Text(
            text = "$remaining",
            style = CallTagDesign.monoStyle(
                fontSize = CallTagType.bodySmall,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        )
    }
}

@Composable
private fun FeedbackSubScoreRow(label: String, currentScore: Int, onSelect: (Int) -> Unit) {
    val colors = CallTagDesign.colors
    Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
        Text(
            text = if (currentScore > 0) "$label ($currentScore/5)" else label,
            color = colors.textSecondary,
            fontSize = CallTagType.bodySmall
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
        ) {
            (1..5).forEach { score ->
                val selected = currentScore == score
                OutlinedButton(
                    onClick = { onSelect(score) },
                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                    contentPadding = PaddingValues(0.dp),
                    shape = RoundedCornerShape(CallTagRadius.sm),
                    border = BorderStroke(1.dp, if (selected) colors.brandPrimary else colors.borderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (selected) colors.brandPrimary.copy(alpha = 0.12f) else colors.surfaceCard,
                        contentColor = if (selected) colors.brandPrimary else colors.textSecondary
                    )
                ) {
                    Text("$score", fontSize = CallTagType.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
