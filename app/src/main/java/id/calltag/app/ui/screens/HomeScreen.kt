package id.calltag.app.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import id.calltag.app.util.ClipboardPhoneExtractor
import id.calltag.app.util.LocalContactChecker
import id.calltag.app.util.shareCallTagInvite
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import id.calltag.app.data.local.entity.CallScreeningLog
import id.calltag.app.data.repository.ConfidenceTier
import id.calltag.app.data.repository.FullPhoneLookupResult
import id.calltag.app.data.repository.LookupDisplayStatus
import id.calltag.app.ui.components.AccountAccessGate
import id.calltag.app.ui.components.CallerIdOverlayCard
import id.calltag.app.ui.components.ScreenIntro
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagRadius
import id.calltag.app.ui.theme.CallTagSpacing
import id.calltag.app.ui.theme.CallTagTouch
import id.calltag.app.ui.theme.CallTagType
import id.calltag.app.ui.viewmodel.CallTagMainViewModel
import id.calltag.app.ui.viewmodel.UiLoadState
import id.calltag.app.util.PhoneNormalizer
import id.calltag.app.util.RolePermissionManager
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

private data class SampleLookupChip(
    val tagLabel: String,
    val phone: String
)

private val QUICK_SAMPLE_CHIPS = listOf(
    SampleLookupChip("#KurirAPK", "081299887766"),
    SampleLookupChip("#PinjolIlegal", "085711223344"),
    SampleLookupChip("#CSBankPalsu", "081377665544"),
    SampleLookupChip("#SpamJudol", "089655443322"),
    SampleLookupChip("#Waspada", "082144556677"),
    SampleLookupChip("#BelumAdaData", "081100001111")
)

private val MODERATOR_TIMESTAMP_PATTERN = Regex(
    """[0-9]{4}-[0-9]{2}-[0-9]{2}[Tt][0-9]{2}:[0-9]{2}:[0-9]{2}(\.[0-9]{1,9})?([Zz]|[+-][0-9]{2}:[0-9]{2})"""
)
private val MODERATOR_DATE_FORMAT = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
    .withLocale(Locale.forLanguageTag("id-ID"))

private fun formatModeratorConfirmationDate(timestamp: String): String? {
    if (!MODERATOR_TIMESTAMP_PATTERN.matches(timestamp)) return null
    return runCatching {
        OffsetDateTime.parse(timestamp)
            .atZoneSameInstant(ZoneId.systemDefault())
            .format(MODERATOR_DATE_FORMAT)
    }.getOrNull()
}

/**
 * Layar utama.
 *
 * Alur baca dirancang untuk dibaca < 1 detik (DESIGN.md Bagian 1):
 * 1. Judul besar + satu kalimat penjelas.
 * 2. Kolom pencarian nomor — satu-satunya aksi utama di layar ini.
 * 3. Bilah status Caller ID yang tenang (bukan kartu besar yang bersaing).
 * 4. Hasil pencarian: kartu reputasi dengan pita warna di tepi kiri.
 * 5. Riwayat panggilan.
 *
 * Semua angka nomor memakai monospace; semua pemisahan memakai border 1dp, tanpa bayangan.
 */
@Composable
fun HomeScreen(
    viewModel: CallTagMainViewModel,
    onNavigateToReportWithPhone: (String, Boolean) -> Unit,
    onNavigateToDisputeWithPhone: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToAccount: () -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val colors = CallTagDesign.colors

    val isLoggedIn by viewModel.isLoggedIn.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val lookupState by viewModel.lookupState.collectAsState()
    val overlayPreview by viewModel.activeOverlayPreview.collectAsState()
    val screeningLogs by viewModel.recentScreeningLogs.collectAsState(initial = emptyList())
    val autoBlockEnabled by viewModel.autoBlockScammer.collectAsState()
    val focusUntilMs by viewModel.focusModeUntilEpochMs.collectAsState()
    val contactSyncAuto by viewModel.contactSyncAutoEnabled.collectAsState()

    var clipboardCandidate by remember { mutableStateOf<String?>(null) }
    var dismissedClipboardPhone by rememberSaveable { mutableStateOf("") }
    var showFocusDialog by remember { mutableStateOf(false) }

    fun scanClipboardPhone() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val rawText = clipboard?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
        val found = ClipboardPhoneExtractor.extractPhoneOrNull(rawText)
        clipboardCandidate = if (found != null && found != dismissedClipboardPhone && found != PhoneNormalizer.normalizeToE164(searchQuery)) {
            found
        } else {
            null
        }
    }

    var isRoleHeld by remember {
        mutableStateOf(RolePermissionManager.isCallScreeningRoleHeld(context))
    }
    var notificationsEnabled by remember {
        mutableStateOf(RolePermissionManager.areNotificationsEnabled(context))
    }
    var overlayEnabled by remember {
        mutableStateOf(RolePermissionManager.canDrawOverlays(context))
    }
    var pendingNotificationSettingsFallback by remember { mutableStateOf(false) }

    fun refreshPermissionStates() {
        isRoleHeld = RolePermissionManager.isCallScreeningRoleHeld(context)
        notificationsEnabled = RolePermissionManager.areNotificationsEnabled(context)
        overlayEnabled = RolePermissionManager.canDrawOverlays(context)
    }

    fun openSettingsSafe(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(RolePermissionManager.createAppSettingsIntent(context)) }
                .onFailure { Toast.makeText(context, "Pengaturan tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show() }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissionStates()
                scanClipboardPhone()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionStates()
        if (pendingNotificationSettingsFallback) {
            pendingNotificationSettingsFallback = false
            if (!notificationsEnabled) {
                openSettingsSafe(RolePermissionManager.createNotificationSettingsIntent(context))
            }
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        refreshPermissionStates()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !RolePermissionManager.areNotificationsEnabled(context)
        ) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionStates()
    }

    val focusContactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showFocusDialog = true
        else Toast.makeText(context, "Izin kontak dibutuhkan agar Mode Fokus tidak menyenyapkan teman Anda.", Toast.LENGTH_LONG).show()
    }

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
            SearchPanel(
                searchQuery = searchQuery,
                isLoading = lookupState is UiLoadState.Loading,
                onQueryChange = viewModel::updateSearchQuery,
                onClearQuery = { viewModel.updateSearchQuery("") },
                onPasteFromClipboard = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val pasted = clipboard?.primaryClip
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                        ?.lineSequence()
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                        .take(32)
                    if (pasted.isBlank()) {
                        Toast.makeText(context, "Clipboard kosong.", Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.updateSearchQuery(pasted)
                    }
                },
                onSearch = {
                    focusManager.clearFocus()
                    viewModel.performPhoneLookup()
                },
                onSampleChipClick = { phone ->
                    focusManager.clearFocus()
                    viewModel.performPhoneLookup(phone)
                }
            )
        }

        val pasteCandidate = clipboardCandidate
        if (pasteCandidate != null) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    color = colors.brandContainer,
                    border = BorderStroke(1.dp, colors.brandPrimary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Nomor di papan klip terdeteksi", color = colors.textSecondary, fontSize = CallTagType.caption, fontWeight = FontWeight.Bold)
                            Text(pasteCandidate, style = CallTagDesign.monoStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary))
                        }
                        TextButton(onClick = {
                            clipboardCandidate = null
                            dismissedClipboardPhone = pasteCandidate
                            viewModel.performPhoneLookup(pasteCandidate)
                        }) {
                            Text("Cek Sekarang", color = colors.brandPrimary, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = {
                            dismissedClipboardPhone = pasteCandidate
                            clipboardCandidate = null
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup saran clipboard", tint = colors.textSecondary)
                        }
                    }
                }
            }
        }

        item {
            val focusActive = focusUntilMs > System.currentTimeMillis()
            val focusSummary = when {
                !focusActive -> "Mode Fokus Kuliah: Mati · ketuk untuk menyenyapkan nomor belum disimpan saat kelas/ujian"
                focusUntilMs == Long.MAX_VALUE -> "Mode Fokus Kuliah: AKTIF (sampai dimatikan)"
                else -> {
                    val mins = ((focusUntilMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
                    "Mode Fokus Kuliah: AKTIF ($mins menit tersisa)"
                }
            }
            Surface(
                onClick = {
                    if (focusActive) {
                        showFocusDialog = true
                    } else if (LocalContactChecker.hasContactsPermission(context)) {
                        showFocusDialog = true
                    } else {
                        focusContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(CallTagRadius.md),
                color = if (focusActive) colors.brandContainer else colors.surfaceCard,
                border = BorderStroke(1.dp, if (focusActive) colors.brandPrimary else colors.borderSubtle)
            ) {
                Text(
                    text = focusSummary,
                    modifier = Modifier.padding(horizontal = CallTagSpacing.md, vertical = CallTagSpacing.sm),
                    color = if (focusActive) colors.brandPrimary else colors.textSecondary,
                    fontSize = CallTagType.bodySmall,
                    fontWeight = if (focusActive) FontWeight.Bold else FontWeight.Medium
                )
            }
        }

        if (isLoggedIn && !contactSyncAuto) {
            item {
                Surface(
                    onClick = onNavigateToAccount,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle)
                ) {
                    Text(
                        text = "Sinkronisasi kontak komunitas belum aktif. Ketuk untuk mengaktifkan di menu Akun agar nama penelepon komunitas tampil lengkap.",
                        modifier = Modifier.padding(CallTagSpacing.sm),
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                }
            }
        }

        item {
            CallerIdStatusBar(
                isRoleHeld = isRoleHeld,
                notificationsEnabled = notificationsEnabled,
                overlayEnabled = overlayEnabled,
                autoBlockEnabled = autoBlockEnabled,
                onActivateCallerId = {
                    val roleIntent = RolePermissionManager.createCallScreeningRoleIntent(context)
                    when {
                        roleIntent != null -> runCatching { roleLauncher.launch(roleIntent) }
                            .onFailure { openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent()) }
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                            legacyPermissionLauncher.launch(RolePermissionManager.getRequiredRuntimePermissions())
                        else -> openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent())
                    }
                },
                onFixDisplayPermissions = {
                    if (!notificationsEnabled) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pendingNotificationSettingsFallback = true
                            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openSettingsSafe(RolePermissionManager.createNotificationSettingsIntent(context))
                        }
                    } else if (!overlayEnabled) {
                        openSettingsSafe(RolePermissionManager.createOverlayPermissionIntent(context))
                    }
                }
            )
        }

        if (overlayPreview != null) {
            item {
                val preview = overlayPreview!!
                CallerIdOverlayCard(
                    phoneTag = preview.phoneTag,
                    lookupLatencyMs = preview.lookupLatencyMs,
                    source = preview.source,
                    displayStatus = preview.displayStatus,
                    verifiedSourceUrl = preview.verifiedSourceUrl,
                    verifiedAt = preview.verifiedAt,
                    autoBlockEnabled = autoBlockEnabled,
                    onDismiss = { viewModel.dismissOverlayPreview() },
                    onRejectSimulatedCall = viewModel::dismissOverlayPreview
                )
            }
        }

        if (lookupState !is UiLoadState.Idle) item {
            when (val state = lookupState) {
                is UiLoadState.Idle -> Unit
                is UiLoadState.Loading -> LookupLoadingCard()
                is UiLoadState.Error -> LookupErrorCard(message = state.message)
                is UiLoadState.Success -> CallerProfileResultCard(
                    result = state.data,
                    onShowOverlayPreview = { viewModel.triggerOverlayPreview(state.data) },
                    onAddInfoTagThisPhone = {
                        onNavigateToReportWithPhone(state.data.phoneTag.phoneE164, true)
                    },
                    onReportThisPhone = {
                        onNavigateToReportWithPhone(state.data.phoneTag.phoneE164, false)
                    },
                    onDisputeThisPhone = {
                        onNavigateToDisputeWithPhone(state.data.phoneTag.phoneE164)
                    }
                )
            }
        }

        item {
            SectionHeader(
                title = "Panggilan Terakhir",
                meta = if (screeningLogs.isNotEmpty()) "${screeningLogs.size} aktivitas" else null
            )
        }

        if (screeningLogs.isEmpty()) {
            item { EmptyHistoryCard() }
        } else {
            items(screeningLogs, key = { it.id }) { logItem ->
                RecentCallRowCard(
                    log = logItem,
                    onClick = {
                        if (!logItem.phoneE164.contains('*')) {
                            viewModel.performPhoneLookup(logItem.phoneE164)
                        }
                    }
                )
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(CallTagRadius.md),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(CallTagSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
                    ) {
                        Text(
                            text = "Ajak Teman Kelas",
                            color = colors.textPrimary,
                            fontSize = CallTagType.body,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Makin banyak teman pakai CallTag, makin lengkap nama penelepon yang langsung muncul.",
                            color = colors.textSecondary,
                            fontSize = CallTagType.bodySmall
                        )
                    }
                    OutlinedButton(
                        onClick = { shareCallTagInvite(context) },
                        shape = RoundedCornerShape(CallTagRadius.md)
                    ) {
                        Text("Bagikan", color = colors.brandPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showFocusDialog) {
        val activeNow = focusUntilMs > System.currentTimeMillis()
        AlertDialog(
            onDismissRequest = { showFocusDialog = false },
            title = { Text("Mode Fokus Kuliah") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                    Text("Nomor yang belum tersimpan di kontak akan berdering senyap (darurat, nomor resmi, kurir & panggilan berulang 2x/3 menit tetap lolos).")
                    OutlinedButton(onClick = { viewModel.setFocusModeDurationMinutes(60); showFocusDialog = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("Aktifkan 1 Jam")
                    }
                    OutlinedButton(onClick = { viewModel.setFocusModeDurationMinutes(120); showFocusDialog = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("Aktifkan 2 Jam")
                    }
                    OutlinedButton(onClick = { viewModel.setFocusModeDurationMinutes(-1); showFocusDialog = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("Aktifkan Sampai Dimatikan")
                    }
                    if (activeNow) {
                        Button(onClick = { viewModel.setFocusModeDurationMinutes(null); showFocusDialog = false }, modifier = Modifier.fillMaxWidth()) {
                            Text("Matikan Mode Fokus")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFocusDialog = false }) { Text("Tutup") }
            }
        )
    }
}

/* ------------------------------------------------------------------ */
/* Panel pencarian                                                     */
/* ------------------------------------------------------------------ */

/**
 * Panel pencarian. Kolom input digabung dengan tombol cari di dalam satu bidang
 * tegas, sehingga mata membaca satu kontrol bukan dua. Nomor contoh dipisah
 * dengan garis putus agar jelas itu bukan input.
 */
// Bidang dan tombol kini disusun vertikal agar nomor tetap terbaca pada layar kecil.
@Composable
private fun SearchPanel(
    searchQuery: String,
    isLoading: Boolean,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onSearch: () -> Unit,
    onSampleChipClick: (String) -> Unit
) {
    val colors = CallTagDesign.colors
    val canSearch = searchQuery.isNotBlank() && !isLoading

    Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CallTagRadius.lg),
            color = colors.brandContainer
        ) {
            Column(
                modifier = Modifier.padding(CallTagSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.lg)
            ) {
                ScreenIntro(
                    eyebrow = "CEK NOMOR",
                    title = "Siapa yang menelepon?",
                    description = "Kenali reputasi nomor asing dari laporan komunitas."
                )
                Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(CallTagRadius.md),
                        label = { Text("Nomor telepon") },
                        placeholder = {
                            Text(
                                text = "08xx atau +628xx",
                                style = CallTagDesign.monoStyle(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = colors.textSecondary
                                )
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = onClearQuery) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Hapus nomor",
                                        tint = colors.textSecondary
                                    )
                                }
                            }
                        },
                        textStyle = CallTagDesign.monoStyle(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(onSearch = { if (canSearch) onSearch() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.brandPrimary,
                            unfocusedBorderColor = colors.borderStrong,
                            focusedLabelColor = colors.brandPrimary,
                            unfocusedLabelColor = colors.textSecondary,
                            focusedContainerColor = colors.surfaceCard,
                            unfocusedContainerColor = colors.surfaceCard
                        )
                    )
                    Button(
                        onClick = onSearch,
                        enabled = canSearch,
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        shape = RoundedCornerShape(CallTagRadius.md),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.brandSolid,
                            contentColor = colors.onBrand
                        )
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(CallTagSpacing.xs))
                        Text(
                            text = if (isLoading) "Memeriksa nomor…" else "Cek nomor",
                            fontSize = CallTagType.subtitle,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        var examplesOpen by remember { mutableStateOf(false) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onPasteFromClipboard) { Text("Tempel nomor") }
            Box {
                TextButton(onClick = { examplesOpen = true }) { Text("Coba contoh") }
                DropdownMenu(expanded = examplesOpen, onDismissRequest = { examplesOpen = false }) {
                    QUICK_SAMPLE_CHIPS.forEach { sample ->
                        DropdownMenuItem(
                            text = { Text(sample.tagLabel) },
                            onClick = {
                                examplesOpen = false
                                onSampleChipClick(sample.phone)
                            }
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Bilah status Caller ID                                              */
/* ------------------------------------------------------------------ */

/**
 * Bilah status tipis. Saat aktif penuh hanya satu baris tenang agar pencarian tetap fokus.
 * Saat peran Caller ID atau izin notifikasi/popup belum aktif, bilah berubah warna amber
 * dengan satu tombol aksi langsung.
 */
@Composable
private fun CallerIdStatusBar(
    isRoleHeld: Boolean,
    notificationsEnabled: Boolean,
    overlayEnabled: Boolean,
    autoBlockEnabled: Boolean,
    onActivateCallerId: () -> Unit,
    onFixDisplayPermissions: () -> Unit
) {
    val colors = CallTagDesign.colors
    val needsDisplayPermission = isRoleHeld && (!notificationsEnabled || !overlayEnabled)
    val isFullyReady = isRoleHeld && notificationsEnabled && overlayEnabled

    val titleText = when {
        !isRoleHeld -> "Caller ID belum aktif"
        needsDisplayPermission -> "Caller ID perlu izin tampilan"
        else -> "Caller ID aktif"
    }
    val subtitleText = when {
        !isRoleHeld -> "Kenali penipu saat telepon berdering."
        !notificationsEnabled && !overlayEnabled -> "Aktifkan notifikasi & popup agar peringatan tampil saat telepon masuk."
        !notificationsEnabled -> "Aktifkan notifikasi agar peringatan panggilan masuk muncul."
        !overlayEnabled -> "Aktifkan izin popup agar kartu Caller ID tampil di atas layar panggilan."
        autoBlockEnabled -> "Blokir penipu otomatis: aktif"
        else -> "Blokir penipu otomatis: nonaktif"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.md),
        color = if (isFullyReady) colors.surfaceCard else colors.suspiciousAmberContainer,
        border = BorderStroke(
            1.dp,
            if (isFullyReady) colors.borderSubtle else colors.suspiciousAmber.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = CallTagSpacing.sm,
                vertical = CallTagSpacing.xs
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
        ) {
            Icon(
                imageVector = if (isFullyReady) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (isFullyReady) colors.cleanEmerald else colors.suspiciousAmber,
                modifier = Modifier.size(18.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = titleText,
                    color = colors.textPrimary,
                    fontSize = CallTagType.label,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitleText,
                    color = colors.textSecondary,
                    fontSize = CallTagType.caption
                )
            }

            if (!isFullyReady) {
                Button(
                    onClick = if (!isRoleHeld) onActivateCallerId else onFixDisplayPermissions,
                    modifier = Modifier.heightIn(min = CallTagTouch.compact),
                    shape = RoundedCornerShape(CallTagRadius.sm),
                    contentPadding = PaddingValues(horizontal = CallTagSpacing.md),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.brandSolid,
                        contentColor = colors.onBrand
                    )
                ) {
                    Text(
                        text = if (!isRoleHeld) "Aktifkan" else "Lengkapi",
                        fontSize = CallTagType.label,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Kartu profil hasil pencarian                                        */
/* ------------------------------------------------------------------ */

/**
 * Kartu reputasi nomor. Pita warna 4dp di tepi kiri memberi sinyal bahaya
 * yang terbaca dari sudut mata tanpa harus membaca teks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallerProfileResultCard(
    result: FullPhoneLookupResult,
    onShowOverlayPreview: () -> Unit,
    onAddInfoTagThisPhone: () -> Unit,
    onReportThisPhone: () -> Unit,
    onDisputeThisPhone: () -> Unit
) {
    val context = LocalContext.current
    val colors = CallTagDesign.colors
    val pt = result.phoneTag
    val visualLevelKey = when (result.displayStatus) {
        LookupDisplayStatus.DANGER_SCAM -> "DANGER_SCAM"
        LookupDisplayStatus.SPAM -> "SPAM"
        LookupDisplayStatus.SUSPICIOUS -> "SUSPICIOUS"
        LookupDisplayStatus.VERIFIED, LookupDisplayStatus.COMMUNITY_TAGGED -> "VERIFIED"
        LookupDisplayStatus.CLEAN_OBSERVED -> "CLEAN"
        LookupDisplayStatus.UNKNOWN, LookupDisplayStatus.OFFLINE -> "UNKNOWN"
    }
    val badgeColor = CallTagDesign.reputationBadgeColor(visualLevelKey)
    val containerColor = CallTagDesign.reputationContainerColor(visualLevelKey)
    val statusText = when (result.displayStatus) {
        LookupDisplayStatus.OFFLINE -> "Offline (Belum Dicek)"
        LookupDisplayStatus.COMMUNITY_TAGGED -> if (pt.contactTagCount > 0) "Identitas Komunitas · ${pt.contactTagCount} penyimpan" else "Identitas Komunitas"
        else -> CallTagDesign.reputationLabel(visualLevelKey, pt.pendingDangerReview, pt.moderatorConfirmedDanger)
    }
    val confidenceLabel = when (result.confidence) {
        ConfidenceTier.HIGH -> "Keyakinan Tinggi"
        ConfidenceTier.MEDIUM -> "Keyakinan Sedang"
        ConfidenceTier.LOW -> "Keyakinan Rendah"
        ConfidenceTier.NONE -> ""
    }
    var detailsExpanded by rememberSaveable(pt.phoneE164) { mutableStateOf(false) }

    val hashtags = remember(result.tags, pt.tagsSummary) {
        if (result.tags.isNotEmpty()) result.tags.map { "#${it.tag.removePrefix("#")} · ${it.count}" }
        else pt.tagsSummary.split(", ").filter { it.isNotBlank() }.map { "#${it.removePrefix("#")}" }
    }
    val whatsAppUrl = PhoneNormalizer.whatsAppUrl(pt.phoneE164)
    fun openLink(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, "Tidak ada aplikasi untuk membuka tautan ini.", Toast.LENGTH_SHORT).show() }
    }
    val isUnverifiedOrOffline = result.displayStatus == LookupDisplayStatus.UNKNOWN ||
        result.displayStatus == LookupDisplayStatus.OFFLINE
    val displayTitle = if (isUnverifiedOrOffline) {
        result.statusHeadline
    } else {
        pt.topCommunityLabel.ifBlank { result.statusHeadline }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.lg),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(
            modifier = Modifier
                .drawBehind { drawRect(color = badgeColor, size = Size(4.dp.toPx(), size.height)) }
                .padding(CallTagSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
        ) {
            // Baris status ringkas di atas.
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                Text(
                    text = "HASIL PEMERIKSAAN • ${result.source}",
                    color = colors.textSecondary,
                    fontSize = CallTagType.caption,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                // Identitas nomor + tombol salin cepat.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = pt.phoneE164,
                        modifier = Modifier.weight(1f),
                        style = CallTagDesign.monoStyle(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    )
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Nomor CallTag", pt.phoneE164))
                                Toast.makeText(context, "Nomor ${pt.phoneE164} disalin.", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Clipboard tidak tersedia.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.heightIn(min = CallTagTouch.compact)
                    ) {
                        Text("Salin nomor", color = colors.brandPrimary, fontSize = CallTagType.label, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    text = displayTitle,
                    color = colors.textPrimary,
                    fontSize = CallTagType.title,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = pt.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(pt.phoneE164) },
                    color = colors.textSecondary, fontSize = CallTagType.bodySmall
                )
                if (result.displayStatus == LookupDisplayStatus.VERIFIED) {
                    result.verifiedAt?.let { Text("Diverifikasi: ${it.take(10)}", color = colors.textSecondary, fontSize = CallTagType.label) }
                    result.verifiedExpiresAt?.let { Text("Berlaku hingga: $it", color = colors.textSecondary, fontSize = CallTagType.label) }
                    result.verifiedSourceUrl?.takeIf { Uri.parse(it).scheme == "https" && !Uri.parse(it).host.isNullOrBlank() }?.let { url ->
                        OutlinedButton(onClick = { openLink(url) }, modifier = Modifier.heightIn(min = CallTagTouch.action)) {
                            Text("Sumber resmi: ${Uri.parse(url).host}", color = colors.brandPrimary)
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                ) {
                    TagChip(text = statusText, fg = badgeColor, bg = containerColor)
                    if (confidenceLabel.isNotBlank() && !(result.displayStatus == LookupDisplayStatus.SPAM && pt.pendingDangerReview)) {
                        TagChip(text = confidenceLabel, fg = colors.textSecondary, bg = colors.surfaceSubtle)
                    }
                }
                if (result.displayStatus == LookupDisplayStatus.DANGER_SCAM && pt.moderatorConfirmedDanger) {
                    pt.moderatorConfirmedAt?.let(::formatModeratorConfirmationDate)?.let { date ->
                        Text(
                            text = "Dikonfirmasi moderator pada $date",
                            color = colors.textSecondary,
                            fontSize = CallTagType.label
                        )
                    }
                }
                if (result.isStale) {
                    Text(
                        text = "Catatan: Data berasal dari cache lokal yang mungkin sudah usang (> 90 hari).",
                        color = colors.suspiciousAmber,
                        fontSize = CallTagType.label,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Skor risiko — sembunyikan meteran 0/100 saat UNKNOWN, OFFLINE, atau COMMUNITY_TAGGED bersih agar tidak menipu.
            val showRiskMeter = !isUnverifiedOrOffline &&
                result.displayStatus != LookupDisplayStatus.COMMUNITY_TAGGED &&
                result.displayStatus != LookupDisplayStatus.VERIFIED
            if (showRiskMeter) {
                Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Skor risiko", color = colors.textPrimary, fontSize = CallTagType.body, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${pt.uniqueReporters} pelapor",
                                color = colors.textSecondary,
                                fontSize = CallTagType.label
                            )
                        }
                        Text(
                            text = "${pt.spamScore.toInt()} / 100",
                            style = CallTagDesign.monoStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = badgeColor)
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (pt.spamScore.toFloat() / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(CallTagSpacing.xs).clip(RoundedCornerShape(CallTagRadius.pill)),
                        color = badgeColor,
                        trackColor = colors.surfaceSubtle
                    )
                    if (result.statusSubtext.isNotBlank()) {
                        Text(
                            text = result.statusSubtext,
                            color = colors.textSecondary,
                            fontSize = CallTagType.bodySmall
                        )
                    }
                }
            } else if (result.statusSubtext.isNotBlank()) {
                Text(
                    text = result.statusSubtext,
                    color = colors.textSecondary,
                    fontSize = CallTagType.bodySmall
                )
            }

            // Awan #Tag komunitas (semua variasi tag gratis tanpa paywall).
            var showAllTags by rememberSaveable(pt.phoneE164) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                Text(
                    text = if (hashtags.isNotEmpty()) "Semua #Tag komunitas (${hashtags.size})" else "#Tag komunitas",
                    color = colors.textPrimary,
                    fontSize = CallTagType.subtitle,
                    fontWeight = FontWeight.Bold
                )
                if (hashtags.isEmpty()) {
                    Text(text = "Belum ada #Tag untuk nomor ini.", color = colors.textSecondary, fontSize = CallTagType.bodySmall)
                } else {
                    val visibleTags = if (showAllTags || hashtags.size <= 6) hashtags else hashtags.take(6)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                    ) {
                        visibleTags.forEach { tag -> TagChip(text = tag, fg = badgeColor, bg = containerColor) }
                    }
                    if (hashtags.size > 6) {
                        TextButton(onClick = { showAllTags = !showAllTags }) {
                            Text(
                                text = if (showAllTags) "Tampilkan lebih ringkas" else "Lihat semua ${hashtags.size} tag (gratis)",
                                color = colors.brandPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onAddInfoTagThisPhone,
                modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                shape = RoundedCornerShape(CallTagRadius.md)
            ) { Text("+ Tambah #Tag Info", color = colors.brandPrimary, fontWeight = FontWeight.Bold) }

            // Aksi: satu primer, satu sekunder.
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                Button(
                    onClick = onReportThisPhone,
                    modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                ) {
                    Text(text = "Laporkan gangguan / penipuan", fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
                }
                if (result.displayStatus == LookupDisplayStatus.SUSPICIOUS ||
                    result.displayStatus == LookupDisplayStatus.SPAM ||
                    result.displayStatus == LookupDisplayStatus.DANGER_SCAM ||
                    result.displayStatus == LookupDisplayStatus.COMMUNITY_TAGGED ||
                    result.displayStatus == LookupDisplayStatus.CLEAN_OBSERVED
                ) {
                    OutlinedButton(
                        onClick = onDisputeThisPhone,
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        shape = RoundedCornerShape(CallTagRadius.md)
                    ) { Text("Ajukan koreksi / hapus tag keliru", color = colors.brandPrimary, fontWeight = FontWeight.SemiBold) }
                }
                if (whatsAppUrl != null) {
                    OutlinedButton(
                        onClick = { openLink(whatsAppUrl) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                        shape = RoundedCornerShape(CallTagRadius.md)
                    ) { Text("Lihat di WhatsApp", color = colors.brandPrimary, fontWeight = FontWeight.SemiBold) }
                }
                OutlinedButton(
                    onClick = onShowOverlayPreview,
                    modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    border = BorderStroke(1.dp, colors.borderStrong)
                ) {
                    Text(text = "Lihat tampilan telepon", color = colors.textPrimary, fontSize = CallTagType.body, fontWeight = FontWeight.SemiBold)
                }
            }
            HorizontalDivider(color = colors.borderSubtle)
            Surface(
                onClick = { detailsExpanded = !detailsExpanded },
                color = colors.surfaceCard,
                shape = RoundedCornerShape(CallTagRadius.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                        Text(
                            text = if (detailsExpanded) "Tutup rincian komunitas" else "Lihat rincian komunitas",
                            color = colors.textPrimary,
                            fontSize = CallTagType.body,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${hashtags.size} #Tag · ${result.recentReports.size} catatan",
                            color = colors.textSecondary,
                            fontSize = CallTagType.label
                        )
                    }
                    Icon(
                        imageVector = if (detailsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colors.brandPrimary
                    )
                }
            }
            if (detailsExpanded) {
                // Catatan pengguna lain.
                Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
                    Text(text = "Catatan pengguna lain", color = colors.textPrimary, fontSize = CallTagType.subtitle, fontWeight = FontWeight.Bold)
                    if (result.recentReports.isEmpty()) {
                        Text(text = "Belum ada catatan untuk nomor ini.", color = colors.textSecondary, fontSize = CallTagType.bodySmall)
                    }
                    result.recentReports.forEach { rep ->
                        ReportNote(tag = rep.tagName, callType = friendlyCallType(rep.callType), comment = rep.comment)
                    }
                }
            }
        }
    }
}

@Composable
private fun TagChip(text: String, fg: Color, bg: Color) {
    Surface(shape = RoundedCornerShape(CallTagRadius.sm), color = bg) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xs),
            color = fg,
            fontSize = CallTagType.label,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ReportNote(tag: String, callType: String, comment: String) {
    val colors = CallTagDesign.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
    ) {
        Text(text = "#$tag", color = colors.textPrimary, fontSize = CallTagType.body, fontWeight = FontWeight.Bold)
        Text(text = callType, color = colors.textSecondary, fontSize = CallTagType.label)
        if (comment.isNotBlank()) {
            Text(text = comment, color = colors.textSecondary, fontSize = CallTagType.body, lineHeight = 21.sp)
        }
        HorizontalDivider(modifier = Modifier.padding(top = CallTagSpacing.xs), color = colors.borderSubtle)
    }
}

/* ------------------------------------------------------------------ */
/* Status memuat / galat / kosong                                      */
/* ------------------------------------------------------------------ */

@Composable
private fun LookupLoadingCard() {
    val colors = CallTagDesign.colors
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.lg),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
        border = BorderStroke(1.dp, colors.borderSubtle),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(CallTagSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
        ) {
            CircularProgressIndicator(
                color = colors.brandPrimary,
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.5.dp
            )
            Text(
                text = "Mencari #Tag dan reputasi nomor…",
                color = colors.textPrimary,
                fontSize = CallTagType.body,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun LookupErrorCard(message: String) {
    val colors = CallTagDesign.colors
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.md),
        colors = CardDefaults.cardColors(containerColor = colors.dangerScamContainer),
        border = BorderStroke(1.dp, colors.dangerScam.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(CallTagSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = colors.dangerScam,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                color = colors.dangerScam,
                fontSize = CallTagType.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun EmptyHistoryCard() {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.md),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(CallTagSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
        ) {
            Text(
                text = "Belum ada riwayat",
                color = colors.textPrimary,
                fontSize = CallTagType.body,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Panggilan asing yang tersaring akan muncul di sini.",
                color = colors.textSecondary,
                fontSize = CallTagType.bodySmall
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, meta: String?) {
    val colors = CallTagDesign.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = CallTagSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = colors.textPrimary,
            fontSize = CallTagType.title,
            fontWeight = FontWeight.ExtraBold
        )
        if (meta != null) {
            Text(
                text = meta,
                color = colors.textSecondary,
                fontSize = CallTagType.caption
            )
        }
    }
}

/* ------------------------------------------------------------------ */
/* Baris riwayat                                                       */
/* ------------------------------------------------------------------ */

@Composable
private fun RecentCallRowCard(
    log: CallScreeningLog,
    onClick: () -> Unit
) {
    val colors = CallTagDesign.colors
    val badgeColor = CallTagDesign.reputationBadgeColor(log.reputationLevel)
    val containerColor = CallTagDesign.reputationContainerColor(log.reputationLevel)
    val statusLabel = if (log.wasBlocked) {
        "Diblokir"
    } else {
        CallTagDesign.reputationShortLabel(log.reputationLevel)
    }
    val initials = CallTagDesign.callerInitials(log.tagLabel, log.reputationLevel)

    val timeFormatted = remember(log.screenedAtEpochMs) {
        SimpleDateFormat("dd MMM · HH:mm", Locale.forLanguageTag("id-ID"))
            .format(Date(log.screenedAtEpochMs))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CallTagRadius.md))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(CallTagRadius.md),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
        border = BorderStroke(1.dp, colors.borderSubtle),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CallTagTouch.action)
                .padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    color = badgeColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(modifier = Modifier.width(CallTagSpacing.sm))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = log.tagLabel,
                    color = colors.textPrimary,
                    fontSize = CallTagType.body,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = log.phoneE164,
                    style = CallTagDesign.monoStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                )
            }

            Spacer(modifier = Modifier.width(CallTagSpacing.xs))

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(CallTagRadius.pill),
                    color = containerColor
                ) {
                    Text(
                        text = statusLabel,
                        modifier = Modifier.padding(horizontal = CallTagSpacing.xs, vertical = 3.dp),
                        color = badgeColor,
                        fontSize = CallTagType.caption,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = timeFormatted,
                    color = colors.textSecondary,
                    fontSize = CallTagType.caption
                )
            }
        }
    }
}

private fun friendlyCallType(raw: String): String {
    return when (raw.uppercase()) {
        "WHATSAPP_CALL" -> "Telepon WhatsApp"
        "WHATSAPP_CHAT" -> "Chat WhatsApp"
        "SMS" -> "Pesan SMS"
        else -> "Telepon Seluler"
    }
}
