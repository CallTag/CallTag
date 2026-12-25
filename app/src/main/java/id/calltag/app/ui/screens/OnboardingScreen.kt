package id.calltag.app.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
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
import id.calltag.app.R
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.ui.components.CallTagIcons
import id.calltag.app.ui.components.StatusPill
import id.calltag.app.ui.components.TonalIconBox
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
            StatusPill(
                text = "LANGKAH $step DARI 4",
                fg = colors.brandPrimary,
                bg = colors.brandContainer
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_calltag_brand),
                            contentDescription = "Logo CallTag",
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(CallTagRadius.sm)),
                            contentScale = ContentScale.Crop
                        )
                        Text(
                            text = "CallTag",
                            color = colors.textPrimary,
                            fontSize = CallTagType.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = "Kenali siapa yang menelepon, gratis tanpa iklan.",
                        color = colors.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 32.sp,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "CallTag membantu masyarakat Indonesia mengenali identitas penelepon, menyaring nomor belum disimpan, dan mengecek direktori darurat.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                    // Showcase mini floating Caller ID card preview
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CallTagRadius.lg),
                        color = Color(0xFF0F766E)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF115E59))
                                    .padding(horizontal = CallTagSpacing.sm, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Call,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "CallTag Caller ID • IDENTITAS KOMUNITAS",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "Panggilan Masuk",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 10.sp
                                )
                            }
                            Row(
                                modifier = Modifier.padding(CallTagSpacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("BS", color = Color(0xFF0F766E), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Budi Santoso (Rekan Kerja)", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        "+6281234567890 · 8 penyimpan komunitas",
                                        style = CallTagDesign.monoStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.92f))
                                    )
                                }
                            }
                        }
                    }
                    OnboardingBenefitCard(
                        icon = CallTagIcons.Tag,
                        title = "Semua Tag Terbuka Gratis",
                        body = "Lihat seluruh variasi nama tag tanpa paywall, koin, atau iklan."
                    )
                    OnboardingBenefitCard(
                        icon = CallTagIcons.Shield,
                        title = "Anti Asal Nelpon Cerdas",
                        body = "Senyapkan/tolak nomor tak dikenal, namun tetap loloskan darurat, kurir, dan panggilan berulang 2x/3 menit."
                    )
                    OnboardingBenefitCard(
                        icon = CallTagIcons.Flag,
                        title = "Khusus Konteks Indonesia",
                        body = "Deteksi pinjol/APK/CS palsu, 70+ nomor resmi terverifikasi, serta kanal aduan OJK 157."
                    )

                    Button(
                        onClick = { step = 2 },
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        shape = RoundedCornerShape(CallTagRadius.md),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                    ) {
                        Text("Lanjutkan", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(CallTagSpacing.xs))
                        Icon(CallTagIcons.ArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }

                2 -> {
                    TonalIconBox(
                        icon = CallTagIcons.Users,
                        tint = colors.brandPrimary,
                        containerColor = colors.brandContainer,
                        size = 48.dp,
                        iconSize = 24.dp,
                        radius = CallTagRadius.md
                    )
                    Text(
                        text = "Masuk & Sinkronkan Buku Kontak",
                        color = colors.textPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 30.sp
                    )
                    Surface(
                        shape = RoundedCornerShape(CallTagRadius.lg),
                        color = colors.surfaceCard,
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(CallTagSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                            ) {
                                TonalIconBox(
                                    icon = CallTagIcons.Lock,
                                    tint = colors.brandPrimary,
                                    containerColor = colors.brandContainer,
                                    size = 34.dp,
                                    iconSize = 17.dp,
                                    radius = CallTagRadius.sm
                                )
                                Text("Transparansi Data Kontak", color = colors.textPrimary, fontSize = CallTagType.subtitle, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "CallTag hanya membaca nomor telepon dan nama tampilan kontak untuk membangun tag komunitas. Foto, email, catatan, dan SMS tidak dibaca. Sinkronisasi otomatis harian dapat dimatikan dan seluruh tag kontribusi dapat dihapus kapan saja melalui menu Akun.",
                                color = colors.textSecondary,
                                fontSize = CallTagType.bodySmall
                            )
                            @OptIn(ExperimentalLayoutApi::class)
                            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                                Text("YANG DIBACA", color = colors.textSecondary, fontSize = CallTagType.caption, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill("Nomor telepon", fg = colors.brandPrimary, bg = colors.brandContainer, icon = CallTagIcons.Check)
                                    StatusPill("Nama tampilan", fg = colors.brandPrimary, bg = colors.brandContainer, icon = CallTagIcons.Check)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text("TIDAK DIBACA", color = colors.textSecondary, fontSize = CallTagType.caption, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("Foto", "Email", "Catatan", "SMS").forEach { item ->
                                        StatusPill(item, fg = colors.textSecondary, bg = colors.surfaceSubtle, icon = Icons.Default.Close)
                                    }
                                }
                            }
                            HorizontalDivider(color = colors.borderSubtle)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { consentChecked = !consentChecked }
                                    .padding(vertical = CallTagSpacing.xxs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = consentChecked,
                                    onCheckedChange = { consentChecked = it },
                                    colors = CheckboxDefaults.colors(checkedColor = colors.brandPrimary)
                                )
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
                            shape = RoundedCornerShape(CallTagRadius.md),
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
                            shape = RoundedCornerShape(CallTagRadius.md),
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
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 30.sp
                    )
                    Text(
                        text = "Agar CallTag dapat menampilkan kartu Caller ID saat telepon berdering dan menyaring nomor asing.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                    OnboardingPermissionRow(
                        icon = CallTagIcons.ShieldCheck,
                        label = "Caller ID & Penyaring Panggilan",
                        description = "Menampilkan nama pemanggil dan menyaring nomor asing.",
                        granted = hasRolePerm
                    ) {
                        val i = RolePermissionManager.createCallScreeningRoleIntent(context)
                        if (i != null) runCatching { roleLauncher.launch(i) }.onFailure { openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent()) }
                        else openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent())
                    }
                    OnboardingPermissionRow(
                        icon = CallTagIcons.Smartphone,
                        label = "Popup di Atas Aplikasi (Overlay)",
                        description = "Diperlukan agar kartu Caller ID muncul di atas aplikasi telepon.",
                        granted = hasOverlayPerm
                    ) {
                        openSettingsSafe(RolePermissionManager.createOverlayPermissionIntent(context))
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        OnboardingPermissionRow(
                            icon = CallTagIcons.Bell,
                            label = "Notifikasi Peringatan Panggilan",
                            description = "Memberi tahu Anda saat nomor berisiko menelepon.",
                            granted = hasNotifPerm
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    Text(
                        text = "Anda dapat mengubah izin kapan saja di Akun › Izin perlindungan.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.caption
                    )
                    Button(
                        onClick = { step = 4 },
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        shape = RoundedCornerShape(CallTagRadius.md),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                    ) {
                        Text("Lanjut ke Langkah Terakhir", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(CallTagSpacing.xs))
                        Icon(CallTagIcons.ArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }

                else -> {
                    Text(
                        text = "Pilih Mode Proteksi & Tutorial Cepat",
                        color = colors.textPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 30.sp
                    )
                    ModeOptionCard(
                        icon = CallTagIcons.Shield,
                        title = "Standar (Blokir Penipu Bahaya)",
                        desc = "Menampilkan identitas penelepon, namun tetap meloloskan telepon baru.",
                        selected = unknownMode == CallTagPreferences.UNKNOWN_MODE_OFF
                    ) { viewModel.setUnknownCallMode(CallTagPreferences.UNKNOWN_MODE_OFF) }

                    ModeOptionCard(
                        icon = CallTagIcons.BellOff,
                        title = "Senyapkan Nomor Belum Disimpan",
                        desc = "Nomor di luar kontak berdering senyap (tetap loloskan darurat, resmi, kurir & panggilan berulang 2x/3 menit).",
                        selected = unknownMode == CallTagPreferences.UNKNOWN_MODE_SILENCE
                    ) {
                        if (!hasContactsPerm) contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        viewModel.setUnknownCallMode(CallTagPreferences.UNKNOWN_MODE_SILENCE)
                    }

                    ModeOptionCard(
                        icon = CallTagIcons.PhoneOff,
                        title = "Tolak Nomor Belum Disimpan (Anti Asal Nelpon)",
                        desc = "Menolak penelepon tak dikenal kecuali darurat, terverifikasi resmi, kurir/ojol, atau menelepon ulang dalam 3 menit.",
                        selected = unknownMode == CallTagPreferences.UNKNOWN_MODE_BLOCK
                    ) {
                        if (!hasContactsPerm) contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        viewModel.setUnknownCallMode(CallTagPreferences.UNKNOWN_MODE_BLOCK)
                    }

                    HorizontalDivider(color = colors.borderSubtle)
                    Text("3 Cara Cepat Pakai CallTag", color = colors.textPrimary, fontSize = CallTagType.subtitle, fontWeight = FontWeight.Bold)
                    OnboardingBenefitCard(CallTagIcons.Paste, "1. Tempel Cepat dari WhatsApp", "Salin nomor dari chat atau grup WhatsApp, buka Beranda, langsung muncul tombol Cek Sekarang.")
                    OnboardingBenefitCard(CallTagIcons.Moon, "2. Mode Fokus 1-Tap", "Aktifkan dari Beranda untuk menyenyapkan nomor belum disimpan saat rapat, kerja, atau istirahat.")
                    OnboardingBenefitCard(CallTagIcons.Lock, "3. Kendalikan Privasi & Tag", "Matikan sinkronisasi kontak atau ajukan koreksi tag keliru kapan saja.")

                    Button(
                        onClick = { viewModel.completeOnboarding(1) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        shape = RoundedCornerShape(CallTagRadius.md),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                    ) {
                        Icon(CallTagIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(CallTagSpacing.xs))
                        Text("Mulai Gunakan CallTag", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingBenefitCard(icon: ImageVector, title: String, body: String) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.lg),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(CallTagSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
        ) {
            TonalIconBox(
                icon = icon,
                tint = colors.brandPrimary,
                containerColor = colors.brandContainer,
                size = 38.dp,
                iconSize = 19.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = colors.textPrimary, fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
                Text(body, color = colors.textSecondary, fontSize = CallTagType.bodySmall)
            }
        }
    }
}

@Composable
private fun OnboardingPermissionRow(
    icon: ImageVector,
    label: String,
    description: String,
    granted: Boolean,
    onFix: () -> Unit
) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.lg),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(CallTagSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
        ) {
            TonalIconBox(
                icon = icon,
                tint = if (granted) colors.brandPrimary else colors.suspiciousAmber,
                containerColor = if (granted) colors.brandContainer else colors.suspiciousAmberContainer,
                size = 40.dp,
                iconSize = 20.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = CallTagType.body)
                Text(description, color = colors.textSecondary, fontSize = CallTagType.caption)
                StatusPill(
                    text = if (granted) "Aktif" else "Belum aktif",
                    fg = if (granted) colors.cleanEmerald else colors.suspiciousAmber,
                    bg = if (granted) colors.cleanEmeraldContainer else colors.suspiciousAmberContainer,
                    showDot = true
                )
            }
            if (!granted) {
                OutlinedButton(
                    onClick = onFix,
                    shape = RoundedCornerShape(CallTagRadius.pill),
                    border = BorderStroke(1.dp, colors.brandPrimary)
                ) {
                    Text("Aktifkan", color = colors.brandPrimary, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ModeOptionCard(icon: ImageVector, title: String, desc: String, selected: Boolean, onClick: () -> Unit) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(CallTagRadius.lg),
        color = if (selected) colors.brandContainer else colors.surfaceCard,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.brandPrimary else colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(CallTagSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
        ) {
            TonalIconBox(
                icon = icon,
                tint = colors.brandPrimary,
                containerColor = if (selected) colors.surfaceCard else colors.brandContainer,
                size = 38.dp,
                iconSize = 19.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = CallTagType.bodySmall)
                Text(desc, color = colors.textSecondary, fontSize = CallTagType.caption)
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(colors.brandSolid),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(CallTagIcons.Check, contentDescription = null, tint = colors.onBrand, modifier = Modifier.size(13.dp))
                }
            } else {
                Surface(
                    modifier = Modifier.size(22.dp),
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.5.dp, colors.borderStrong)
                ) {}
            }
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

