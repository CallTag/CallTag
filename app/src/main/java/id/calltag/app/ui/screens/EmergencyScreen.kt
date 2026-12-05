package id.calltag.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import id.calltag.app.data.local.entity.EmergencyContact
import id.calltag.app.ui.components.ScreenIntro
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
 * Layar direktori darurat: panggilan cepat nasional, filter posko daerah, dan daftar posko.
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
    var verifiedFilter by remember { mutableStateOf("CAMPUS_FIRST") }
    var verifiedQuery by remember { mutableStateOf("") }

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
            ScreenIntro(
                eyebrow = "Direktori darurat",
                title = "Bantuan saat dibutuhkan.",
                description = "Pilih layanan untuk membuka nomor di aplikasi telepon."
            )
        }

        // 1. Panggilan cepat nomor darurat nasional.
        item {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                nationalNumbers.firstOrNull { it.shortCode == "112" }?.let { contact ->
                    NationalHotlineButton(
                        contact = contact,
                        onClick = { dialNumber(context, contact.primaryPhone) },
                        modifier = Modifier.fillMaxWidth(),
                        prominent = true
                    )
                }
                nationalNumbers.filterNot { it.shortCode == "112" }.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
                    ) {
                        rowItems.forEach { contact ->
                            NationalHotlineButton(
                                contact = contact,
                                onClick = { dialNumber(context, contact.primaryPhone) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) Box(modifier = Modifier.weight(1f))
                    }
                }
                // Lencana status offline — direktori tetap bisa dibaca tanpa internet.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = colors.brandPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Direktori tersedia offline",
                        color = colors.textSecondary,
                        fontSize = CallTagType.label
                    )
                }
            }
        }

        // 2. Filter posko daerah (Damkar, Kepolisian, IGD RS).
        item {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)) {
                Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                    Text(
                        text = "Cari posko daerah",
                        color = colors.textPrimary,
                        fontSize = CallTagType.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Telepon atau WhatsApp layanan di kota Anda.",
                        color = colors.textSecondary,
                        fontSize = CallTagType.bodySmall
                    )
                }
                DirectoryFilter("Provinsi", selectedProvince, provinceOptions) { province ->
                    viewModel.setEmergencyFilter(province, "", selectedAgencyType)
                }
                DirectoryFilter("Kota/Kabupaten", selectedCity, cityOptions) { city ->
                    viewModel.setEmergencyFilter(selectedProvince, city, selectedAgencyType)
                }
                DirectoryFilter("Jenis layanan", selectedAgencyType, agencyOptions) { type ->
                    viewModel.setEmergencyFilter(selectedProvince, selectedCity, type)
                }
                OutlinedButton(
                    onClick = {
                        if (nearbyLocation != null) {
                            nearbyLocation = null
                        } else if (hasLocationPermission(context)) {
                            findLocation()
                        } else {
                            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }
                    },
                    enabled = !locationLoading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = CallTagTouch.action)
                ) {
                    Text(when {
                        locationLoading -> "Mencari lokasi…"
                        nearbyLocation != null -> "Matikan urutan jarak"
                        else -> "Urutkan dari lokasi saya"
                    })
                }
                val locationHint = when {
                    locationMessage.isNotEmpty() -> locationMessage
                    nearbyLocation != null && distances.isEmpty() -> "Posko pada filter ini belum punya koordinat. Koordinat GPS tetap dilampirkan di pesan WhatsApp."
                    nearbyLocation != null -> "Diurutkan berdasarkan jarak garis lurus. Koordinat GPS otomatis dilampirkan di pesan WhatsApp."
                    else -> ""
                }
                if (locationHint.isNotEmpty()) {
                    Text(locationHint, color = colors.textSecondary, fontSize = CallTagType.label)
                }
                Text(
                    text = "${localDirectory.size} posko dalam direktori",
                    color = colors.textSecondary,
                    fontSize = CallTagType.label
                )
            }
        }

        // 3. Daftar posko daerah.
        if (localDirectory.isEmpty()) {
            item { EmptyDirectoryCard() }
        } else {
            items(orderedDirectory, key = { it.code }) { localContact ->
                LocalEmergencyAgencyCard(
                    contact = localContact,
                    distanceKm = distances[localContact.code],
                    onDialLocal = { dialNumber(context, localContact.primaryPhone) },
                    onDialSecondary = { dialNumber(context, localContact.secondaryPhone) },
                    onOpenWhatsApp = {
                        openWhatsAppEmergency(
                            context = context,
                            whatsappNumber = localContact.whatsappNumber,
                            template = localContact.whatsappTemplate,
                            location = nearbyLocation
                        )
                    },
                    onOpenMap = { openEmergencyMap(context, localContact) }
                )
            }
        }

        // 4. Layanan Resmi & Kampus Terverifikasi (offline cache + backend).
        item {
            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                Text(
                    text = "Layanan Resmi & Kampus (${verifiedDirectory.size})",
                    color = colors.textPrimary,
                    fontSize = CallTagType.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Nomor terverifikasi Bank, OJK, Ekspedisi, dan Layanan Kampus.",
                    color = colors.textSecondary,
                    fontSize = CallTagType.bodySmall
                )
                OutlinedTextField(
                    value = verifiedQuery,
                    onValueChange = { verifiedQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(CallTagRadius.md),
                    placeholder = { Text("Cari BCA, JNE, BAAK, atau nomor…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.textSecondary) },
                    trailingIcon = {
                        if (verifiedQuery.isNotBlank()) {
                            IconButton(onClick = { verifiedQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Hapus pencarian", tint = colors.textSecondary)
                            }
                        }
                    }
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)) {
                    items(
                        listOf(
                            "CAMPUS_FIRST" to "Semua (${verifiedDirectory.size})",
                            "CAMPUS" to "Kampus (${verifiedDirectory.count { it.kind == "CAMPUS" }})",
                            "OFFICIAL" to "Instansi/Publik (${verifiedDirectory.count { it.kind == "OFFICIAL" || it.kind == "PUBLIC_SERVICE" }})",
                            "BUSINESS" to "Bank/Kurir (${verifiedDirectory.count { it.kind == "BUSINESS" }})"
                        )
                    ) { (key, label) ->
                        val active = verifiedFilter == key
                        OutlinedButton(
                            onClick = { verifiedFilter = key },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) colors.brandContainer else Color.Transparent,
                                contentColor = if (active) colors.brandPrimary else colors.textSecondary
                            )
                        ) { Text(label, fontSize = CallTagType.label, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }

        val trimmedVerifiedQuery = verifiedQuery.trim()
        val queryDigits = trimmedVerifiedQuery.filter { it.isDigit() }
        val displayedVerified = when (verifiedFilter) {
            "CAMPUS" -> verifiedDirectory.filter { it.kind == "CAMPUS" }
            "OFFICIAL" -> verifiedDirectory.filter { it.kind == "OFFICIAL" || it.kind == "PUBLIC_SERVICE" }
            "BUSINESS" -> verifiedDirectory.filter { it.kind == "BUSINESS" }
            else -> verifiedDirectory.sortedWith(compareByDescending<id.calltag.app.data.local.entity.CachedVerifiedNumber> { it.kind == "CAMPUS" }.thenBy { it.displayLabel })
        }.filter { item ->
            if (trimmedVerifiedQuery.isEmpty()) true
            else item.displayLabel.contains(trimmedVerifiedQuery, ignoreCase = true) ||
                item.phoneE164.contains(trimmedVerifiedQuery, ignoreCase = true) ||
                (queryDigits.isNotEmpty() && item.phoneE164.filter { it.isDigit() }.contains(queryDigits))
        }
        if (displayedVerified.isEmpty()) {
            item {
                val emptyText = when {
                    verifiedDirectory.isEmpty() -> "Daftar nomor resmi sedang disinkronkan."
                    trimmedVerifiedQuery.isNotEmpty() -> "Tidak ada layanan resmi/kampus yang cocok dengan \"$trimmedVerifiedQuery\"."
                    verifiedFilter == "CAMPUS" -> "Belum ada nomor kampus yang ditambahkan admin."
                    else -> "Belum ada entri untuk kategori ini."
                }
                Text(
                    text = emptyText,
                    color = colors.textSecondary,
                    fontSize = CallTagType.bodySmall
                )
            }
        } else {
            items(displayedVerified, key = { "ver_${it.phoneE164}" }) { v ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CallTagRadius.md),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(CallTagSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(v.displayLabel, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = CallTagType.body)
                            Text(v.phoneE164, style = CallTagDesign.monoStyle(fontSize = 13.sp, color = colors.textSecondary, fontWeight = FontWeight.SemiBold))
                            val kindLabel = when (v.kind) {
                                "CAMPUS" -> "Layanan Kampus"
                                "OFFICIAL" -> "Instansi Resmi"
                                "PUBLIC_SERVICE" -> "Layanan Publik"
                                "BUSINESS" -> "Bisnis Resmi"
                                else -> "Terverifikasi"
                            }
                            Text(kindLabel, color = colors.brandPrimary, fontSize = CallTagType.label, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = { dialNumber(context, v.phoneE164) }) {
                            Icon(Icons.Default.Call, contentDescription = "Telepon", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tombol nomor darurat nasional. Tinggi minimal 64dp sesuai `DESIGN.md` Bagian 4
 * agar mudah ditekan ibu jari dalam kondisi panik. Nomor tampil monospace besar.
 */
@Composable
private fun NationalHotlineButton(
    contact: EmergencyContact,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false
) {
    val colors = CallTagDesign.colors
    val isUrgentRed = contact.shortCode in listOf("112", "113", "119")
    // Latar tombol memakai token *Solid, bukan warna teks semantik: warna teks
    // dibuat terang di mode gelap agar terbaca, sehingga tidak layak jadi latar.
    val bgColor = if (isUrgentRed) colors.dangerSolid else colors.surfaceCard
    val fgColor = if (isUrgentRed) Color.White else colors.textPrimary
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

    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = CallTagTouch.emergency),
        shape = RoundedCornerShape(CallTagRadius.md),
        border = if (isUrgentRed) null else BorderStroke(1.dp, colors.borderSubtle),
        contentPadding = PaddingValues(
            horizontal = CallTagSpacing.sm,
            vertical = CallTagSpacing.xs
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = bgColor,
            contentColor = fgColor
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (contact.shortCode == "119") "118/119" else contact.shortCode,
                    style = CallTagDesign.monoStyle(
                        fontSize = if (prominent) 30.sp else 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = fgColor
                    )
                )
                Text(
                    text = shortTitle,
                    color = fgColor.copy(alpha = 0.92f),
                    fontSize = if (prominent) CallTagType.body else CallTagType.label,
                    fontWeight = FontWeight.Medium
                )
            }
            Icon(
                imageVector = Icons.Default.Call,
                contentDescription = null,
                tint = fgColor.copy(alpha = 0.9f),
                modifier = Modifier.size(if (prominent) 26.dp else 18.dp)
            )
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

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CallTagRadius.lg),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceCard),
        border = BorderStroke(1.dp, colors.borderSubtle),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(CallTagSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm)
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
                    fontWeight = FontWeight.SemiBold
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(CallTagSpacing.xxs)) {
                Text(
                    text = contact.name,
                    color = colors.textPrimary,
                    fontSize = CallTagType.title,
                    fontWeight = FontWeight.Bold
                )
                if (distanceKm != null) {
                    Text(
                        text = String.format(Locale.forLanguageTag("id-ID"), "Sekitar %.1f km", distanceKm),
                        color = colors.textSecondary,
                        fontSize = CallTagType.label
                    )
                }
                if (contact.primaryPhone.isNotBlank()) {
                    val phoneSummary = if (contact.secondaryPhone.isNotBlank()) {
                        "${contact.primaryPhone}  •  ${contact.secondaryPhone}"
                    } else {
                        contact.primaryPhone
                    }
                    Text(
                        text = phoneSummary,
                        style = CallTagDesign.monoStyle(
                            fontSize = CallTagType.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                    )
                }
                if (contact.address.isNotBlank()) {
                    Text(
                        text = contact.address,
                        color = colors.textSecondary,
                        fontSize = CallTagType.label
                    )
                }
            }

            if (capabilitiesList.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    capabilitiesList.forEach { cap ->
                        Surface(
                            shape = RoundedCornerShape(CallTagRadius.sm),
                            color = colors.surfaceSubtle
                        ) {
                            Text(
                                text = cap,
                                modifier = Modifier.padding(
                                    horizontal = CallTagSpacing.xs,
                                    vertical = 4.dp
                                ),
                                color = colors.textSecondary,
                                fontSize = CallTagType.caption,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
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
                        Text(
                            text = "WhatsApp",
                            color = colors.cleanEmerald,
                            fontSize = CallTagType.label,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            val hasSecondaryPhone = contact.secondaryPhone.isNotBlank()
            val hasCoordinates = contact.latitude != null && contact.longitude != null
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
                                .heightIn(min = CallTagTouch.action),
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
                                .heightIn(min = CallTagTouch.action),
                            shape = RoundedCornerShape(CallTagRadius.md)
                        ) {
                            Text(
                                text = "Buka Peta",
                                color = colors.brandPrimary,
                                fontSize = CallTagType.label,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDirectoryCard() {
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
                text = "Posko tidak ditemukan",
                color = colors.textPrimary,
                fontSize = CallTagType.body,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Coba pilih Semua Kota atau Semua Posko.",
                color = colors.textSecondary,
                fontSize = CallTagType.bodySmall
            )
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
