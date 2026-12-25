package id.calltag.app.ui.screens

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import id.calltag.app.data.preferences.CallTagPreferences
import id.calltag.app.ui.components.AccountAccessGate
import id.calltag.app.ui.components.CallTagIcons
import id.calltag.app.ui.components.CallerIdOverlayCard
import id.calltag.app.ui.components.HeroBannerSurface
import id.calltag.app.ui.components.TonalIconBox
import id.calltag.app.ui.components.callTagHeroTeal
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagRadius
import id.calltag.app.ui.theme.CallTagSpacing
import id.calltag.app.ui.theme.CallTagTouch
import id.calltag.app.ui.theme.CallTagType
import id.calltag.app.ui.viewmodel.CallTagMainViewModel
import id.calltag.app.util.LocalContactChecker
import id.calltag.app.util.RolePermissionManager

private enum class ProtectionPage(val title: String) {
    Overview("Proteksi"),
    Offline("Data offline"),
    Preview("Pratinjau Caller ID"),
    History("Riwayat panggilan")
}

@Composable
fun SpamGuardScreen(
    viewModel: CallTagMainViewModel,
    modifier: Modifier = Modifier,
    onNavigateToAccount: () -> Unit = {}
) {
    val colors = CallTagDesign.colors

    val autoBlockEnabled by viewModel.autoBlockScammer.collectAsState()
    val showHeadsUpEnabled by viewModel.showHeadsUpAlert.collectAsState()
    val unknownCallMode by viewModel.unknownCallMode.collectAsState()
    val repeatCallerBypass by viewModel.repeatCallerBypass.collectAsState()
    val courierTagBypass by viewModel.courierTagBypass.collectAsState()
    val focusUntilMs by viewModel.focusModeUntilEpochMs.collectAsState()
    val cacheStats by viewModel.cacheStats.collectAsState()
    val syncStatusMessage by viewModel.syncStatusMessage.collectAsState()
    val isSyncing by viewModel.isSyncing.collectAsState()
    val dangerScammers by viewModel.dangerScammers.collectAsState()
    val overlayPreview by viewModel.activeOverlayPreview.collectAsState()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val loggedIn by viewModel.isLoggedIn.collectAsState()
    val history by viewModel.recentScreeningLogs.collectAsState(initial = emptyList())
    val personalWhitelist by viewModel.personalWhitelist.collectAsState(initial = emptySet())
    var page by rememberSaveable { mutableStateOf(ProtectionPage.Overview) }
    var callerIdActive by remember { mutableStateOf(RolePermissionManager.isCallScreeningRoleHeld(context)) }
    var contactsPermGranted by remember { mutableStateOf(LocalContactChecker.hasContactsPermission(context)) }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        contactsPermGranted = granted
        if (!granted) {
            Toast.makeText(context, "Izin kontak dibutuhkan agar nomor kenalan tidak ikut tersaring.", Toast.LENGTH_LONG).show()
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                callerIdActive = RolePermissionManager.isCallScreeningRoleHeld(context)
                contactsPermGranted = LocalContactChecker.hasContactsPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun goBack() {
        if (page == ProtectionPage.Preview) viewModel.dismissOverlayPreview()
        page = ProtectionPage.Overview
    }
    BackHandler(enabled = page != ProtectionPage.Overview, onBack = ::goBack)

    key(page) {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .background(colors.backgroundPrimary),
            contentPadding = PaddingValues(
                start = CallTagSpacing.md,
                end = CallTagSpacing.md,
                top = CallTagSpacing.md,
                bottom = CallTagSpacing.xxl
            ),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
        ) {
            item {
                SettingsHeading(page.title, if (page == ProtectionPage.Overview) null else ::goBack)
            }
            if (page == ProtectionPage.Overview) {
                item {
                    val heroColor = if (callerIdActive) callTagHeroTeal() else Color(0xFF7A5208)
                    val focusActive = focusUntilMs > System.currentTimeMillis()
                    HeroBannerSurface(containerColor = heroColor, padding = CallTagSpacing.md) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CallTagRadius.md))
                                .clickable(onClick = onNavigateToAccount),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(CallTagRadius.md))
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (callerIdActive) CallTagIcons.ShieldCheck else CallTagIcons.Shield,
                                    contentDescription = null,
                                    tint = heroColor,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (callerIdActive) "Caller ID aktif" else "Caller ID belum aktif",
                                    color = Color.White,
                                    fontSize = CallTagType.titleLarge,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Lihat izin perlindungan di Akun",
                                        color = Color.White.copy(alpha = 0.88f),
                                        fontSize = CallTagType.label,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.88f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        // Panel Mode Fokus cepat di dalam Hero Card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CallTagRadius.md))
                                .background(Color.Black.copy(alpha = 0.18f))
                                .padding(CallTagSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = CallTagIcons.Moon,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (focusActive) "Mode Fokus sedang AKTIF" else "Mode Fokus cepat",
                                    color = Color.White,
                                    fontSize = CallTagType.label,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                            ) {
                                Surface(
                                    onClick = {
                                        if (!contactsPermGranted) contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                                        viewModel.setFocusModeDurationMinutes(60)
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                    shape = RoundedCornerShape(CallTagRadius.pill),
                                    color = Color.White
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = CallTagSpacing.xs)
                                    ) {
                                        Icon(CallTagIcons.Moon, contentDescription = null, tint = heroColor, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("1 Jam", color = heroColor, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Surface(
                                    onClick = {
                                        if (!contactsPermGranted) contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                                        viewModel.setFocusModeDurationMinutes(120)
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                    shape = RoundedCornerShape(CallTagRadius.pill),
                                    color = Color.White
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = CallTagSpacing.xs)
                                    ) {
                                        Icon(CallTagIcons.Moon, contentDescription = null, tint = heroColor, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("2 Jam", color = heroColor, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (focusActive) {
                                    Surface(
                                        onClick = { viewModel.setFocusModeDurationMinutes(null) },
                                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                                        shape = RoundedCornerShape(CallTagRadius.pill),
                                        color = Color.Black.copy(alpha = 0.35f)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("Matikan", color = Color.White, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CallTagRadius.lg),
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = CallTagSpacing.md)) {
                            ProtectionSetting(
                                title = "Blokir otomatis penipu",
                                description = "Menolak nomor berstatus Bahaya Penipuan jika data server berumur maksimal 14 hari.",
                                checked = autoBlockEnabled,
                                onCheckedChange = { viewModel.setAutoBlockScammer(it) },
                                icon = CallTagIcons.ShieldOff,
                                iconTint = colors.dangerScam,
                                iconContainer = colors.dangerScamContainer
                            )
                            HorizontalDivider(color = colors.borderSubtle)
                            ProtectionSetting(
                                title = "Notifikasi Caller ID",
                                description = "Tampilkan identitas #Tag saat panggilan masuk.",
                                checked = showHeadsUpEnabled,
                                onCheckedChange = { viewModel.setShowHeadsUpAlert(it) },
                                icon = CallTagIcons.Bell,
                                iconTint = colors.brandPrimary,
                                iconContainer = colors.brandContainer
                            )
                        }
                    }
                }

                item {
                    ProtectionSectionTitle(
                        "Anti Asal Nelpon & Mode Fokus",
                        "Saring penelepon yang belum tersimpan di buku kontak HP secara cerdas."
                    )
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CallTagRadius.lg),
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(CallTagSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            Text(
                                text = "Mode penyaringan",
                                color = colors.textSecondary,
                                fontSize = CallTagType.label,
                                fontWeight = FontWeight.Bold
                            )
                            if (!contactsPermGranted && unknownCallMode != CallTagPreferences.UNKNOWN_MODE_OFF) {
                                Surface(
                                    shape = RoundedCornerShape(CallTagRadius.md),
                                    color = colors.suspiciousAmberContainer,
                                    border = BorderStroke(1.dp, colors.suspiciousAmber)
                                ) {
                                    Column(modifier = Modifier.padding(CallTagSpacing.sm), verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                                        Text("Izin buku kontak belum aktif. Agar kontak pribadi tidak ikut terblokir, mode ini sementara dinonaktifkan.", color = colors.textPrimary, fontSize = CallTagType.bodySmall)
                                        OutlinedButton(onClick = { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) }) {
                                            Text("Berikan Izin Kontak")
                                        }
                                    }
                                }
                            }
                            listOf(
                                Triple(CallTagPreferences.UNKNOWN_MODE_OFF, "Standar (Hanya Penipu)", "Nomor belum disimpan tetap berdering normal."),
                                Triple(CallTagPreferences.UNKNOWN_MODE_SILENCE, "Senyapkan Nomor Belum Disimpan", "Telepon asing masuk secara senyap tanpa mengganggu dering."),
                                Triple(CallTagPreferences.UNKNOWN_MODE_BLOCK, "Tolak Nomor Belum Disimpan", "Menolak nomor asing di luar kontak kecuali memenuhi syarat Smart Bypass.")
                            ).forEach { (modeKey, modeTitle, modeDesc) ->
                                val selected = unknownCallMode == modeKey
                                val modeIcon = when (modeKey) {
                                    CallTagPreferences.UNKNOWN_MODE_SILENCE -> CallTagIcons.BellOff
                                    CallTagPreferences.UNKNOWN_MODE_BLOCK -> CallTagIcons.PhoneOff
                                    else -> CallTagIcons.Shield
                                }
                                Surface(
                                    onClick = {
                                        if (modeKey != CallTagPreferences.UNKNOWN_MODE_OFF && !contactsPermGranted) {
                                            contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                                        }
                                        viewModel.setUnknownCallMode(modeKey)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(CallTagRadius.md),
                                    color = if (selected) colors.brandContainer else colors.surfaceCard,
                                    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.brandPrimary else colors.borderSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(CallTagSpacing.sm),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                                    ) {
                                        TonalIconBox(
                                            icon = modeIcon,
                                            tint = colors.brandPrimary,
                                            containerColor = if (selected) colors.surfaceCard else colors.brandContainer,
                                            size = 38.dp,
                                            iconSize = 19.dp
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(modeTitle, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = CallTagType.bodySmall)
                                            Text(modeDesc, color = colors.textSecondary, fontSize = CallTagType.label)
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
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Transparent)
                                            ) {
                                                Surface(
                                                    modifier = Modifier.fillMaxSize(),
                                                    shape = CircleShape,
                                                    color = Color.Transparent,
                                                    border = BorderStroke(1.5.dp, colors.borderStrong)
                                                ) {}
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(top = CallTagSpacing.xxs))
                            ProtectionSetting(
                                title = "Smart Bypass: Panggilan Berulang",
                                description = "Loloskan nomor bersih yang menelepon 2x dalam 3 menit (keadaan darurat/mendesak).",
                                checked = repeatCallerBypass,
                                onCheckedChange = { viewModel.setRepeatCallerBypass(it) },
                                icon = CallTagIcons.Repeat,
                                iconTint = colors.brandPrimary,
                                iconContainer = colors.brandContainer
                            )
                            HorizontalDivider(color = colors.borderSubtle)
                            ProtectionSetting(
                                title = "Smart Bypass: Kurir & Ojol",
                                description = "Loloskan nomor bersih bertag kurir/paket/ojol (JNE, J&T, Shopee, Grab, Gojek, Pos).",
                                checked = courierTagBypass,
                                onCheckedChange = { viewModel.setCourierTagBypass(it) },
                                icon = CallTagIcons.Truck,
                                iconTint = colors.brandPrimary,
                                iconContainer = colors.brandContainer
                            )
                        }
                    }
                }

                item {
                    SettingsMenu {
                        SettingsMenuRow(
                            title = ProtectionPage.Offline.title,
                            summary = "Cache ${cacheStats.cachedPhoneCount} nomor tersimpan",
                            leadingIcon = CallTagIcons.Database,
                            onClick = { page = ProtectionPage.Offline }
                        )
                        HorizontalDivider(color = colors.borderSubtle)
                        SettingsMenuRow(
                            title = ProtectionPage.Preview.title,
                            summary = "Lihat tampilan saat panggilan masuk",
                            leadingIcon = CallTagIcons.Eye,
                            onClick = { page = ProtectionPage.Preview }
                        )
                        HorizontalDivider(color = colors.borderSubtle)
                        SettingsMenuRow(
                            title = ProtectionPage.History.title,
                            summary = "Panggilan asing yang tersaring",
                            leadingIcon = CallTagIcons.History,
                            onClick = { page = ProtectionPage.History }
                        )
                    }
                }
            }
            if (page == ProtectionPage.Offline) {

                item {
                    ProtectionSectionTitle("Data offline", "Data di perangkat dapat dibaca tanpa koneksi.")
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CallTagRadius.lg),
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
                        border = BorderStroke(1.dp, colors.borderSubtle)
                    ) {
                        Column(
                            modifier = Modifier.padding(CallTagSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                            ) {
                                CleanMetricBox(
                                    label = "Nomor dalam cache",
                                    value = "${cacheStats.cachedPhoneCount}",
                                    modifier = Modifier.weight(1f)
                                )
                                CleanMetricBox(
                                    label = "Kontak darurat",
                                    value = "${cacheStats.emergencyContactsCount}",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                                Text(
                                    text = "Versi sinkronisasi: ${cacheStats.syncVersion}",
                                    color = colors.textPrimary,
                                    fontSize = CallTagType.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = syncStatusMessage,
                                    color = colors.textSecondary,
                                    fontSize = CallTagType.bodySmall
                                )
                            }
                            Button(
                                onClick = { viewModel.runOfflineDeltaSync() },
                                enabled = !isSyncing,
                                modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                                shape = RoundedCornerShape(CallTagRadius.md),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.brandSolid,
                                    contentColor = colors.onBrand
                                )
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(CallTagSpacing.xs))
                                Text(
                                    text = if (isSyncing) "Menyinkronkan…" else "Sinkronkan data",
                                    fontSize = CallTagType.body,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                item {
                    ProtectionSectionTitle(
                        "Nomor berbahaya (${dangerScammers.size})",
                        "Nomor berstatus Bahaya Penipuan dalam data lokal."
                    )
                }
                if (dangerScammers.isEmpty()) {
                    item { Text("Belum ada nomor berbahaya dalam data lokal.", color = colors.textSecondary) }
                }
                items(dangerScammers, key = { it.phoneE164 }) { scammer ->
                    val badgeColor = CallTagDesign.reputationBadgeColor(scammer.reputationLevel)
                    val containerColor = CallTagDesign.reputationContainerColor(scammer.reputationLevel)
                    val statusLabel = CallTagDesign.reputationLabel(
                        scammer.reputationLevel,
                        scammer.pendingDangerReview,
                        scammer.moderatorConfirmedDanger
                    )
                    val initials = CallTagDesign.callerInitials(scammer.topCommunityLabel, scammer.reputationLevel)

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = CallTagSpacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(CallTagTouch.compact).clip(CircleShape).background(containerColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(initials, color = badgeColor, fontSize = CallTagType.subtitle, fontWeight = FontWeight.Bold)
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
                            ) {
                                Text(
                                    text = scammer.topCommunityLabel,
                                    color = colors.textPrimary,
                                    fontSize = CallTagType.body,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = scammer.phoneE164,
                                    style = CallTagDesign.monoStyle(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textSecondary
                                    )
                                )
                                Text(statusLabel, color = badgeColor, fontSize = CallTagType.label, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        HorizontalDivider(color = colors.borderSubtle)
                    }
                }

            }
            if (page == ProtectionPage.Preview) {
                item {
                    ProtectionSectionTitle(
                        "Coba kartu Caller ID",
                        "Simulasi tampilan kartu; tidak melakukan panggilan."
                    )
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.simulateOverlayByLevel("SUSPICIOUS") },
                                modifier = Modifier.weight(1f).heightIn(min = CallTagTouch.action),
                                shape = RoundedCornerShape(CallTagRadius.md),
                                border = BorderStroke(1.dp, colors.suspiciousAmber),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.suspiciousAmber)
                            ) {
                                Text("Waspada", fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { viewModel.simulateOverlayByLevel("SPAM") },
                                modifier = Modifier.weight(1f).heightIn(min = CallTagTouch.action),
                                shape = RoundedCornerShape(CallTagRadius.md),
                                border = BorderStroke(1.dp, colors.spamOrange),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.spamOrange)
                            ) {
                                Text("Spam", fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
                            }
                        }
                        Button(
                            onClick = { viewModel.simulateOverlayByLevel("DANGER_SCAM") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                            shape = RoundedCornerShape(CallTagRadius.md),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.dangerSolid,
                                contentColor = Color.White
                            )
                        ) {
                            Text("Bahaya penipuan", fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { viewModel.simulateOverlayByLevel("COMMUNITY") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                            shape = RoundedCornerShape(CallTagRadius.md)
                        ) {
                            Text("Identitas Komunitas (Teal)", fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (overlayPreview != null) {
                    item {
                        val preview = overlayPreview!!
                        CallerIdOverlayCard(
                            phoneTag = preview.phoneTag,
                            lookupLatencyMs = preview.lookupLatencyMs,
                            source = preview.source,
                            autoBlockEnabled = autoBlockEnabled,
                            onDismiss = { viewModel.dismissOverlayPreview() },
                            onRejectSimulatedCall = viewModel::dismissOverlayPreview
                        )
                    }
                }

            }
            if (page == ProtectionPage.History) {
                when {
                    history.isEmpty() -> item {
                        Text("Belum ada riwayat panggilan.", color = colors.textSecondary, fontSize = CallTagType.body)
                    }
                    else -> items(history, key = { it.id }) { entry ->
                        val isUnmasked = !entry.phoneE164.contains('*')
                        val alreadyWhitelisted = isUnmasked && entry.phoneE164 in personalWhitelist
                        Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                            Text(entry.tagLabel.ifBlank { "Panggilan masuk" }, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text(entry.phoneE164, style = CallTagDesign.monoStyle(CallTagType.body, color = colors.textSecondary))
                            Text(
                                if (entry.wasBlocked) "Diblokir" else CallTagDesign.reputationLabel(entry.reputationLevel),
                                color = colors.textSecondary,
                                fontSize = CallTagType.bodySmall
                            )
                            if (isUnmasked && !entry.reputationLevel.equals("VERIFIED", ignoreCase = true)) {
                                OutlinedButton(
                                    onClick = {
                                        if (alreadyWhitelisted) {
                                            viewModel.removeFromWhitelist(entry.phoneE164)
                                            Toast.makeText(context, "Dihapus dari pengecualian.", Toast.LENGTH_SHORT).show()
                                        } else {
                                            viewModel.addToWhitelist(entry.phoneE164) {
                                                Toast.makeText(context, "${entry.phoneE164} ditambahkan ke pengecualian.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = CallTagTouch.compact),
                                    shape = RoundedCornerShape(CallTagRadius.md)
                                ) {
                                    Text(
                                        text = if (alreadyWhitelisted) "Hapus dari pengecualian" else "Kecualikan nomor ini",
                                        color = colors.brandPrimary,
                                        fontSize = CallTagType.label,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            HorizontalDivider(color = colors.borderSubtle)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CallTagRadius.md),
        color = colors.surfaceSubtle
    ) {
        Column(
            modifier = Modifier.padding(CallTagSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = value,
                style = CallTagDesign.monoStyle(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.textPrimary
                )
            )
            Text(
                text = label,
                color = colors.textSecondary,
                fontSize = CallTagType.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}


@Composable
private fun ProtectionSectionTitle(title: String, description: String) {
    val colors = CallTagDesign.colors
    Column(
        modifier = Modifier.padding(top = CallTagSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
    ) {
        Text(title, color = colors.textPrimary, fontSize = CallTagType.title, fontWeight = FontWeight.Bold)
        Text(description, color = colors.textSecondary, fontSize = CallTagType.bodySmall)
    }
}

@Composable
private fun ProtectionSetting(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = CallTagDesign.colors.brandPrimary,
    iconContainer: Color = CallTagDesign.colors.brandContainer
) {
    val colors = CallTagDesign.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CallTagTouch.action)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = CallTagSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            TonalIconBox(
                icon = icon,
                tint = iconTint,
                containerColor = iconContainer,
                size = 38.dp,
                iconSize = 19.dp
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
        ) {
            Text(title, color = colors.textPrimary, fontSize = CallTagType.subtitle, fontWeight = FontWeight.Bold)
            Text(description, color = colors.textSecondary, fontSize = CallTagType.bodySmall)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onBrand,
                checkedTrackColor = colors.brandSolid
            )
        )
    }
}
