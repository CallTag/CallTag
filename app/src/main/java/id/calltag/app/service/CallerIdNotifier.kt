package id.calltag.app.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import id.calltag.app.util.PhoneNormalizer
import id.calltag.app.MainActivity
import id.calltag.app.R
import id.calltag.app.data.local.entity.CachedPhoneTag

/**
 * Menampilkan Heads-Up Notification berprioritas tinggi serta Overlay Caller ID di layar
 * saat CallTagScreeningService mendeteksi nomor mencurigakan, spam, atau scam.
 */
object CallerIdNotifier {

    const val CHANNEL_ID_CALLER_ALERT = "calltag_high_priority_caller_id"
    private const val NOTIFICATION_ID_BASE = 7000
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeOverlayView: View? = null
    private var activeDismissRunnable: Runnable? = null

    private fun Context.dpToPx(dp: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics).toInt()

    private fun Context.statusBarHeightPx(): Int {
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else dpToPx(28f)
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID_CALLER_ALERT,
                context.getString(R.string.notification_channel_caller_id),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                enableLights(true)
                lightColor = Color.RED
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showCallerAlert(
        context: Context,
        phoneTag: CachedPhoneTag,
        wasAutoBlocked: Boolean,
        showNotification: Boolean,
        screeningReason: ScreeningReason? = null
    ) {
        if (!showNotification) return
        ensureNotificationChannel(context)
        showHeadsUpNotification(context, phoneTag, wasAutoBlocked, screeningReason)
        if (Settings.canDrawOverlays(context)) {
            showOverlayBanner(context, phoneTag, wasAutoBlocked, screeningReason)
        }
    }

    private fun showHeadsUpNotification(
        context: Context,
        phoneTag: CachedPhoneTag,
        wasAutoBlocked: Boolean,
        screeningReason: ScreeningReason?
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("screened_phone", phoneTag.phoneE164)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            phoneTag.phoneE164.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isVerified = !phoneTag.verifiedLabel.isNullOrBlank()
        val isCommunityClean = !isVerified && phoneTag.reputationLevel.equals("CLEAN", ignoreCase = true)
        val statusPrefix = when {
            isVerified -> "TERVERIFIKASI RESMI"
            screeningReason == ScreeningReason.UNSAVED_BLOCKED -> "DITOLAK (NOMOR BELUM DISIMPAN)"
            screeningReason == ScreeningReason.UNSAVED_SILENCED -> "DISENYAPKAN (NOMOR BELUM DISIMPAN)"
            screeningReason == ScreeningReason.REPEAT_CALLER_BYPASS -> "PANGGILAN BERULANG DILOLOSKAN"
            screeningReason == ScreeningReason.COURIER_BYPASS -> "KURIR / LAYANAN DILOLOSKAN"
            wasAutoBlocked -> "DIBLOKIR OTOMATIS"
            phoneTag.reputationLevel == "DANGER_SCAM" && phoneTag.moderatorConfirmedDanger -> "RISIKO DIKONFIRMASI MODERATOR"
            phoneTag.reputationLevel == "DANGER_SCAM" -> "BAHAYA SCAM"
            phoneTag.reputationLevel == "SPAM" && phoneTag.pendingDangerReview -> "DILAPORKAN, BELUM TERVERIFIKASI"
            phoneTag.reputationLevel == "SPAM" -> "PERINGATAN SPAM"
            isCommunityClean -> "IDENTITAS KOMUNITAS"
            else -> "NOMOR DILAPORKAN"
        }

        val title = "$statusPrefix: ${phoneTag.topCommunityLabel}"
        val body = buildString {
            append("Nomor: ${phoneTag.phoneE164}\n")
            append("${phoneTag.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(phoneTag.phoneE164) }}\n")
            when {
                isVerified -> append("Nomor resmi terverifikasi CallTag.")
                isCommunityClean -> if (phoneTag.contactTagCount > 0) {
                    append("Tersimpan di ${phoneTag.contactTagCount} buku kontak komunitas.")
                } else {
                    append("Identitas komunitas CallTag (belum ada laporan gangguan).")
                }
                else -> {
                    append("Kategori: ${phoneTag.primaryCategoryLabel}\n")
                    append("Skor Bahaya: ${phoneTag.spamScore}/100 (${phoneTag.uniqueReporters} pelapor)")
                }
            }
        }

        val accentColor = when {
            isVerified || isCommunityClean -> Color.parseColor("#0F766E")
            phoneTag.reputationLevel == "DANGER_SCAM" -> Color.parseColor("#C4271F")
            phoneTag.reputationLevel == "SPAM" -> Color.parseColor("#C0561B")
            else -> Color.parseColor("#9A6A0B")
        }

        val summaryLine = when {
            isVerified -> "Nomor resmi terverifikasi • ${phoneTag.phoneE164}"
            isCommunityClean -> if (phoneTag.contactTagCount > 0) "${phoneTag.contactTagCount} penyimpan komunitas • ${phoneTag.phoneE164}" else "Identitas komunitas • ${phoneTag.phoneE164}"
            else -> "${phoneTag.primaryCategoryLabel} • Skor ${phoneTag.spamScore}/100"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_CALLER_ALERT)
            .setSmallIcon(if (isVerified || isCommunityClean) android.R.drawable.ic_dialog_info else android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setColor(accentColor)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(
            NOTIFICATION_ID_BASE + (phoneTag.phoneE164.hashCode() and 0x0FFF),
            notification
        )
    }

    private fun showOverlayBanner(
        context: Context,
        phoneTag: CachedPhoneTag,
        wasAutoBlocked: Boolean,
        screeningReason: ScreeningReason?
    ) {
        mainHandler.post {
            runCatching {
                val windowManager =
                    context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post

                // Hapus overlay aktif sebelumnya agar panggilan beruntun tidak menumpuk window.
                activeDismissRunnable?.let { mainHandler.removeCallbacks(it) }
                activeOverlayView?.let { old -> runCatching { windowManager.removeView(old) } }
                activeOverlayView = null
                activeDismissRunnable = null

                val isVerified = !phoneTag.verifiedLabel.isNullOrBlank()
                val isCommunityClean = !isVerified && phoneTag.reputationLevel.equals("CLEAN", ignoreCase = true)
                val bgColor = when {
                    isVerified || isCommunityClean -> Color.parseColor("#0F766E")
                    phoneTag.reputationLevel == "DANGER_SCAM" -> Color.parseColor("#7F1D16")
                    phoneTag.reputationLevel == "SPAM" -> Color.parseColor("#7C3611")
                    screeningReason == ScreeningReason.UNSAVED_SILENCED || screeningReason == ScreeningReason.UNSAVED_BLOCKED -> Color.parseColor("#334155")
                    else -> Color.parseColor("#6B4A08")
                }

                val padH = context.dpToPx(16f)
                val padV = context.dpToPx(12f)
                val container = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(padH, padV, padH, padV)
                    background = GradientDrawable().apply {
                        setColor(bgColor)
                        cornerRadius = context.dpToPx(12f).toFloat()
                    }
                }

                val badgeText = when {
                    isVerified -> "CALLTAG • NOMOR RESMI TERVERIFIKASI"
                    screeningReason == ScreeningReason.UNSAVED_BLOCKED -> "ANTI ASAL NELPON • PANGGILAN DITOLAK"
                    screeningReason == ScreeningReason.UNSAVED_SILENCED -> "ANTI ASAL NELPON • PANGGILAN DISENYAPKAN"
                    screeningReason == ScreeningReason.REPEAT_CALLER_BYPASS -> "SMART BYPASS • PANGGILAN BERULANG"
                    screeningReason == ScreeningReason.COURIER_BYPASS -> "SMART BYPASS • KURIR / LAYANAN"
                    wasAutoBlocked -> "CALLTAG SPAM GUARD • PANGGILAN DITOLAK OTOMATIS"
                    phoneTag.reputationLevel == "DANGER_SCAM" && phoneTag.moderatorConfirmedDanger -> "CALLTAG • RISIKO DIKONFIRMASI MODERATOR"
                    phoneTag.reputationLevel == "SPAM" && phoneTag.pendingDangerReview -> "CALLTAG • DILAPORKAN, BELUM TERVERIFIKASI"
                    isCommunityClean -> "CALLTAG • IDENTITAS KOMUNITAS"
                    else -> "CALLTAG CALLER ID • ${phoneTag.reputationLevel}"
                }

                val headerView = TextView(context).apply {
                    text = "$badgeText  ✕"
                    setTextColor(Color.parseColor("#FCEDEA"))
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                }

                val titleView = TextView(context).apply {
                    text = phoneTag.topCommunityLabel
                    setTextColor(Color.WHITE)
                    textSize = 17f
                    setTypeface(typeface, Typeface.BOLD)
                }

                val detailText = when {
                    isVerified -> "${phoneTag.phoneE164}\n${phoneTag.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(phoneTag.phoneE164) }}\nKetuk untuk menutup"
                    isCommunityClean -> if (phoneTag.contactTagCount > 0) {
                        "${phoneTag.phoneE164}\nTersimpan di ${phoneTag.contactTagCount} buku kontak komunitas • Ketuk untuk menutup"
                    } else {
                        "${phoneTag.phoneE164}\nIdentitas komunitas CallTag • Ketuk untuk menutup"
                    }
                    else -> "${phoneTag.phoneE164}\n${phoneTag.carrier.ifBlank { PhoneNormalizer.detectCarrierContext(phoneTag.phoneE164) }}\n${phoneTag.primaryCategoryLabel} (Skor: ${phoneTag.spamScore}/100)"
                }
                val detailView = TextView(context).apply {
                    text = detailText
                    setTextColor(Color.WHITE)
                    textSize = 13f
                }

                container.addView(headerView)
                container.addView(titleView)
                container.addView(detailView)

                val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                @Suppress("DEPRECATION")
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    layoutType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = context.statusBarHeightPx() + context.dpToPx(8f)
                }

                val dismissTask = Runnable {
                    if (activeOverlayView === container) {
                        runCatching { windowManager.removeView(container) }
                        activeOverlayView = null
                        activeDismissRunnable = null
                    }
                }

                container.setOnClickListener {
                    mainHandler.removeCallbacks(dismissTask)
                    dismissTask.run()
                }

                windowManager.addView(container, params)
                activeOverlayView = container
                activeDismissRunnable = dismissTask

                // Tutup overlay otomatis setelah 8 detik
                mainHandler.postDelayed(dismissTask, 8000L)
            }
        }
    }
}
