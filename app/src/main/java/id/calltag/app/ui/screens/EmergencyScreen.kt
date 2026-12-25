package id.calltag.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import id.calltag.app.data.local.entity.CachedVerifiedNumber
import id.calltag.app.data.local.entity.EmergencyContact
import id.calltag.app.ui.components.CallTagIcons
import id.calltag.app.ui.components.HeroBannerSurface
import id.calltag.app.ui.components.StatusPill
import id.calltag.app.ui.components.TonalIconBox
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagRadius
import id.calltag.app.ui.theme.CallTagSpacing
import id.calltag.app.ui.theme.CallTagTouch
import id.calltag.app.ui.theme.CallTagType
import id.calltag.app.ui.viewmodel.CallTagMainViewModel
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Layar direktori darurat dengan 3 sub-tab (`Nasional`, `Posko Daerah`, `Nomor Resmi`)
 * agar pengguna langsung menjangkau layanan tanpa scroll panjang.
 *
 * Hierarki mengikuti `DESIGN.md` Bagian 4: tombol darurat nasional adalah elemen paling
 * besar di layar (minimal 64dp) karena dipakai dalam kondisi panik, sedangkan tombol posko
 * daerah memakai target 56dp standar. Seluruh nomor telepon memakai `FontFamily.Monospace`
 * agar tidak salah baca.
 */
@Composable
fun EmergencyScreen(
    viewModel: CallTagMainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = CallTagDesign.colors

    LaunchedEffect(viewModel) { viewModel.refreshEmergencyDirectory() }
    val nationalNumbers by viewModel.nationalEmergencyContacts.collectAsState()
    val localDirectory by viewModel.filteredLocalEmergencyContacts.collectAsState()
    val verifiedDirectory by viewModel.verifiedDirectory.collectAsState()
    val selectedProvince by viewModel.selectedProvince.collectAsState()
    val selectedCity by viewModel.selectedCity.collectAsState()
    val selectedAgencyType by viewModel.selectedAgencyType.collectAsState()
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }
    var verifiedFilter by rememberSaveable { mutableStateOf("CAMPUS_FIRST") }
    var verifiedQuery by rememberSaveable { mutableStateOf("") }
    var showRegionDialog by remember { mutableStateOf(false) }
    val subTabStateHolder = rememberSaveableStateHolder()

    val allLocalContacts by viewModel.localEmergencyContacts.collectAsState()
    val provinceOptions = directoryOptions(allLocalContacts.map { it.province }, "Semua provinsi")
    val cityOptions = directoryOptions(
        allLocalContacts.filter { selectedProvince.isBlank() || it.province == selectedProvince }
            .map { it.cityRegency },
        "Semua kota/kabupaten"
    )
    val serviceLabels = mapOf(
        "TERPADU" to "Darurat terpadu", "DAMKAR" to "Damkar", "POLISI" to "Kepolisian",
        "AMBULANS_RS" to "RS & IGD", "SAR" to "SAR", "PLN" to "PLN", "JASA_MARGA" to "Jasa Marga"
    )
    val agencyOptions = listOf("" to "Semua posko") + allLocalContacts.map { it.agencyType }
        .filter { it.isNotBlank() }.distinct().sorted()
        .map { it to (serviceLabels[it] ?: it) }

    val scope = rememberCoroutineScope()
    var nearbyLocation by remember { mutableStateOf<Location?>(null) }
    var locationLoading by remember { mutableStateOf(false) }
    var locationMessage by remember { mutableStateOf("") }

    fun findLocation() {
        locationLoading = true
        locationMessage = ""
        scope.launch {
            try {
                nearbyLocation = currentEmergencyLocation(context)
                if (nearbyLocation == null) {
                    locationMessage = "Lokasi belum tersedia. Aktifkan lokasi HP atau gunakan filter wilayah."
                }
            } finally {
                locationLoading = false
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (it.values.any { granted -> granted }) findLocation()
        else locationMessage = "Izin lokasi belum diberikan. Pilih wilayah secara manual."
    }
    val distances = remember(localDirectory, nearbyLocation) {
        val from = nearbyLocation
        if (from == null) emptyMap() else localDirectory.mapNotNull { contact ->
            contact.distanceKmFrom(from.latitude, from.longitude)?.let { contact.code to it }
        }.toMap()
    }
    val orderedDirectory = remember(localDirectory, distances) {
        localDirectory.sortedBy { distances[it.code] ?: Double.POSITIVE_INFINITY }
    }

    val subTabs = listOf(
        "Nasional",
        "Posko Daerah",
        "Nomor Resmi"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundPrimary)
    ) {
        // Segmented Pill Bar modern dengan pil putih tegas di atas track halus.
        Surface(
            color = colors.backgroundPrimary
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CallTagSpacing.md, vertical = CallTagSpacing.xs)
                    .background(colors.surfaceSubtle, RoundedCornerShape(CallTagRadius.pill))
                    .padding(CallTagSpacing.xxs)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
            ) {
                subTabs.forEachIndexed { index, title ->
                    val isSelected = selectedSubTab == index
                    val bg = if (isSelected) colors.surfaceCard else Color.Transparent
                    val fg = if (isSelected) colors.textPrimary else colors.textSecondary

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(CallTagRadius.pill))
                            .background(bg)
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { selectedSubTab = index }
                            )
                            .padding(horizontal = CallTagSpacing.xs, vertical = CallTagSpacing.xs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = fg,
                            fontSize = CallTagType.label,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        subTabStateHolder.SaveableStateProvider(selectedSubTab) {
            when (selectedSubTab) {
                0 -> NationalEmergencyTab(
                    nationalNumbers = nationalNumbers,
                    localCount = allLocalContacts.size,
                    verifiedCount = verifiedDirectory.size,
                    onDialNumber = { dialNumber(context, it) },
                    onOpenLocalTab = { selectedSubTab = 1 },
                    onOpenVerifiedTab = { selectedSubTab = 2 }
                )

                1 -> LocalEmergencyTab(
                    orderedDirectory = orderedDirectory,
                    distances = distances,
                    selectedProvince = selectedProvince,
                    selectedCity = selectedCity,
                    selectedAgencyType = selectedAgencyType,
                    agencyOptions = agencyOptions,
                    nearbyLocation = nearbyLocation,
                    locationLoading = locationLoading,
                    locationMessage = locationMessage,
                    onOpenRegionFilter = { showRegionDialog = true },
                    onToggleLocation = {
                        if (nearbyLocation != null) {
                            nearbyLocation = null
                            locationMessage = ""
                        } else if (hasLocationPermission(context)) {
                            findLocation()
                        } else {
                            locationPermission.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    onSelectAgencyType = { type ->
                        viewModel.setEmergencyFilter(selectedProvince, selectedCity, type)
                    },
                    onResetFilters = {
                        viewModel.setEmergencyFilter("", "", "")
                    },
                    onDialNumber = { dialNumber(context, it) },
                    onOpenWhatsApp = { contact ->
                        openWhatsAppEmergency(
                            context = context,
                            whatsappNumber = contact.whatsappNumber,
                            template = contact.whatsappTemplate,
                            location = nearbyLocation
                        )
                    },
                    onOpenMap = { contact -> openEmergencyMap(context, contact) }
                )

                else -> VerifiedDirectoryTab(
                    verifiedDirectory = verifiedDirectory,
                    verifiedFilter = verifiedFilter,
                    verifiedQuery = verifiedQuery,
                    onFilterChange = { verifiedFilter = it },
                    onQueryChange = { verifiedQuery = it },
                    onDialNumber = { dialNumber(context, it) }
                )
            }
        }
    }

    if (showRegionDialog) {
        RegionFilterDialog(
            selectedProvince = selectedProvince,
            selectedCity = selectedCity,
            provinceOptions = provinceOptions,
            cityOptions = cityOptions,
            onProvinceSelected = { province ->
                viewModel.setEmergencyFilter(province, "", selectedAgencyType)
            },
            onCitySelected = { city ->
                viewModel.setEmergencyFilter(selectedProvince, city, selectedAgencyType)
            },
            onResetRegion = {
                viewModel.setEmergencyFilter("", "", selectedAgencyType)
                showRegionDialog = false
            },
            onDismiss = { showRegionDialog = false }
        )
    }
}

@Composable
private fun NationalEmergencyTab(
    nationalNumbers: List<EmergencyContact>,
    localCount: Int,
    verifiedCount: Int,
    onDialNumber: (String) -> Unit,
    onOpenLocalTab: () -> Unit,
    onOpenVerifiedTab: () -> Unit
) {
    val colors = CallTagDesign.colors
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = CallTagSpacing.md,
            end = CallTagSpacing.md,
            top = CallTagSpacing.md,
            bottom = CallTagSpacing.xxl
        ),
        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                Text(
                    text = "DIREKTORI DARURAT",
                    color = colors.dangerScam,
                    fontSize = CallTagType.caption,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "Bantuan cepat nasional.",
                    color = colors.textPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "Ketuk layanan untuk membuka nomor di aplikasi telepon.",
                    color = colors.textSecondary,
                    fontSize = CallTagType.bodySmall
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
                nationalNumbers.firstOrNull { it.shortCode == "112" }?.let { contact ->
                    NationalHotlineHeroCard(
                        contact = contact,
                        onClick = { onDialNumber(contact.primaryPhone) }
                    )
                }
                nationalNumbers.filterNot { it.shortCode == "112" }.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                    ) {
                        rowItems.forEach { contact ->
                            NationalHotlineButton(
                                contact = contact,
                                onClick = { onDialNumber(contact.primaryPhone) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) Box(modifier = Modifier.weight(1f))
                    }
                }
                // Lencana status offline terpusat.
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    StatusPill(
                        text = "Direktori tersedia offline",
                        fg = colors.brandPrimary,
                        bg = colors.brandContainer,
                        icon = CallTagIcons.Check
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
            ) {
                QuickDirectoryShortcutCard(
                    icon = CallTagIcons.MapPin,
                    title = "Posko Daerah ($localCount)",
                    subtitle = "Damkar, Polisi, IGD kota",
                    onClick = onOpenLocalTab,
                    modifier = Modifier.weight(1f)
                )
                QuickDirectoryShortcutCard(
                    icon = CallTagIcons.ShieldCheck,
                    title = "Nomor Resmi ($verifiedCount)",
                    subtitle = "Bank, Instansi, Kurir",
                    onClick = onOpenVerifiedTab,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun QuickDirectoryShortcutCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CallTagDesign.colors
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = CallTagTouch.action),
        shape = RoundedCornerShape(CallTagRadius.lg),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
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
                TonalIconBox(
                    icon = icon,
                    tint = colors.brandPrimary,
                    containerColor = colors.brandContainer,
                    size = 36.dp,
                    iconSize = 18.dp
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = colors.textPrimary,
                    fontSize = CallTagType.bodySmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = colors.textSecondary,
                    fontSize = CallTagType.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LocalEmergencyTab(
    orderedDirectory: List<EmergencyContact>,
    distances: Map<String, Double>,
    selectedProvince: String,
    selectedCity: String,
    selectedAgencyType: String,
    agencyOptions: List<Pair<String, String>>,
    nearbyLocation: Location?,
    locationLoading: Boolean,
    locationMessage: String,
    onOpenRegionFilter: () -> Unit,
    onToggleLocation: () -> Unit,
    onSelectAgencyType: (String) -> Unit,
    onResetFilters: () -> Unit,
    onDialNumber: (String) -> Unit,
    onOpenWhatsApp: (EmergencyContact) -> Unit,
    onOpenMap: (EmergencyContact) -> Unit
) {
    val colors = CallTagDesign.colors
    val hasActiveRegion = selectedProvince.isNotBlank() || selectedCity.isNotBlank()
    val hasAnyFilter = hasActiveRegion || selectedAgencyType.isNotBlank()
    val regionLabel = when {
        selectedCity.isNotBlank() -> selectedCity
        selectedProvince.isNotBlank() -> selectedProvince
        else -> "Semua Wilayah"
    }
    val locationHint = when {
        locationMessage.isNotEmpty() -> locationMessage
        nearbyLocation != null && distances.isEmpty() ->
            "Posko pada filter ini belum punya koordinat. Koordinat GPS tetap dilampirkan di pesan WhatsApp."
        nearbyLocation != null ->
            "Diurutkan berdasarkan jarak garis lurus. Koordinat GPS otomatis dilampirkan di pesan WhatsApp."
        else -> ""
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = CallTagSpacing.md,
            end = CallTagSpacing.md,
            top = CallTagSpacing.md,
            bottom = CallTagSpacing.xxl
        ),
        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                    Text(
                        text = "Posko Daerah",
                        color = colors.textPrimary,
                        fontSize = CallTagType.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Telepon atau WhatsApp Damkar, Kepolisian, dan IGD di kota Anda.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                }

                // Baris 1: Filter Wilayah + GPS Terdekat sejajar.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                ) {
                    OutlinedButton(
                        onClick = onOpenRegionFilter,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(CallTagRadius.pill),
                        contentPadding = PaddingValues(horizontal = CallTagSpacing.sm),
                        border = BorderStroke(
                            1.dp,
                            if (hasActiveRegion) colors.brandPrimary else colors.borderStrong
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (hasActiveRegion) colors.brandContainer else colors.surfaceCard,
                            contentColor = if (hasActiveRegion) colors.brandPrimary else colors.textPrimary
                        )
                    ) {
                        Icon(
                            imageVector = CallTagIcons.MapPin,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = regionLabel,
                            modifier = Modifier.weight(1f),
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    val gpsActive = nearbyLocation != null
                    OutlinedButton(
                        onClick = onToggleLocation,
                        enabled = !locationLoading,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(CallTagRadius.pill),
                        contentPadding = PaddingValues(horizontal = CallTagSpacing.sm),
                        border = BorderStroke(
                            1.dp,
                            if (gpsActive) colors.brandPrimary else colors.brandPrimary.copy(alpha = 0.5f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (gpsActive) colors.brandContainer else colors.surfaceCard,
                            contentColor = colors.brandPrimary
                        )
                    ) {
                        Icon(
                            imageVector = CallTagIcons.Crosshair,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = when {
                                locationLoading -> "Mencari…"
                                gpsActive -> "Terdekat aktif"
                                else -> "Terdekat (GPS)"
                            },
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (locationHint.isNotEmpty()) {
                    Text(
                        text = locationHint,
                        color = colors.textSecondary,
                        fontSize = CallTagType.label
                    )
                }

                // Baris 2: Chip horizontal jenis layanan berikon.
                LazyRow(horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                    items(agencyOptions, key = { it.first }) { (typeKey, typeLabel) ->
                        val active = selectedAgencyType == typeKey
                        val chipIcon = when (typeKey.uppercase()) {
                            "DAMKAR" -> CallTagIcons.Flame
                            "POLISI" -> CallTagIcons.Shield
                            "AMBULANS_RS" -> CallTagIcons.MedicalCross
                            "SAR" -> CallTagIcons.Lifebuoy
                            "PLN" -> CallTagIcons.Zap
                            "JASA_MARGA" -> CallTagIcons.Road
                            else -> CallTagIcons.Siren
                        }
                        OutlinedButton(
                            onClick = { onSelectAgencyType(typeKey) },
                            modifier = Modifier.heightIn(min = 42.dp),
                            shape = RoundedCornerShape(CallTagRadius.pill),
                            contentPadding = PaddingValues(horizontal = CallTagSpacing.sm, vertical = 6.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) colors.brandSolid else colors.borderSubtle
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) colors.brandSolid else colors.surfaceCard,
                                contentColor = if (active) colors.onBrand else colors.textPrimary
                            )
                        ) {
                            Icon(
                                imageVector = chipIcon,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = typeLabel,
                                fontSize = CallTagType.label,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${orderedDirectory.size} posko ditemukan",
                        color = colors.textSecondary,
                        fontSize = CallTagType.label
                    )
                    if (hasAnyFilter) {
                        TextButton(
                            onClick = onResetFilters,
                            contentPadding = PaddingValues(horizontal = CallTagSpacing.xs, vertical = 0.dp)
                        ) {
                            Text(
                                text = "Reset filter",
                                color = colors.brandPrimary,
                                fontSize = CallTagType.label,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        if (orderedDirectory.isEmpty()) {
            item {
                EmptyDirectoryCard(
                    onResetFilter = if (hasAnyFilter) onResetFilters else null
                )
            }
        } else {
            items(orderedDirectory, key = { it.code }) { localContact ->
                LocalEmergencyAgencyCard(
                    contact = localContact,
                    distanceKm = distances[localContact.code],
                    onDialLocal = { onDialNumber(localContact.primaryPhone) },
                    onDialSecondary = { onDialNumber(localContact.secondaryPhone) },
                    onOpenWhatsApp = { onOpenWhatsApp(localContact) },
                    onOpenMap = { onOpenMap(localContact) }
                )
            }
        }
    }
}

@Composable
private fun RegionFilterDialog(
    selectedProvince: String,
    selectedCity: String,
    provinceOptions: List<Pair<String, String>>,
    cityOptions: List<Pair<String, String>>,
    onProvinceSelected: (String) -> Unit,
    onCitySelected: (String) -> Unit,
    onResetRegion: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CallTagDesign.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceCard,
        title = {
            Text(
                text = "Filter Wilayah",
                color = colors.textPrimary,
                fontSize = CallTagType.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
                DirectoryFilter("Provinsi", selectedProvince, provinceOptions, onProvinceSelected)
                DirectoryFilter("Kota/Kabupaten", selectedCity, cityOptions, onCitySelected)
            }
        },
        dismissButton = {
            TextButton(onClick = onResetRegion) {
                Text("Reset", color = colors.textSecondary, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brandSolid,
                    contentColor = colors.onBrand
                )
            ) {
                Text("Selesai", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun VerifiedDirectoryTab(
    verifiedDirectory: List<CachedVerifiedNumber>,
    verifiedFilter: String,
    verifiedQuery: String,
    onFilterChange: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onDialNumber: (String) -> Unit
) {
    val colors = CallTagDesign.colors
    val trimmedVerifiedQuery = verifiedQuery.trim()
    val queryDigits = trimmedVerifiedQuery.filter { it.isDigit() }
    val displayedVerified = when (verifiedFilter) {
        "CAMPUS" -> verifiedDirectory.filter { it.kind == "CAMPUS" }
        "OFFICIAL" -> verifiedDirectory.filter { it.kind == "OFFICIAL" || it.kind == "PUBLIC_SERVICE" }
        "BUSINESS" -> verifiedDirectory.filter { it.kind == "BUSINESS" }
        else -> verifiedDirectory.sortedWith(
            compareByDescending<CachedVerifiedNumber> { it.kind == "CAMPUS" }.thenBy { it.displayLabel }
        )
    }.filter { item ->
        if (trimmedVerifiedQuery.isEmpty()) true
        else item.displayLabel.contains(trimmedVerifiedQuery, ignoreCase = true) ||
            item.phoneE164.contains(trimmedVerifiedQuery, ignoreCase = true) ||
            (queryDigits.isNotEmpty() && item.phoneE164.filter { it.isDigit() }.contains(queryDigits))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = CallTagSpacing.md,
            end = CallTagSpacing.md,
            top = CallTagSpacing.md,
            bottom = CallTagSpacing.xxl
        ),
        verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                Text(
                    text = "Direktori Nomor Resmi (${verifiedDirectory.size})",
                    color = colors.textPrimary,
                    fontSize = CallTagType.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Nomor terverifikasi Bank, OJK, Ekspedisi, Instansi Publik, dan Institusi.",
                    color = colors.textSecondary,
                    fontSize = CallTagType.bodySmall
                )
                OutlinedTextField(
                    value = verifiedQuery,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(CallTagRadius.pill),
                    placeholder = { Text("Cari BCA, OJK, JNE, atau nomor…", fontSize = CallTagType.bodySmall) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.textSecondary) },
                    trailingIcon = {
                        if (verifiedQuery.isNotBlank()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Hapus pencarian", tint = colors.textSecondary)
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceCard,
                        unfocusedContainerColor = colors.surfaceCard,
                        focusedBorderColor = colors.brandPrimary,
                        unfocusedBorderColor = colors.borderSubtle
                    )
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                    items(
                        listOf(
                            "CAMPUS_FIRST" to "Semua (${verifiedDirectory.size})",
                            "CAMPUS" to "Institusi (${verifiedDirectory.count { it.kind == "CAMPUS" }})",
                            "OFFICIAL" to "Instansi/Publik (${verifiedDirectory.count { it.kind == "OFFICIAL" || it.kind == "PUBLIC_SERVICE" }})",
                            "BUSINESS" to "Bank/Kurir (${verifiedDirectory.count { it.kind == "BUSINESS" }})"
                        ),
                        key = { it.first }
                    ) { (key, label) ->
                        val active = verifiedFilter == key
                        OutlinedButton(
                            onClick = { onFilterChange(key) },
                            modifier = Modifier.heightIn(min = 42.dp),
                            shape = RoundedCornerShape(CallTagRadius.pill),
                            contentPadding = PaddingValues(horizontal = CallTagSpacing.sm, vertical = 6.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) colors.brandSolid else colors.borderSubtle
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) colors.brandSolid else colors.surfaceCard,
                                contentColor = if (active) colors.onBrand else colors.textPrimary
                            )
                        ) {
                            Text(label, fontSize = CallTagType.label, fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (displayedVerified.isEmpty()) {
            item {
                val emptyText = when {
                    verifiedDirectory.isEmpty() -> "Daftar nomor resmi sedang disinkronkan."
                    trimmedVerifiedQuery.isNotEmpty() -> "Tidak ada nomor resmi yang cocok dengan \"$trimmedVerifiedQuery\"."
                    verifiedFilter == "CAMPUS" -> "Belum ada nomor institusi yang ditambahkan admin."
                    else -> "Belum ada entri untuk kategori ini."
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle)
                ) {
                    Text(
                        text = emptyText,
                        modifier = Modifier.padding(CallTagSpacing.md),
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                }
            }
        } else {
            items(displayedVerified, key = { "ver_${it.phoneE164}" }) { v ->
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
                            icon = CallTagIcons.ShieldCheck,
                            tint = colors.brandPrimary,
                            containerColor = colors.brandContainer,
                            size = 42.dp,
                            iconSize = 20.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(v.displayLabel, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = CallTagType.body)
                            Text(v.phoneE164, style = CallTagDesign.monoStyle(fontSize = 14.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold))
                            val kindLabel = when (v.kind) {
                                "CAMPUS" -> "Institusi & Pendidikan"
                                "OFFICIAL" -> "Instansi Resmi"
                                "PUBLIC_SERVICE" -> "Layanan Publik"
                                "BUSINESS" -> "Bisnis Resmi"
                                else -> "Terverifikasi"
                            }
                            StatusPill(
                                text = kindLabel,
                                fg = colors.brandPrimary,
                                bg = colors.brandContainer
                            )
                        }
                        Surface(
                            onClick = { onDialNumber(v.phoneE164) },
                            shape = CircleShape,
                            color = colors.brandContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = "Telepon ${v.displayLabel}",
                                    tint = colors.brandPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Hero card 112 (Darurat Terpadu) penuh dengan tombol panggil bulat putih.
 */
@Composable
private fun NationalHotlineHeroCard(
    contact: EmergencyContact,
    onClick: () -> Unit
) {
    val colors = CallTagDesign.colors
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp),
        shape = RoundedCornerShape(CallTagRadius.xl),
        color = colors.dangerSolid
    ) {
        HeroBannerSurface(
            containerColor = colors.dangerSolid,
            padding = CallTagSpacing.md
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.md)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = CallTagIcons.Siren,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.shortCode,
                        style = CallTagDesign.monoStyle(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    )
                    Text(
                        text = "Darurat Terpadu",
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = CallTagType.body,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = "Telepon 112",
                        tint = colors.dangerSolid,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/**
 * Tombol nomor darurat nasional berikon khas dalam grid 2 kolom.
 */
@Composable
private fun NationalHotlineButton(
    contact: EmergencyContact,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CallTagDesign.colors
    val isUrgentRed = contact.shortCode in listOf("112", "113", "119")
    val bgColor = if (isUrgentRed) colors.dangerSolid else colors.surfaceCard
    val fgColor = if (isUrgentRed) Color.White else colors.textPrimary
    val iconTint = if (isUrgentRed) Color.White else colors.brandPrimary
    val iconContainer = if (isUrgentRed) Color.Black.copy(alpha = 0.18f) else colors.brandContainer
    val serviceIcon = when (contact.shortCode) {
        "110" -> CallTagIcons.Shield
        "113" -> CallTagIcons.Flame
        "115" -> CallTagIcons.Lifebuoy
        "119" -> CallTagIcons.MedicalCross
        "123" -> CallTagIcons.Zap
        "14080" -> CallTagIcons.Road
        else -> CallTagIcons.Siren
    }
    val shortTitle = when (contact.shortCode) {
        "112" -> "Darurat Terpadu"
        "110" -> "Kepolisian"
        "113" -> "Damkar"
        "119" -> "Ambulans"
        "115" -> "SAR / Bencana"
        "123" -> "Gangguan PLN"
        "14080" -> "Jalan tol"
        else -> contact.name.substringBefore("(").trim()
    }

    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 68.dp),
        shape = RoundedCornerShape(CallTagRadius.lg),
        color = bgColor,
        border = if (isUrgentRed) null else BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
        ) {
            TonalIconBox(
                icon = serviceIcon,
                tint = iconTint,
                containerColor = iconContainer,
                size = 38.dp,
                iconSize = 19.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (contact.shortCode == "119") "118/119" else contact.shortCode,
                    style = CallTagDesign.monoStyle(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = fgColor
                    ),
                    maxLines = 1
                )
                Text(
                    text = shortTitle,
                    color = fgColor.copy(alpha = if (isUrgentRed) 0.92f else 0.72f),
                    fontSize = CallTagType.caption,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DirectoryFilter(
    label: String,
    selected: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit
) {
    val colors = CallTagDesign.colors
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: selected

    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action),
            shape = RoundedCornerShape(CallTagRadius.md)
        ) {
            Text("$label: $selectedLabel", modifier = Modifier.weight(1f), color = colors.textPrimary)
            Spacer(Modifier.width(CallTagSpacing.xs))
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = colors.textSecondary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (key, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        expanded = false
                        onSelected(key)
                    },
                    modifier = Modifier.heightIn(min = CallTagTouch.action)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalEmergencyAgencyCard(
    contact: EmergencyContact,
    distanceKm: Double?,
    onDialLocal: () -> Unit,
    onDialSecondary: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onOpenMap: () -> Unit
) {
    val colors = CallTagDesign.colors
    var detailsExpanded by rememberSaveable(contact.code) { mutableStateOf(false) }
    val agencyIsDamkar = contact.agencyType.equals("DAMKAR", ignoreCase = true)
    val (badgeColor, badgeContainer, agencyLabel) = when (contact.agencyType.uppercase()) {
        "DAMKAR" -> Triple(colors.dangerScam, colors.dangerScamContainer, "Damkar")
        "POLISI" -> Triple(colors.brandPrimary, colors.brandContainer, "Kepolisian")
        "AMBULANS_RS" -> Triple(colors.cleanEmerald, colors.cleanEmeraldContainer, "IGD & Ambulans")
        else -> Triple(colors.brandPrimary, colors.brandContainer, contact.agencyType)
    }

    val capabilitiesList = contact.capabilitiesSummary
        .split("•", ",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val hasSecondaryPhone = contact.secondaryPhone.isNotBlank()
    val hasCoordinates = contact.latitude != null && contact.longitude != null
    val hasExpandableDetails =
        contact.address.isNotBlank() ||
            capabilitiesList.isNotEmpty() ||
            hasSecondaryPhone ||
            hasCoordinates

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.lg),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
        border = BorderStroke(1.dp, colors.borderSubtle),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(CallTagSpacing.md),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
            ) {
                Surface(
                    shape = RoundedCornerShape(CallTagRadius.pill),
                    color = badgeContainer
                ) {
                    Text(
                        text = "$agencyLabel • ${contact.cityRegency}",
                        modifier = Modifier.padding(
                            horizontal = CallTagSpacing.xs,
                            vertical = 4.dp
                        ),
                        color = badgeColor,
                        fontSize = CallTagType.caption,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = if (contact.is24Hours) "Siaga 24 jam" else "Jam kerja",
                    color = if (contact.is24Hours) colors.cleanEmerald else colors.textSecondary,
                    fontSize = CallTagType.caption,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )

                if (distanceKm != null) {
                    Text(
                        text = String.format(Locale.forLanguageTag("id-ID"), "• %.1f km", distanceKm),
                        color = colors.brandPrimary,
                        fontSize = CallTagType.caption,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = contact.name,
                    color = colors.textPrimary,
                    fontSize = CallTagType.title,
                    fontWeight = FontWeight.Bold
                )
                if (contact.primaryPhone.isNotBlank()) {
                    Text(
                        text = contact.primaryPhone,
                        style = CallTagDesign.monoStyle(
                            fontSize = CallTagType.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
            ) {
                Button(
                    onClick = onDialLocal,
                    enabled = contact.primaryPhone.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = CallTagTouch.action),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (agencyIsDamkar) colors.dangerSolid else colors.brandSolid,
                        contentColor = if (agencyIsDamkar) Color.White else colors.onBrand
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(CallTagSpacing.xxs))
                    Text(
                        text = "Telepon",
                        fontSize = CallTagType.label,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (contact.whatsappNumber.isNotBlank()) {
                    OutlinedButton(
                        onClick = onOpenWhatsApp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = CallTagTouch.action),
                        shape = RoundedCornerShape(CallTagRadius.md),
                        border = BorderStroke(1.dp, colors.cleanEmerald)
                    ) {
                        Icon(
                            imageVector = CallTagIcons.MessageCircle,
                            contentDescription = null,
                            tint = colors.cleanEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(CallTagSpacing.xxs))
                        Text(
                            text = "WhatsApp",
                            color = colors.cleanEmerald,
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (hasExpandableDetails) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CallTagRadius.sm))
                        .clickable { detailsExpanded = !detailsExpanded },
                    shape = RoundedCornerShape(CallTagRadius.sm),
                    color = colors.surfaceSubtle
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = if (detailsExpanded) "Sembunyikan detail" else "Detail, alamat & peta",
                            color = colors.textPrimary,
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.width(CallTagSpacing.xxs))
                        Icon(
                            imageVector = if (detailsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (detailsExpanded && hasExpandableDetails) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CallTagRadius.md))
                        .background(colors.surfaceSubtle)
                        .padding(CallTagSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                ) {
                    if (hasSecondaryPhone) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Cadangan: ${contact.secondaryPhone}",
                                style = CallTagDesign.monoStyle(
                                    fontSize = CallTagType.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                            )
                        }
                    }
                    if (contact.address.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            Icon(
                                imageVector = CallTagIcons.MapPin,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(15.dp).padding(top = 2.dp)
                            )
                            Text(
                                text = contact.address,
                                color = colors.textSecondary,
                                fontSize = CallTagType.label
                            )
                        }
                    }
                    if (capabilitiesList.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            capabilitiesList.forEach { cap ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(CallTagRadius.sm),
                                    color = colors.surfaceCard
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = CallTagSpacing.xs, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                                    ) {
                                        Icon(
                                            imageVector = CallTagIcons.Check,
                                            contentDescription = null,
                                            tint = colors.brandPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = cap,
                                            color = colors.textPrimary,
                                            fontSize = CallTagType.caption,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (hasSecondaryPhone || hasCoordinates) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                        ) {
                            if (hasSecondaryPhone) {
                                OutlinedButton(
                                    onClick = onDialSecondary,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(CallTagRadius.md)
                                ) {
                                    Text(
                                        text = "Nomor cadangan",
                                        color = colors.textPrimary,
                                        fontSize = CallTagType.label,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            if (hasCoordinates) {
                                OutlinedButton(
                                    onClick = onOpenMap,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(CallTagRadius.md),
                                    border = BorderStroke(1.dp, colors.brandPrimary)
                                ) {
                                    Icon(
                                        imageVector = CallTagIcons.MapPin,
                                        contentDescription = null,
                                        tint = colors.brandPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(CallTagSpacing.xxs))
                                    Text(
                                        text = "Buka Peta",
                                        color = colors.brandPrimary,
                                        fontSize = CallTagType.label,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDirectoryCard(
    onResetFilter: (() -> Unit)? = null
) {
    val colors = CallTagDesign.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.md),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(CallTagSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
        ) {
            Text(
                text = "Posko tidak ditemukan",
                color = colors.textPrimary,
                fontSize = CallTagType.body,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Coba pilih Semua Wilayah atau Semua Posko.",
                color = colors.textSecondary,
                fontSize = CallTagType.bodySmall
            )
            if (onResetFilter != null) {
                OutlinedButton(
                    onClick = onResetFilter,
                    modifier = Modifier.heightIn(min = CallTagTouch.action),
                    shape = RoundedCornerShape(CallTagRadius.md)
                ) {
                    Text(
                        text = "Reset filter",
                        color = colors.brandPrimary,
                        fontSize = CallTagType.label,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun dialNumber(context: Context, phoneNumber: String) {
    val cleaned = phoneNumber.trim()
    if (cleaned.isEmpty()) return
    runCatching {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Aplikasi telepon tidak tersedia untuk menghubungi $cleaned.", Toast.LENGTH_SHORT).show()
    }
}

private fun openWhatsAppEmergency(
    context: Context,
    whatsappNumber: String,
    template: String,
    location: Location?
) {
    val url = buildWhatsAppEmergencyUrl(
        whatsappNumber = whatsappNumber,
        template = template,
        latitude = location?.latitude,
        longitude = location?.longitude
    )
    if (url == null) {
        Toast.makeText(context, "Nomor WhatsApp posko tidak valid.", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Tidak dapat membuka WhatsApp di perangkat ini.", Toast.LENGTH_SHORT).show()
    }
}

private fun openEmergencyMap(context: Context, contact: EmergencyContact) {
    val geoUri = buildEmergencyGeoUri(contact.latitude, contact.longitude, contact.name)
    if (geoUri == null) {
        Toast.makeText(context, "Koordinat posko belum tersedia.", Toast.LENGTH_SHORT).show()
        return
    }
    val openedGeo = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(geoUri)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        })
    }.isSuccess
    if (!openedGeo) {
        val webUrl = String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", contact.latitude, contact.longitude)
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            })
        }.onFailure {
            Toast.makeText(context, "Aplikasi peta tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
        }
    }
}


private fun directoryOptions(values: List<String>, defaultLabel: String): List<Pair<String, String>> =
    listOf("" to defaultLabel) + values.filter { it.isNotBlank() }.distinct().sorted().map { it to it }

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

private const val FRESH_LOCATION_MAX_AGE_MS = 5L * 60L * 1000L

@SuppressLint("MissingPermission")
private suspend fun currentEmergencyLocation(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    val precise = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val providers = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        .filter { (precise || it != LocationManager.GPS_PROVIDER) && it in manager.getProviders(true) }

    val nowMs = System.currentTimeMillis()
    val lastKnownCandidates = providers.mapNotNull { provider ->
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
    }
    val freshLastKnown = lastKnownCandidates
        .filter { (nowMs - it.time) in 0L..FRESH_LOCATION_MAX_AGE_MS }
        .maxByOrNull { it.time }
    if (freshLastKnown != null) return freshLastKnown

    for (provider in providers) {
        val found = withTimeoutOrNull(4_000) {
            suspendCancellableCoroutine<Location?> { continuation ->
                val signal = CancellationSignal()
                continuation.invokeOnCancellation { signal.cancel() }
                try {
                    LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
                        continuation.resume(it)
                    }
                } catch (_: SecurityException) {
                    continuation.resume(null)
                } catch (_: IllegalArgumentException) {
                    continuation.resume(null)
                }
            }
        }
        if (found != null) return found
    }
    return lastKnownCandidates.maxByOrNull { it.time }
}
