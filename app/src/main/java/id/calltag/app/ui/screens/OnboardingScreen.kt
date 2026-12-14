package id.calltag.app.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import id.calltag.app.BuildConfig
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagRadius
import id.calltag.app.ui.theme.CallTagSpacing
import id.calltag.app.ui.theme.CallTagTouch
import id.calltag.app.ui.theme.CallTagType
import id.calltag.app.ui.viewmodel.CallTagMainViewModel
import id.calltag.app.ui.viewmodel.UiLoadState
import id.calltag.app.util.LocalContactChecker
import id.calltag.app.util.RolePermissionManager
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    viewModel: CallTagMainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = CallTagDesign.colors
    val coroutineScope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var step by rememberSaveable { mutableIntStateOf(1) }
    var consentChecked by rememberSaveable { mutableStateOf(false) }
    var choosingGoogle by remember { mutableStateOf(false) }
    var googleError by rememberSaveable { mutableStateOf<String?>(null) }
    var contactsDenied by rememberSaveable { mutableStateOf(false) }
    var awaitingSyncAfterLogin by rememberSaveable { mutableStateOf(false) }

    val loggedIn by viewModel.isLoggedIn.collectAsState()
    val profile by viewModel.accountProfileState.collectAsState()
    val isSyncing by viewModel.isContactSyncing.collectAsState()
    val syncProgress by viewModel.contactSyncProgress.collectAsState()
    val syncResult by viewModel.contactSyncResult.collectAsState()
    val unknownMode by viewModel.unknownCallMode.collectAsState()

    var hasContactsPerm by remember { mutableStateOf(LocalContactChecker.hasContactsPermission(context)) }
    var hasRolePerm by remember { mutableStateOf(RolePermissionManager.isCallScreeningRoleHeld(context)) }
    var hasOverlayPerm by remember { mutableStateOf(RolePermissionManager.canDrawOverlays(context)) }
    var hasNotifPerm by remember { mutableStateOf(RolePermissionManager.areNotificationsEnabled(context)) }

    fun refreshPerms() {
        hasContactsPerm = LocalContactChecker.hasContactsPermission(context)
        hasRolePerm = RolePermissionManager.isCallScreeningRoleHeld(context)
        hasOverlayPerm = RolePermissionManager.canDrawOverlays(context)
        hasNotifPerm = RolePermissionManager.areNotificationsEnabled(context)
    }

    DisposableEffect(lifecycleOwner) {
        refreshPerms()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshPerms()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshPerms()
        if (granted) {
            contactsDenied = false
            viewModel.syncDeviceContacts()
        } else {
            contactsDenied = true
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { refreshPerms() }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { refreshPerms() }

    LaunchedEffect(loggedIn, awaitingSyncAfterLogin) {
        if (loggedIn && awaitingSyncAfterLogin) {
            awaitingSyncAfterLogin = false
            if (LocalContactChecker.hasContactsPermission(context)) {
                viewModel.syncDeviceContacts()
            } else {
                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            }
        }
    }

    fun openSettingsSafe(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(RolePermissionManager.createAppSettingsIntent(context)) }
                .onFailure { Toast.makeText(context, "Buka pengaturan perangkat secara manual.", Toast.LENGTH_SHORT).show() }
        }
    }

    fun startGoogleSignInAndSync() {
        if (choosingGoogle || profile is UiLoadState.Loading) return
        viewModel.setContactSyncConsent(true)
        choosingGoogle = true
        googleError = null
        coroutineScope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_CLIENT_ID).build()
                val req = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val cred = credentialManager.getCredential(context, req).credential
                if (cred is CustomCredential &&
                    cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    awaitingSyncAfterLogin = true
                    viewModel.loginWithGoogle(GoogleIdTokenCredential.createFrom(cred.data).idToken)
                } else {
                    googleError = "Akun Google tidak dapat dibaca."
                }
            } catch (_: GetCredentialCancellationException) {
            } catch (_: GetCredentialException) {
                googleError = "Tidak dapat membuka dialog Google. Pastikan akun Google aktif di Android."
            } catch (_: GoogleIdTokenParsingException) {
                googleError = "Token identitas Google tidak valid. Coba ulangi."
            } finally {
                choosingGoogle = false
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = colors.backgroundPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(CallTagSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
        ) {
            Text(
                text = "LANGKAH $step DARI 4",
                color = colors.brandPrimary,
                fontSize = CallTagType.caption,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            LinearProgressIndicator(
                progress = { step / 4f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(CallTagRadius.pill)),
                color = colors.brandPrimary,
                trackColor = colors.surfaceSubtle
            )

            when (step) {
                1 -> {
                    Text(
                        text = "Kenali siapa yang menelepon, gratis tanpa iklan.",
                        color = colors.textPrimary,
                        fontSize = CallTagType.display,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "CallTag membantu masyarakat Indonesia mengenali identitas penelepon, menyaring nomor belum disimpan, dan mengecek direktori darurat.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.body
                    )
                    Surface(
                        shape = RoundedCornerShape(CallTagRadius.lg),
                        color = Color(0xFF0F766E)
                    ) {
                        Column(
                            modifier = Modifier.padding(CallTagSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("PRATINJAU CALLER ID", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("Budi Santoso (Rekan Kerja)", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text("+6281234567890 · 8 penyimpan komunitas", style = CallTagDesign.monoStyle(fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f)))
                        }
                    }
                    OnboardingBenefitCard("Semua Tag Terbuka Gratis", "Lihat seluruh variasi nama tag tanpa paywall, koin, atau iklan.")
                    OnboardingBenefitCard("Anti Asal Nelpon Cerdas", "Senyapkan/tolak nomor tak dikenal, namun tetap loloskan darurat, kurir, dan panggilan berulang 2x/3 menit.")
                    OnboardingBenefitCard("Khusus Konteks Indonesia", "Deteksi pinjol/APK/CS palsu, 70+ nomor resmi terverifikasi, serta kanal aduan OJK 157.")

                    Button(
                        onClick = { step = 2 },
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                    ) {
                        Text("Lanjutkan", fontWeight = FontWeight.Bold)
                    }
                }

                2 -> {
                    Text(
                        text = "Masuk & Sinkronkan Buku Kontak",
                        color = colors.textPrimary,
                        fontSize = CallTagType.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(CallTagRadius.lg),
                        color = colors.surfaceCard,
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(CallTagSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            Text("Transparansi Data Kontak", color = colors.textPrimary, fontWeight = FontWeight.Bold)
                            Text(
                                text = "CallTag hanya membaca nomor telepon dan nama tampilan kontak untuk membangun tag komunitas. Foto, email, catatan, dan SMS tidak dibaca. Sinkronisasi otomatis harian dapat dimatikan dan seluruh tag kontribusi dapat dihapus kapan saja melalui menu Akun.",
                                color = colors.textSecondary,
                                fontSize = CallTagType.bodySmall
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { consentChecked = !consentChecked }
                                    .padding(vertical = CallTagSpacing.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = consentChecked, onCheckedChange = { consentChecked = it })
                                Text(
                                    text = "Saya menyetujui Ketentuan Layanan, Kebijakan Privasi, dan sinkronisasi tag nama buku kontak komunitas.",
                                    color = colors.textPrimary,
                                    fontSize = CallTagType.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    if (!loggedIn) {
                        Button(
                            onClick = ::startGoogleSignInAndSync,
                            enabled = consentChecked && !choosingGoogle && profile !is UiLoadState.Loading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                        ) {
                            Text(if (choosingGoogle) "Membuka Google..." else "Masuk dengan Google & Sinkronkan", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = {
                                viewModel.setContactSyncConsent(true)
                                if (hasContactsPerm) viewModel.syncDeviceContacts()
                                else contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            enabled = consentChecked && !isSyncing,
                            modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                        ) {
                            Text(if (isSyncing) "Menyinkronkan kontak..." else "Izinkan & Sinkronkan Kontak Sekarang", fontWeight = FontWeight.Bold)
                        }
                    }

                    (googleError ?: (profile as? UiLoadState.Error)?.message)?.let {
                        Text(it, color = colors.dangerScam, fontSize = CallTagType.bodySmall)
                    }

                    if (contactsDenied && !hasContactsPerm) {
                        Surface(
                            shape = RoundedCornerShape(CallTagRadius.md),
                            color = colors.surfaceSubtle,
                            border = BorderStroke(1.dp, colors.borderStrong)
                        ) {
                            Column(modifier = Modifier.padding(CallTagSpacing.sm), verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                                Text("Izin kontak belum diaktifkan. Kamu bisa mencoba lagi atau membuka Pengaturan Aplikasi.", color = colors.textSecondary, fontSize = CallTagType.bodySmall)
                                OutlinedButton(onClick = { openSettingsSafe(RolePermissionManager.createAppSettingsIntent(context)) }) {
                                    Text("Buka Pengaturan Izin")
                                }
                            }
                        }
                    }

                    if (isSyncing) {
                        val prog = syncProgress
                        val ratio = if (prog != null && prog.totalBatches > 0) prog.currentBatch.toFloat() / prog.totalBatches else 0.25f
                        LinearProgressIndicator(progress = { ratio.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        Text(
                            text = if (prog != null) "Mengirim batch ${prog.currentBatch}/${prog.totalBatches} (${prog.totalItems} kontak)..." else "Menyiapkan kontak...",
                            color = colors.textSecondary,
                            fontSize = CallTagType.bodySmall
                        )
                    }

                    when (val res = syncResult) {
                        is UiLoadState.Success -> Surface(
                            shape = RoundedCornerShape(CallTagRadius.md),
                            color = colors.brandContainer
                        ) {
                            Text(
                                text = "${res.data.accepted} tag disinkronkan · ${res.data.skipped} nomor pendek/duplikat dilewati · Sinkronisasi otomatis harian aktif.",
                                modifier = Modifier.padding(CallTagSpacing.sm),
                                color = colors.textPrimary,
                                fontSize = CallTagType.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        is UiLoadState.Error -> Text(res.message, color = colors.dangerScam, fontSize = CallTagType.bodySmall)
                        else -> Unit
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { step = 3 }) { Text("Lewati dulu", color = colors.textSecondary) }
                        if (syncResult is UiLoadState.Success || loggedIn) {
                            Button(onClick = { step = 3 }) { Text("Lanjut") }
                        }
                    }
                }

                3 -> {
                    Text(
                        text = "Aktifkan Izin Proteksi Panggilan",
                        color = colors.textPrimary,
                        fontSize = CallTagType.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Agar CallTag dapat menampilkan kartu Caller ID saat telepon berdering dan menyaring nomor asing.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                    OnboardingPermissionRow("Caller ID & Penyaring Panggilan", hasRolePerm) {
                        val i = RolePermissionManager.createCallScreeningRoleIntent(context)
                        if (i != null) runCatching { roleLauncher.launch(i) }.onFailure { openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent()) }
                        else openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent())
                    }
                    OnboardingPermissionRow("Popup di Atas Aplikasi (Overlay)", hasOverlayPerm) {
                        openSettingsSafe(RolePermissionManager.createOverlayPermissionIntent(context))
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OnboardingPermissionRow("Notifikasi Peringatan Panggilan", hasNotifPerm) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    Button(
                        onClick = { step = 4 },
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                    ) {
                        Text("Lanjut ke Langkah Terakhir", fontWeight = FontWeight.Bold)
                    }
                }

                else -> {
                    Text(
                        text = "Pilih Mode Proteksi & Tutorial Cepat",
                        color = colors.textPrimary,
                        fontSize = CallTagType.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    ModeOptionCard(
                        title = "Standar (Blokir Penipu Bahaya)",
                        desc = "Menampilkan identitas penelepon, namun tetap meloloskan telepon baru.",
                        selected = unknownMode == CallTagPreferences.UNKNOWN_MODE_OFF
                    ) { viewModel.setUnknownCallMode(CallTagPreferences.UNKNOWN_MODE_OFF) }

                    ModeOptionCard(
                        title = "Senyapkan Nomor Belum Disimpan",
                        desc = "Nomor di luar kontak berdering senyap (tetap loloskan darurat, resmi, kurir & panggilan berulang 2x/3 menit).",
                        selected = unknownMode == CallTagPreferences.UNKNOWN_MODE_SILENCE
                    ) {
                        if (!hasContactsPerm) contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        viewModel.setUnknownCallMode(CallTagPreferences.UNKNOWN_MODE_SILENCE)
                    }

                    ModeOptionCard(
                        title = "Tolak Nomor Belum Disimpan (Anti Asal Nelpon)",
                        desc = "Menolak penelepon tak dikenal kecuali darurat, terverifikasi resmi, kurir/ojol, atau menelepon ulang dalam 3 menit.",
                        selected = unknownMode == CallTagPreferences.UNKNOWN_MODE_BLOCK
                    ) {
                        if (!hasContactsPerm) contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        viewModel.setUnknownCallMode(CallTagPreferences.UNKNOWN_MODE_BLOCK)
                    }

                    HorizontalDivider(color = colors.borderSubtle)
                    Text("3 Cara Cepat Pakai CallTag", color = colors.textPrimary, fontWeight = FontWeight.Bold)
                    OnboardingBenefitCard("1. Tempel Cepat dari WhatsApp", "Salin nomor dari chat atau grup WhatsApp, buka Beranda, langsung muncul tombol Cek Sekarang.")
                    OnboardingBenefitCard("2. Mode Fokus 1-Tap", "Aktifkan dari Beranda untuk menyenyapkan nomor belum disimpan saat rapat, kerja, atau istirahat.")
                    OnboardingBenefitCard("3. Kendalikan Privasi & Tag", "Matikan sinkronisasi kontak atau ajukan koreksi tag keliru kapan saja.")

                    Button(
                        onClick = { viewModel.completeOnboarding(1) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                    ) {
                        Text("Mulai Gunakan CallTag", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingBenefitCard(title: String, body: String) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.md),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(CallTagSpacing.sm), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.textPrimary, fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
            Text(body, color = colors.textSecondary, fontSize = CallTagType.bodySmall)
        }
    }
}

@Composable
private fun OnboardingPermissionRow(label: String, granted: Boolean, onFix: () -> Unit) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.md),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(CallTagSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = CallTagType.bodySmall)
                Text(if (granted) "Aktif" else "Belum aktif", color = if (granted) colors.cleanEmerald else colors.suspiciousAmber, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
            }
            if (!granted) {
                OutlinedButton(onClick = onFix) { Text("Aktifkan") }
            }
        }
    }
}

@Composable
private fun ModeOptionCard(title: String, desc: String, selected: Boolean, onClick: () -> Unit) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(CallTagRadius.md),
        color = if (selected) colors.brandContainer else colors.surfaceCard,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.brandPrimary else colors.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(CallTagSpacing.sm), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = CallTagType.body)
            Text(desc, color = colors.textSecondary, fontSize = CallTagType.bodySmall)
        }
    }
}

@Composable
fun QuickTutorialDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Panduan Cepat CallTag") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                Text("• Tempel Cepat: Salin nomor dari WhatsApp grup, lalu ketuk chip Cek Sekarang di Beranda.")
                Text("• Anti Asal Nelpon: Di tab Proteksi, pilih Senyapkan atau Tolak nomor belum disimpan dengan Smart Bypass (darurat, terverifikasi, kurir, panggilan berulang 2x/3 menit).")
                Text("• Mode Fokus: Nyalakan dari pill di Beranda selama 1–2 jam saat rapat, kerja, belajar, atau istirahat.")
                Text("• Privasi Kontak: Atur atau hapus tag kontribusi kontak kapan saja di Akun → Sinkronisasi Kontak.")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Mengerti") }
        }
    )
}

