package id.calltag.app.util

import android.content.Context
import android.content.Intent
import android.widget.Toast

const val INVITE_DOWNLOAD_URL = "https://calltag.github.io/#unduh"

fun buildInviteShareText(): String =
    "Yuk pakai CallTag bareng biar nomor teman kelas & dosen langsung ketahuan pas nelpon, plus ada fitur Anti Asal Nelpon & Mode Fokus Kuliah!\n\n" +
        "Gratis tanpa iklan & semua tag terbuka. Unduh APK Android di: $INVITE_DOWNLOAD_URL"

fun shareCallTagInvite(context: Context) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Ajak pakai CallTag Android")
        putExtra(Intent.EXTRA_TEXT, buildInviteShareText())
    }
    runCatching {
        context.startActivity(Intent.createChooser(shareIntent, "Ajak teman pakai CallTag"))
    }.onFailure {
        Toast.makeText(context, "Tidak ada aplikasi untuk membagikan tautan ini.", Toast.LENGTH_SHORT).show()
    }
}

