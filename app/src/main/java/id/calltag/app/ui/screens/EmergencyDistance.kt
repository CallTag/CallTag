package id.calltag.app.ui.screens

import id.calltag.app.data.local.entity.EmergencyContact
import id.calltag.app.util.PhoneNormalizer
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal fun EmergencyContact.distanceKmFrom(latitude: Double, longitude: Double): Double? {
    val targetLatitude = this.latitude ?: return null
    val targetLongitude = this.longitude ?: return null
    val latitudeDelta = Math.toRadians(targetLatitude - latitude)
    val longitudeDelta = Math.toRadians(targetLongitude - longitude)
    val chord = sin(latitudeDelta / 2) * sin(latitudeDelta / 2) +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(targetLatitude)) *
        sin(longitudeDelta / 2) * sin(longitudeDelta / 2)
    return 2 * 6371.0 * asin(sqrt(chord.coerceIn(0.0, 1.0)))
}

internal fun buildWhatsAppEmergencyUrl(
    whatsappNumber: String,
    template: String,
    latitude: Double? = null,
    longitude: Double? = null
): String? {
    val baseUrl = PhoneNormalizer.whatsAppUrl(whatsappNumber) ?: return null
    val baseMessage = template.trim().ifBlank {
        "Halo Petugas Darurat, saya membutuhkan bantuan darurat di lokasi:"
    }
    val fullMessage = if (latitude != null && longitude != null) {
        val coords = String.format(Locale.US, "%.6f,%.6f", latitude, longitude)
        "$baseMessage https://maps.google.com/?q=$coords"
    } else {
        "$baseMessage "
    }
    val encoded = URLEncoder.encode(fullMessage, StandardCharsets.UTF_8.name()).replace("+", "%20")
    return "$baseUrl?text=$encoded"
}

internal fun buildEmergencyGeoUri(
    latitude: Double?,
    longitude: Double?,
    label: String
): String? {
    if (latitude == null || longitude == null) return null
    val coords = String.format(Locale.US, "%.6f,%.6f", latitude, longitude)
    val encodedLabel = URLEncoder.encode(label.trim().ifBlank { "Posko Darurat" }, StandardCharsets.UTF_8.name())
        .replace("+", "%20")
    return "geo:$coords?q=$coords($encodedLabel)"
}
