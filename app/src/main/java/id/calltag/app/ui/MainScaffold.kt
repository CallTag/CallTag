package id.calltag.app.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.calltag.app.BuildConfig
import id.calltag.app.R
import id.calltag.app.ui.components.CallTagIcons
import id.calltag.app.ui.components.TonalIconBox
import id.calltag.app.ui.screens.AccountSettingsScreen
import id.calltag.app.ui.screens.EmergencyScreen
import id.calltag.app.ui.screens.HomeScreen
import id.calltag.app.ui.screens.NumberDisputeScreen
import id.calltag.app.ui.screens.ReportAndHubScreen
import id.calltag.app.ui.screens.SpamGuardScreen
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagRadius
import id.calltag.app.ui.theme.CallTagSpacing
import id.calltag.app.ui.theme.CallTagTouch
import id.calltag.app.ui.theme.CallTagType
import id.calltag.app.ui.viewmodel.CallTagMainViewModel
import id.calltag.app.util.AppUpdateInfo
import id.calltag.app.util.AppUpdatePolicy

private data class MainNavTab(
    val index: Int,
    val title: String,
    val icon: ImageVector
)

private val MAIN_NAV_TABS: List<MainNavTab>
    get() = listOf(
        MainNavTab(0, "Cari", Icons.Default.Search),
        MainNavTab(1, "Darurat", Icons.Default.Call),
        MainNavTab(2, "Beri #Tag", Icons.Default.AddCircle),
        MainNavTab(3, "Proteksi", CallTagIcons.Shield),
        MainNavTab(4, "Akun", Icons.Default.Person)
    )

/**
 * Shell navigasi utama bergaya Getcontact & Truecaller:
 * Header ringkas & bersih di bagian atas, serta Bottom Navigation Bar berikon intuitif.
 */
@Composable
fun MainScaffold(
    viewModel: CallTagMainViewModel,
    focusSearchToken: Int = 0
) {
    val colors = CallTagDesign.colors
    val context = LocalContext.current

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var prefilledReportPhone by rememberSaveable { mutableStateOf("") }
    var prefilledReportInfoTag by rememberSaveable { mutableStateOf(false) }

    var reportRequestId by rememberSaveable { mutableIntStateOf(0) }
    val tabStateHolder = rememberSaveableStateHolder()
    val sessionRevision by viewModel.sessionRevision.collectAsState()
    val sessionKey = remember(sessionRevision) { viewModel.uiSessionKey() }
    var directDisputePhone by rememberSaveable(sessionKey) { mutableStateOf<String?>(null) }
    val pendingUpdate by viewModel.pendingUpdateDialog.collectAsState()
    LaunchedEffect(viewModel) {
        viewModel.checkForAppUpdate(manual = false)
    }
    LaunchedEffect(sessionKey) {
        prefilledReportPhone = ""
        prefilledReportInfoTag = false
        reportRequestId = 0
    }
    LaunchedEffect(focusSearchToken) {
        if (focusSearchToken > 0) {
            directDisputePhone = null
            selectedTabIndex = 0
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.backgroundPrimary,
        topBar = {
            Surface(
                color = colors.backgroundPrimary
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CallTagSpacing.lg, vertical = CallTagSpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_calltag_brand),
                        contentDescription = "Logo CallTag",
                        modifier = Modifier
                            .size(32.dp)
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
            }
        },
        bottomBar = {
            Surface(
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle)
            ) {
                NavigationBar(
                    containerColor = colors.surfaceCard,
                    tonalElevation = 0.dp
                ) {
                    MAIN_NAV_TABS.forEach { tab ->
                        val selected = selectedTabIndex == tab.index
                        val activeAccent = if (tab.index == 1) colors.dangerScam else colors.brandPrimary
                        val activeContainer = if (tab.index == 1) {
                            colors.dangerScamContainer
                        } else {
                            colors.brandContainer
                        }

                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                directDisputePhone = null
                                selectedTabIndex = tab.index
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.title
                                )
                            },
                            label = {
                                Text(
                                    text = tab.title,
                                    fontSize = CallTagType.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = activeAccent,
                                selectedTextColor = activeAccent,
                                indicatorColor = activeContainer,
                                unselectedIconColor = colors.textSecondary,
                                unselectedTextColor = colors.textSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val disputePhone = directDisputePhone
            if (disputePhone != null) {
                NumberDisputeScreen(
                    viewModel = viewModel,
                    prefilledPhone = disputePhone,
                    onBackToSearch = { directDisputePhone = null }
                )
            } else {
                tabStateHolder.SaveableStateProvider(selectedTabIndex) {
                    key(sessionKey) {
                        when (selectedTabIndex) {
                            0 -> HomeScreen(
                                viewModel = viewModel,
                                onNavigateToAccount = { selectedTabIndex = 4 },
                                onNavigateToReportWithPhone = { phoneE164, isInfoTag ->
                                    prefilledReportPhone = phoneE164
                                    prefilledReportInfoTag = isInfoTag
                                    reportRequestId += 1
                                    selectedTabIndex = 2
                                },
                                onNavigateToDisputeWithPhone = { phoneE164 ->
                                    viewModel.resetDisputeState()
                                    directDisputePhone = phoneE164
                                }
                            )
                            1 -> EmergencyScreen(
                                viewModel = viewModel
                            )
                            2 -> ReportAndHubScreen(
                                viewModel = viewModel,
                                prefilledPhone = prefilledReportPhone,
                                prefilledIsInfoTag = prefilledReportInfoTag,
                                prefillRequestId = reportRequestId,
                                onNavigateToAccount = { selectedTabIndex = 4 }
                            )
                            3 -> SpamGuardScreen(
                                viewModel = viewModel,
                                onNavigateToAccount = { selectedTabIndex = 4 }
                            )
                            4 -> AccountSettingsScreen(
                                viewModel = viewModel,
                                onOpenProtection = { selectedTabIndex = 3 }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingUpdate?.let { updateInfo ->
        AppUpdateDialog(
            info = updateInfo,
            onLater = { dontRemindAgain ->
                viewModel.dismissUpdateDialog(dontRemindAgain)
            },
            onDownload = { dontRemindAgain ->
                viewModel.dismissUpdateDialog(dontRemindAgain)
                val safeUrl = if (AppUpdatePolicy.isTrustedDownloadUrl(updateInfo.downloadUrl)) {
                    updateInfo.downloadUrl
                } else {
                    AppUpdatePolicy.FALLBACK_DOWNLOAD_URL
                }
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                    )
                }.onFailure {
                    Toast.makeText(
                        context,
                        "Tidak dapat membuka browser. Unduh pembaruan di calltag.my.id.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }
}

@Composable
private fun AppUpdateDialog(
    info: AppUpdateInfo,
    onLater: (dontRemindAgain: Boolean) -> Unit,
    onDownload: (dontRemindAgain: Boolean) -> Unit
) {
    val colors = CallTagDesign.colors
    var dontRemindAgain by rememberSaveable(info.latestVersion) { mutableStateOf(false) }
    val installedVersion = AppUpdatePolicy.normalizeVersion(BuildConfig.VERSION_NAME).ifEmpty { BuildConfig.VERSION_NAME }
    val sizeLabel = AppUpdatePolicy.formatApkSizeMb(info.apkSizeBytes)
    val versionLine = if (sizeLabel.isNotEmpty()) {
        "v$installedVersion → ${info.tagName} · $sizeLabel"
    } else {
        "v$installedVersion → ${info.tagName}"
    }

    AlertDialog(
        onDismissRequest = { onLater(dontRemindAgain) },
        shape = RoundedCornerShape(CallTagRadius.xl),
        containerColor = colors.surfaceCard,
        icon = {
            TonalIconBox(
                icon = CallTagIcons.Download,
                tint = colors.brandPrimary,
                containerColor = colors.brandContainer,
                size = 48.dp,
                iconSize = 24.dp,
                radius = CallTagRadius.md
            )
        },
        title = {
            Text(
                text = "Pembaruan Tersedia (${info.tagName})",
                color = colors.textPrimary,
                fontSize = CallTagType.titleLarge,
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
                Surface(
                    shape = RoundedCornerShape(CallTagRadius.pill),
                    color = colors.brandContainer
                ) {
                    Text(
                        text = versionLine,
                        modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xxs),
                        style = CallTagDesign.monoStyle(
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.Bold,
                            color = colors.brandPrimary
                        )
                    )
                }
                Text(
                    text = "Unduh APK terbaru untuk langsung memperbarui aplikasi tanpa menghapus data.",
                    color = colors.textSecondary,
                    fontSize = CallTagType.bodySmall
                )
                if (info.releaseNotes.isNotBlank()) {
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
                                text = "Yang baru",
                                color = colors.textPrimary,
                                fontSize = CallTagType.label,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = info.releaseNotes,
                                color = colors.textSecondary,
                                fontSize = CallTagType.label
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(CallTagRadius.sm))
                        .clickable(role = Role.Checkbox) { dontRemindAgain = !dontRemindAgain }
                        .padding(vertical = CallTagSpacing.xxs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = dontRemindAgain,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(checkedColor = colors.brandPrimary)
                    )
                    Spacer(modifier = Modifier.width(CallTagSpacing.xs))
                    Text(
                        text = "Jangan ingatkan lagi untuk versi ini",
                        color = colors.textPrimary,
                        fontSize = CallTagType.bodySmall
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onLater(dontRemindAgain) }) {
                Text("Nanti", color = colors.textSecondary, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Button(
                onClick = { onDownload(dontRemindAgain) },
                modifier = Modifier.heightIn(min = CallTagTouch.action),
                shape = RoundedCornerShape(CallTagRadius.md),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brandSolid,
                    contentColor = colors.onBrand
                )
            ) {
                Icon(
                    imageVector = CallTagIcons.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(CallTagSpacing.xs))
                Text("Unduh Update", fontWeight = FontWeight.Bold)
            }
        }
    )
}
