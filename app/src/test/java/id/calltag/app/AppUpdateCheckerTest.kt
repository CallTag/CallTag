package id.calltag.app

import id.calltag.app.util.AppUpdatePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun isNewerVersion_handlesSemVerNumerically() {
        assertTrue(AppUpdatePolicy.isNewerVersion("1.0.3", "1.0.4"))
        assertTrue(AppUpdatePolicy.isNewerVersion("1.0.3", "v1.1.0"))
        assertTrue(AppUpdatePolicy.isNewerVersion("1.2.0", "1.10.0"))
        assertFalse(AppUpdatePolicy.isNewerVersion("1.0.3", "v1.0.3"))
        assertFalse(AppUpdatePolicy.isNewerVersion("1.1.0", "1.0.9"))
        assertFalse(AppUpdatePolicy.isNewerVersion("1.0.3", "invalid"))
    }

    @Test
    fun isTrustedDownloadUrl_allowsOnlyOfficialHttpsOrigins() {
        assertTrue(
            AppUpdatePolicy.isTrustedDownloadUrl(
                "https://github.com/CallTag/CallTag/releases/download/v1.1.0/CallTag-v1.1.0.apk"
            )
        )
        assertTrue(AppUpdatePolicy.isTrustedDownloadUrl("https://calltag.my.id/#unduh"))
        assertTrue(
            AppUpdatePolicy.isTrustedDownloadUrl(
                "https://release-assets.githubusercontent.com/github-production-release-asset/123/CallTag-v1.1.0.apk"
            )
        )
        assertFalse(AppUpdatePolicy.isTrustedDownloadUrl("http://github.com/CallTag/CallTag/releases"))
        assertFalse(AppUpdatePolicy.isTrustedDownloadUrl("https://github.com/EvilOrg/CallTag/releases/latest"))
        assertFalse(AppUpdatePolicy.isTrustedDownloadUrl("javascript:alert(1)"))
    }

    @Test
    fun shouldShowAutoPrompt_respectsIgnoreVersionAndCooldownButRePromptsOnNewerVersion() {
        val now = 1_000_000_000L
        assertTrue(AppUpdatePolicy.shouldShowAutoPrompt("1.1.0", "1.0.3", "", 0L, now))
        assertFalse(AppUpdatePolicy.shouldShowAutoPrompt("1.1.0", "1.0.3", "v1.1.0", 0L, now))
        // Saat versi lebih baru (1.1.1) terbit, abaikan versi 1.1.0 tidak lagi menyembunyikan popup.
        assertTrue(AppUpdatePolicy.shouldShowAutoPrompt("1.1.1", "1.0.3", "1.1.0", 0L, now))
        assertFalse(AppUpdatePolicy.shouldShowAutoPrompt("1.1.0", "1.0.3", "", now + 60_000L, now))
        assertTrue(AppUpdatePolicy.shouldShowAutoPrompt("1.1.0", "1.0.3", "", now - 1L, now))
    }

    @Test
    fun parseGitHubReleaseJson_extractsApkAssetAndReleaseNotes() {
        val json = """
            {
              "tag_name": "v1.1.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/CallTag/CallTag/releases/tag/v1.1.0",
              "body": "## What's Changed\n* Tambah popup notifikasi pembaruan\n* Perbaikan tampilan darurat\n\n**Full Changelog**: https://github.com/CallTag/CallTag/compare/v1.0.3...v1.1.0",
              "assets": [
                {
                  "name": "CallTag-v1.1.0.aab",
                  "size": 8600000,
                  "browser_download_url": "https://github.com/CallTag/CallTag/releases/download/v1.1.0/CallTag-v1.1.0.aab"
                },
                {
                  "name": "CallTag-v1.1.0.apk",
                  "size": 9112000,
                  "browser_download_url": "https://github.com/CallTag/CallTag/releases/download/v1.1.0/CallTag-v1.1.0.apk"
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdatePolicy.parseGitHubReleaseJson(json, "1.0.3")
        assertNotNull(info)
        assertEquals("1.1.0", info!!.latestVersion)
        assertEquals("v1.1.0", info.tagName)
        assertEquals("CallTag-v1.1.0.apk", info.apkFileName)
        assertEquals(9112000L, info.apkSizeBytes)
        assertEquals(
            "https://github.com/CallTag/CallTag/releases/download/v1.1.0/CallTag-v1.1.0.apk",
            info.downloadUrl
        )
        assertTrue(info.releaseNotes.contains("Tambah popup notifikasi pembaruan"))
        assertFalse(info.releaseNotes.contains("Full Changelog"))

        // Versi sama atau lebih lama mengembalikan null.
        assertNull(AppUpdatePolicy.parseGitHubReleaseJson(json, "1.1.0"))
        assertNull(AppUpdatePolicy.parseGitHubReleaseJson(json, "1.2.0"))
    }

    @Test
    fun parseGitHubReleaseJson_ignoresDraftsAndFallsBackOnUntrustedAssetUrl() {
        val draftJson = """{"tag_name":"v2.0.0","draft":true,"prerelease":false,"assets":[]}"""
        assertNull(AppUpdatePolicy.parseGitHubReleaseJson(draftJson, "1.0.3"))

        val untrustedAssetJson = """
            {
              "tag_name": "v1.1.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/CallTag/CallTag/releases/tag/v1.1.0",
              "assets": [
                {
                  "name": "CallTag-v1.1.0.apk",
                  "size": 9000000,
                  "browser_download_url": "https://evil.example/CallTag.apk"
                }
              ]
            }
        """.trimIndent()
        val info = AppUpdatePolicy.parseGitHubReleaseJson(untrustedAssetJson, "1.0.3")
        assertNotNull(info)
        assertEquals("https://github.com/CallTag/CallTag/releases/tag/v1.1.0", info!!.downloadUrl)
    }
}

