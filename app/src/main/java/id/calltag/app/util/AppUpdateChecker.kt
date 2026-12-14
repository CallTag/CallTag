package id.calltag.app.util

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersion: String,
    val tagName: String,
    val downloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val releaseNotes: String
)

object AppUpdatePolicy {
    const val GITHUB_LATEST_RELEASE_URL = "https://api.github.com/repos/CallTag/CallTag/releases/latest"
    const val FALLBACK_DOWNLOAD_URL = "https://calltag.my.id/#unduh"
    const val REMIND_LATER_COOLDOWN_MS = 24L * 60L * 60L * 1000L

    private val TRUSTED_DOWNLOAD_HOSTS = setOf(
        "calltag.my.id",
        "www.calltag.my.id",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun normalizeVersion(raw: String): String {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        return cleaned.substringBefore('-').substringBefore('+').trim()
    }

    fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
        val normalized = normalizeVersion(raw)
        if (normalized.isEmpty()) return null
        val parts = normalized.split(".")
        if (parts.size !in 2..3) return null
        val major = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val minor = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val patch = if (parts.size == 3) {
            parts[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        } else {
            0
        }
        return Triple(major, minor, patch)
    }

    fun isNewerVersion(currentVersion: String, candidateVersion: String): Boolean {
        val current = parseSemVer(currentVersion) ?: return false
        val candidate = parseSemVer(candidateVersion) ?: return false
        if (candidate.first != current.first) return candidate.first > current.first
        if (candidate.second != current.second) return candidate.second > current.second
        return candidate.third > current.third
    }

    fun isTrustedDownloadUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.rawUserInfo != null) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (host == "github.com") {
            val path = uri.path ?: return false
            return path.startsWith("/CallTag/CallTag/")
        }
        return host in TRUSTED_DOWNLOAD_HOSTS
    }

    fun shouldShowAutoPrompt(
        latestVersion: String,
        currentVersion: String,
        ignoredVersion: String,
        snoozedUntilMs: Long,
        nowMs: Long
    ): Boolean {
        if (!isNewerVersion(currentVersion, latestVersion)) return false
        val normalizedIgnored = normalizeVersion(ignoredVersion)
        val normalizedLatest = normalizeVersion(latestVersion)
        if (normalizedIgnored.isNotEmpty() && normalizedIgnored == normalizedLatest) return false
        if (nowMs < snoozedUntilMs) return false
        return true
    }

    fun parseGitHubReleaseJson(json: String, currentVersion: String): AppUpdateInfo? {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull()
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?: return null

        val isDraft = root.get("draft")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
        val isPrerelease = root.get("prerelease")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
        if (isDraft || isPrerelease) return null

        val rawTag = root.get("tag_name")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val normalizedLatest = normalizeVersion(rawTag)
        if (normalizedLatest.isEmpty() || !isNewerVersion(currentVersion, normalizedLatest)) return null
        val displayTag = if (rawTag.startsWith("v", ignoreCase = true)) "v$normalizedLatest" else "v$normalizedLatest"

        var apkName = ""
        var apkSize = 0L
        var trustedUrl = ""

        val assets = root.getAsJsonArray("assets")
        if (assets != null) {
            for (elem in assets) {
                if (!elem.isJsonObject) continue
                val asset = elem.asJsonObject
                val name = asset.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val candidateUrl = asset.get("browser_download_url")
                    ?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                apkName = name
                apkSize = asset.get("size")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L
                if (isTrustedDownloadUrl(candidateUrl)) {
                    trustedUrl = candidateUrl
                    break
                }
            }
        }

        if (trustedUrl.isEmpty()) {
            val htmlUrl = root.get("html_url")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            trustedUrl = if (isTrustedDownloadUrl(htmlUrl)) htmlUrl else FALLBACK_DOWNLOAD_URL
        }

        val rawBody = root.get("body")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val notes = summarizeReleaseNotes(rawBody)

        return AppUpdateInfo(
            latestVersion = normalizedLatest,
            tagName = displayTag,
            downloadUrl = trustedUrl,
            apkFileName = apkName,
            apkSizeBytes = apkSize,
            releaseNotes = notes
        )
    }

    fun formatApkSizeMb(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.forLanguageTag("id-ID"), "%.1f MB", mb)
    }

    private fun summarizeReleaseNotes(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        val lines = rawBody.lineSequence()
            .map { it.trim().replace(Regex("^#+\\s*"), "") }
            .filter { it.isNotBlank() && !it.startsWith("**Full Changelog**") }
            .take(4)
            .toList()
        val joined = lines.joinToString("\n")
        return if (joined.length > 280) joined.take(277).trimEnd() + "…" else joined
    }
}

object AppUpdateChecker {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchLatestUpdate(currentVersion: String): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(AppUpdatePolicy.GITHUB_LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "CallTag-Android/${AppUpdatePolicy.normalizeVersion(currentVersion)}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) return@use null
                if (!response.isSuccessful) {
                    throw IllegalStateException("Gagal memeriksa pembaruan (HTTP ${response.code}).")
                }
                val body = response.body?.string().orEmpty()
                AppUpdatePolicy.parseGitHubReleaseJson(body, currentVersion)
            }
        }
    }
}

