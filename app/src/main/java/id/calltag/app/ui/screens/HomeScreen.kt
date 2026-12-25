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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import id.calltag.app.ui.components.CallTagIcons
import id.calltag.app.ui.components.CallerIdOverlayCard
import id.calltag.app.ui.components.HeroBannerSurface
import id.calltag.app.ui.components.QuickActionTile
import id.calltag.app.ui.components.StatusPill
import id.calltag.app.ui.components.TonalIconBox
import id.calltag.app.ui.components.callTagHeroTeal
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagRadius
import id.calltag.app.ui.theme.CallTagSpacing
import id.calltag.app.ui.theme.CallTagTouch
import id.calltag.app.ui.theme.CallTagType
import id.calltag.app.ui.viewmodel.CallTagMainViewModel
import id.calltag.app.ui.viewmodel.UiLoadState
import id.calltag.app.util.ClipboardPhoneExtractor
import id.calltag.app.util.LocalContactChecker
import id.calltag.app.util.PhoneNormalizer
import id.calltag.app.util.RolePermissionManager
import id.calltag.app.util.shareCallTagInvite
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
 * Layar utama (`Cari`) bergaya Modern Consumer Utility Nusantara Teal:
 * Hero Search Card, Bento 2 kolom (Mode Fokus | Caller ID), strip sinkronisasi kontak,
 * kartu hasil reputasi dengan Grid Aksi Cepat 2×2, dan riwayat panggilan terakhir.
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

    val handleActivateCallerId: () -> Unit = {
        val roleIntent = RolePermissionManager.createCallScreeningRoleIntent(context)
        when {
            roleIntent != null -> runCatching { roleLauncher.launch(roleIntent) }
                .onFailure { openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent()) }
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                legacyPermissionLauncher.launch(RolePermissionManager.getRequiredRuntimePermissions())
            else -> openSettingsSafe(RolePermissionManager.createDefaultAppsSettingsIntent())
        }
    }

    val handleFixDisplayPermissions: () -> Unit = {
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary),
        contentPadding = PaddingValues(
            start = CallTagSpacing.md,
            end = CallTagSpacing.md,
            top = CallTagSpacing.xs,
            bottom = CallTagSpacing.xxl
        ),
        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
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
                ClipboardDetectedBanner(
                    phone = pasteCandidate,
                    onCheck = {
                        clipboardCandidate = null
                        dismissedClipboardPhone = pasteCandidate
                        viewModel.performPhoneLookup(pasteCandidate)
                    },
                    onDismiss = {
                        dismissedClipboardPhone = pasteCandidate
                        clipboardCandidate = null
                    }
                )
            }
        }

        item {
            val focusActive = focusUntilMs > System.currentTimeMillis()
            val focusHint = when {
                !focusActive -> "Senyapkan nomor asing"
                focusUntilMs == Long.MAX_VALUE -> "Sampai dimatikan"
                else -> {
                    val mins = ((focusUntilMs - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
                    "$mins menit tersisa"
                }
            }
            BentoStatusRow(
                focusActive = focusActive,
                focusHint = focusHint,
                onFocusClick = {
                    if (focusActive || LocalContactChecker.hasContactsPermission(context)) {
                        showFocusDialog = true
                    } else {
                        focusContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
                isRoleHeld = isRoleHeld,
                notificationsEnabled = notificationsEnabled,
                overlayEnabled = overlayEnabled,
                autoBlockEnabled = autoBlockEnabled,
                onActivateCallerId = handleActivateCallerId,
                onFixDisplayPermissions = handleFixDisplayPermissions
            )
        }

        if (isLoggedIn && !contactSyncAuto) {
            item {
                Surface(
                    onClick = onNavigateToAccount,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    color = colors.surfaceSubtle,
                    border = BorderStroke(1.dp, colors.borderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                    ) {
                        TonalIconBox(
                            icon = CallTagIcons.Users,
                            tint = colors.brandPrimary,
                            containerColor = colors.brandContainer,
                            size = 32.dp,
                            iconSize = 16.dp,
                            radius = CallTagRadius.sm
                        )
                        Text(
                            text = "Sinkronisasi kontak komunitas belum aktif",
                            modifier = Modifier.weight(1f),
                            color = colors.textPrimary,
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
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
                meta = "${screeningLogs.size} tersaring"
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
                shape = RoundedCornerShape(CallTagRadius.lg),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(CallTagSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                ) {
                    TonalIconBox(
                        icon = CallTagIcons.Share2,
                        tint = colors.brandPrimary,
                        containerColor = colors.brandContainer,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Ajak Teman & Keluarga",
                            color = colors.textPrimary,
                            fontSize = CallTagType.body,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Makin banyak orang pakai CallTag, makin lengkap nama penelepon yang muncul.",
                            color = colors.textSecondary,
                            fontSize = CallTagType.label
                        )
                    }
                    OutlinedButton(
                        onClick = { shareCallTagInvite(context) },
                        shape = RoundedCornerShape(CallTagRadius.pill),
                        border = BorderStroke(1.dp, colors.brandPrimary.copy(alpha = 0.4f)),
                        contentPadding = PaddingValues(horizontal = CallTagSpacing.sm, vertical = 6.dp)
                    ) {
                        Text("Bagikan", color = colors.brandPrimary, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showFocusDialog) {
        val activeNow = focusUntilMs > System.currentTimeMillis()
        AlertDialog(
            onDismissRequest = { showFocusDialog = false },
            shape = RoundedCornerShape(CallTagRadius.xl),
            containerColor = colors.surfaceCard,
            title = { Text("Mode Fokus", fontWeight = FontWeight.Bold, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                    Text(
                        "Nomor yang belum tersimpan di kontak akan berdering senyap (darurat, nomor resmi, kurir & panggilan berulang 2x/3 menit tetap lolos).",
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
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
                        Button(
                            onClick = { viewModel.setFocusModeDurationMinutes(null); showFocusDialog = false },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.brandSolid, contentColor = colors.onBrand)
                        ) {
                            Text("Matikan Mode Fokus", fontWeight = FontWeight.Bold)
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
/* Hero Search Card                                                    */
/* ------------------------------------------------------------------ */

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
    val heroBg = callTagHeroTeal()
    val canSearch = searchQuery.isNotBlank() && !isLoading
    val ctaBg = if (colors.isDark) colors.brandSolid else Color(0xFF14181A)
    val ctaFg = if (colors.isDark) colors.onBrand else Color.White

    HeroBannerSurface(
        containerColor = heroBg,
        padding = CallTagSpacing.md
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
            Surface(
                shape = RoundedCornerShape(CallTagRadius.pill),
                color = Color.Black.copy(alpha = 0.22f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = CallTagSpacing.xs, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "CEK NOMOR",
                        color = Color.White,
                        fontSize = CallTagType.caption,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Siapa yang menelepon?",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            )
            Text(
                text = "Kenali reputasi nomor asing dari laporan komunitas.",
                color = Color.White.copy(alpha = 0.86f),
                fontSize = CallTagType.bodySmall
            )
        }

        // Kolom input nomor putih + pill Tempel inline.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CallTagRadius.md),
            color = colors.surfaceCard
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
            ) {
                Icon(
                    imageVector = Icons.Default.Call,
                    contentDescription = null,
                    tint = colors.brandPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nomor telepon",
                        color = colors.textSecondary,
                        fontSize = CallTagType.caption,
                        fontWeight = FontWeight.SemiBold
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "08xx atau +628xx",
                                style = CallTagDesign.monoStyle(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = colors.textSecondary.copy(alpha = 0.7f)
                                )
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            textStyle = CallTagDesign.monoStyle(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            ),
                            cursorBrush = SolidColor(colors.brandPrimary),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(onSearch = { if (canSearch) onSearch() })
                        )
                    }
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = onClearQuery,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Hapus nomor",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    onClick = onPasteFromClipboard,
                    shape = RoundedCornerShape(CallTagRadius.iconBox),
                    color = colors.brandContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = CallTagIcons.Paste,
                            contentDescription = null,
                            tint = colors.brandPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Tempel",
                            color = colors.brandPrimary,
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // CTA Utama "Cek nomor".
        Button(
            onClick = onSearch,
            enabled = canSearch,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CallTagTouch.action),
            shape = RoundedCornerShape(CallTagRadius.md),
            colors = ButtonDefaults.buttonColors(
                containerColor = ctaBg,
                contentColor = ctaFg,
                disabledContainerColor = ctaBg.copy(alpha = 0.55f),
                disabledContentColor = ctaFg.copy(alpha = 0.72f)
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

        // Baris contoh nomor horizontal scrollable (tidak terpotong di tepi layar).
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
        ) {
            Text(
                text = "Coba contoh",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = CallTagType.label,
                fontWeight = FontWeight.SemiBold
            )
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
            ) {
                items(QUICK_SAMPLE_CHIPS, key = { it.phone }) { sample ->
                    Surface(
                        onClick = { onSampleChipClick(sample.phone) },
                        shape = RoundedCornerShape(CallTagRadius.pill),
                        color = Color.Black.copy(alpha = 0.22f)
                    ) {
                        Text(
                            text = sample.tagLabel,
                            modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = 6.dp),
                            color = Color.White,
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Banner clipboard terdeteksi                                         */
/* ------------------------------------------------------------------ */

@Composable
private fun ClipboardDetectedBanner(
    phone: String,
    onCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.md),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(start = CallTagSpacing.sm, end = CallTagSpacing.xxs, top = CallTagSpacing.xs, bottom = CallTagSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
        ) {
            Icon(
                imageVector = Icons.Default.Call,
                contentDescription = null,
                tint = colors.brandPrimary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Nomor di papan klip terdeteksi",
                    color = colors.textSecondary,
                    fontSize = CallTagType.caption,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = phone,
                    style = CallTagDesign.monoStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = onCheck,
                shape = RoundedCornerShape(CallTagRadius.pill),
                contentPadding = PaddingValues(horizontal = CallTagSpacing.sm, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 36.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brandSolid,
                    contentColor = colors.onBrand
                )
            ) {
                Text("Cek Sekarang", fontSize = CallTagType.label, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Tutup saran clipboard",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Bento 2 Kolom: Mode Fokus | Caller ID                               */
/* ------------------------------------------------------------------ */

@Composable
private fun BentoStatusRow(
    focusActive: Boolean,
    focusHint: String,
    onFocusClick: () -> Unit,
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
    ) {
        // Tile kiri: Mode Fokus
        Surface(
            onClick = onFocusClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 120.dp),
            shape = RoundedCornerShape(CallTagRadius.lg),
            color = if (focusActive) colors.brandContainer else colors.surfaceCard,
            border = BorderStroke(1.dp, if (focusActive) colors.brandPrimary else colors.borderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(CallTagSpacing.sm),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TonalIconBox(
                        icon = CallTagIcons.Moon,
                        tint = colors.brandPrimary,
                        containerColor = if (focusActive) colors.surfaceCard else colors.brandContainer,
                        size = 36.dp,
                        iconSize = 18.dp
                    )
                    StatusPill(
                        text = if (focusActive) "Aktif" else "Mati",
                        fg = if (focusActive) colors.brandPrimary else colors.textSecondary,
                        bg = if (focusActive) colors.surfaceCard else colors.surfaceSubtle,
                        showDot = true
                    )
                }
                Spacer(modifier = Modifier.height(CallTagSpacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Mode Fokus",
                        color = colors.textPrimary,
                        fontSize = CallTagType.subtitle,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = focusHint,
                        color = colors.textSecondary,
                        fontSize = CallTagType.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Tile kanan: Caller ID
        Surface(
            onClick = {
                when {
                    !isRoleHeld -> onActivateCallerId()
                    needsDisplayPermission -> onFixDisplayPermissions()
                    else -> Unit
                }
            },
            enabled = !isFullyReady,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(min = 120.dp),
            shape = RoundedCornerShape(CallTagRadius.lg),
            color = colors.surfaceCard,
            border = BorderStroke(
                1.dp,
                if (isFullyReady) colors.borderSubtle else colors.suspiciousAmber.copy(alpha = 0.45f)
            )
        ) {
            Column(
                modifier = Modifier.padding(CallTagSpacing.sm),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TonalIconBox(
                        icon = if (isFullyReady) CallTagIcons.ShieldCheck else CallTagIcons.Shield,
                        tint = if (isFullyReady) colors.brandPrimary else colors.suspiciousAmber,
                        containerColor = if (isFullyReady) colors.brandContainer else colors.suspiciousAmberContainer,
                        size = 36.dp,
                        iconSize = 18.dp
                    )
                    StatusPill(
                        text = if (isFullyReady) "Aktif" else "Perlu izin",
                        fg = if (isFullyReady) colors.cleanEmerald else colors.suspiciousAmber,
                        bg = if (isFullyReady) colors.cleanEmeraldContainer else colors.suspiciousAmberContainer,
                        showDot = true
                    )
                }
                Spacer(modifier = Modifier.height(CallTagSpacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Caller ID",
                        color = colors.textPrimary,
                        fontSize = CallTagType.subtitle,
                        fontWeight = FontWeight.Bold
                    )
                    if (!isFullyReady) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (!isRoleHeld) "Aktifkan" else "Lengkapi",
                                color = colors.brandPrimary,
                                fontSize = CallTagType.label,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.brandPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    } else {
                        Text(
                            text = if (autoBlockEnabled) "Blokir otomatis aktif" else "Blokir otomatis nonaktif",
                            color = colors.textSecondary,
                            fontSize = CallTagType.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Kartu hasil pencarian (`02-Home-Lookup-Result`)                     */
/* ------------------------------------------------------------------ */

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
    val canDispute = result.displayStatus == LookupDisplayStatus.SUSPICIOUS ||
        result.displayStatus == LookupDisplayStatus.SPAM ||
        result.displayStatus == LookupDisplayStatus.DANGER_SCAM ||
        result.displayStatus == LookupDisplayStatus.COMMUNITY_TAGGED ||
        result.displayStatus == LookupDisplayStatus.CLEAN_OBSERVED
    val initials = CallTagDesign.callerInitials(displayTitle, visualLevelKey)

    Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
        // Kartu Verdict Utama dengan pita kiri 4dp.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CallTagRadius.lg),
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .drawBehind { drawRect(color = badgeColor, size = Size(4.dp.toPx(), size.height)) }
                    .padding(CallTagSpacing.md),
                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HASIL PEMERIKSAAN • ${result.source}",
                        color = colors.textSecondary,
                        fontSize = CallTagType.caption,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Nomor CallTag", pt.phoneE164))
                                Toast.makeText(context, "Nomor ${pt.phoneE164} disalin.", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Clipboard tidak tersedia.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(CallTagRadius.sm),
                        color = colors.surfaceSubtle
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = CallTagSpacing.xs, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = CallTagIcons.Copy,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Salin nomor",
                                color = colors.textPrimary,
                                fontSize = CallTagType.caption,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Avatar + Identitas + Nomor Monospace
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = initials,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = displayTitle,
                            color = colors.textPrimary,
                            fontSize = CallTagType.title,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 22.sp
                        )
                        Text(
                            text = pt.phoneE164,
                            style = CallTagDesign.monoStyle(
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.textPrimary
                            )
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = pt.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(pt.phoneE164) },
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                }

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
                    StatusPill(
                        text = statusText,
                        fg = badgeColor,
                        bg = containerColor,
                        icon = if (visualLevelKey == "DANGER_SCAM" || visualLevelKey == "SPAM") Icons.Default.Warning else null
                    )
                    if (confidenceLabel.isNotBlank() && !(result.displayStatus == LookupDisplayStatus.SPAM && pt.pendingDangerReview)) {
                        StatusPill(
                            text = confidenceLabel,
                            fg = colors.textPrimary,
                            bg = colors.surfaceSubtle,
                            icon = CallTagIcons.ShieldCheck
                        )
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

                // Risk Score Meter Block
                val showRiskMeter = !isUnverifiedOrOffline &&
                    result.displayStatus != LookupDisplayStatus.COMMUNITY_TAGGED &&
                    result.displayStatus != LookupDisplayStatus.VERIFIED
                if (showRiskMeter) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(CallTagRadius.md),
                        color = containerColor
                    ) {
                        Column(
                            modifier = Modifier.padding(CallTagSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Skor risiko",
                                        color = colors.textPrimary,
                                        fontSize = CallTagType.body,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${pt.uniqueReporters} pelapor",
                                        color = colors.textSecondary,
                                        fontSize = CallTagType.label
                                    )
                                }
                                Text(
                                    text = "${pt.spamScore.toInt()} / 100",
                                    style = CallTagDesign.monoStyle(
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = badgeColor
                                    )
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (pt.spamScore.toFloat() / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(CallTagRadius.pill)),
                                color = badgeColor,
                                trackColor = colors.surfaceCard
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Aman", color = colors.textSecondary, fontSize = CallTagType.caption)
                                Text("Bahaya", color = badgeColor, fontSize = CallTagType.caption, fontWeight = FontWeight.Bold)
                            }
                            if (result.statusSubtext.isNotBlank()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                    )
                                    Text(
                                        text = result.statusSubtext,
                                        color = colors.textPrimary,
                                        fontSize = CallTagType.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                } else if (result.statusSubtext.isNotBlank()) {
                    Text(
                        text = result.statusSubtext,
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                }
            }
        }

        // Kartu #Tag Komunitas & rincian expandable
        var showAllTags by rememberSaveable(pt.phoneE164) { mutableStateOf(false) }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CallTagRadius.lg),
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(CallTagSpacing.md),
                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
            ) {
                Text(
                    text = if (hashtags.isNotEmpty()) "Semua #Tag komunitas (${hashtags.size})" else "#Tag komunitas",
                    color = colors.textPrimary,
                    fontSize = CallTagType.subtitle,
                    fontWeight = FontWeight.Bold
                )
                if (hashtags.isEmpty()) {
                    Text(
                        text = "Belum ada #Tag untuk nomor ini.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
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
                HorizontalDivider(color = colors.borderSubtle)
                Surface(
                    onClick = { detailsExpanded = !detailsExpanded },
                    color = colors.surfaceCard,
                    shape = RoundedCornerShape(CallTagRadius.sm)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = CallTagTouch.compact),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = if (detailsExpanded) "Tutup rincian komunitas" else "Lihat rincian komunitas",
                                color = colors.textPrimary,
                                fontSize = CallTagType.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${hashtags.size} #Tag · ${result.recentReports.size} catatan",
                                style = CallTagDesign.monoStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSubtle),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (detailsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (detailsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
                        Text(
                            text = "Catatan pengguna lain",
                            color = colors.textPrimary,
                            fontSize = CallTagType.subtitle,
                            fontWeight = FontWeight.Bold
                        )
                        if (result.recentReports.isEmpty()) {
                            Text(
                                text = "Belum ada catatan untuk nomor ini.",
                                color = colors.textSecondary,
                                fontSize = CallTagType.bodySmall
                            )
                        }
                        result.recentReports.forEach { rep ->
                            ReportNote(tag = rep.tagName, callType = friendlyCallType(rep.callType), comment = rep.comment)
                        }
                    }
                }
            }
        }

        // 1 CTA Utama penuh + Grid Aksi Cepat 2×2.
        Button(
            onClick = onReportThisPhone,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CallTagTouch.action),
            shape = RoundedCornerShape(CallTagRadius.md),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.brandSolid,
                contentColor = colors.onBrand
            )
        ) {
            Icon(CallTagIcons.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(CallTagSpacing.xs))
            Text(
                text = "Laporkan gangguan / penipuan",
                fontSize = CallTagType.body,
                fontWeight = FontWeight.Bold
            )
        }

        val secondaryTiles = buildList<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, () -> Unit>> {
            add(Triple(CallTagIcons.Tag, "+ Tambah #Tag Info", onAddInfoTagThisPhone))
            if (whatsAppUrl != null) {
                add(Triple(CallTagIcons.MessageCircle, "Lihat di WhatsApp") { openLink(whatsAppUrl) })
            }
            add(Triple(CallTagIcons.Smartphone, "Lihat tampilan telepon", onShowOverlayPreview))
            if (canDispute) {
                add(Triple(CallTagIcons.Edit, "Ajukan koreksi", onDisputeThisPhone))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
            secondaryTiles.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                ) {
                    pair.forEach { (icon, label, action) ->
                        QuickActionTile(
                            icon = icon,
                            label = label,
                            onClick = action,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TagChip(text: String, fg: Color, bg: Color) {
    Surface(shape = RoundedCornerShape(CallTagRadius.pill), color = bg) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = 6.dp),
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
        shape = RoundedCornerShape(CallTagRadius.lg),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(CallTagSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
        ) {
            TonalIconBox(
                icon = CallTagIcons.History,
                tint = colors.brandPrimary,
                containerColor = colors.brandContainer,
                size = 52.dp,
                iconSize = 24.dp,
                radius = CallTagRadius.pill
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Belum ada riwayat",
                    color = colors.textPrimary,
                    fontSize = CallTagType.subtitle,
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
                fontSize = CallTagType.label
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
                StatusPill(
                    text = statusLabel,
                    fg = badgeColor,
                    bg = containerColor
                )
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
