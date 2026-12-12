package com.jagamata.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jagamata.app.MainActivity
import com.jagamata.app.R

/**
 * Channel notifikasi:
 * - `jagamata_service`: Senyap, prioritas rendah untuk status background aktif
 * - `jagamata_alerts`: Peringatan kesehatan mata anak — HANYA fallback saat izin
 *   overlay tidak ada (poin #7), mengikuti [AlertScheduler.ALERT_INTERVAL_MS]
 *   (tidak ada jendela throttle lain), dan dibatalkan saat kembali aman (poin #1).
 */
object NotificationHelper {
    const val CHANNEL_ID = "jagamata_alerts"
    const val CHANNEL_ID_SERVICE = "jagamata_service"
    const val NOTIF_ID_ALERT = 1001
    const val NOTIF_ID_SERVICE = 1002

    /**
     * Poin #3: notifikasi status jeda — ID terpisah dari [NOTIF_ID_SERVICE]
     * karena onDestroy service membatalkan notif service (jeda harus tetap
     * tampil setelah service berhenti).
     */
    const val NOTIF_ID_PAUSE = 1005

    /** Info "pemantauan dijeda" untuk orang tua — terpisah dari [NOTIF_ID_ALERT] agar tidak ikut di-cancel saat SAFE. */
    const val NOTIF_ID_PAUSE_INFO = 1007

    @Volatile
    private var lastCrucialAtMs: Long = 0L

    @Volatile
    private var lastNormalAtMs: Long = 0L

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        // 1. Channel silent untuk background service agar tidak membunyikan notifikasi setiap saat
        val serviceChannel =
            NotificationChannel(
                CHANNEL_ID_SERVICE,
                context.getString(R.string.detection_active),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.alert_x_service_channel_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        manager.createNotificationChannel(serviceChannel)

        // 2. Channel peringatan penting
        val alertChannel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
            }
        manager.createNotificationChannel(alertChannel)
    }

    /** Notifikasi persisten untuk foreground service "JagaMata aktif" (senyap, hemat daya). */
    fun serviceNotification(context: Context): Notification {
        ensureChannel(context)
        val intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        val pending =
            PendingIntent.getActivity(
                context,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat.Builder(context, CHANNEL_ID_SERVICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.detection_active))
            .setContentText(context.getString(R.string.app_tagline))
            .setContentIntent(pending)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    /**
     * Notifikasi status saat pemantauan dijeda (poin #3) — dipost dengan
     * [NOTIF_ID_PAUSE] (terpisah dari notif service aktif).
     *
     * Channel: [CHANNEL_ID_SERVICE] (`jagamata_service`) — ini status layanan,
     * bukan peringatan kesehatan, jadi tetap senyap/low seperti notif service
     * aslinya (bukan channel alert yang bisa berbunyi).
     *
     * [pausedUntilEpochMs] null = "sampai dilanjutkan manual". Aksi **Lanjutkan**
     * membuka layar kunci PIN (`Routes.KUNCI`) — TIDAK langsung resume.
     */
    fun pausedServiceNotification(
        context: Context,
        pausedUntilEpochMs: Long?,
    ): Notification {
        ensureChannel(context)
        // Tap biasa = buka aplikasi (tanpa memaksa resume).
        val openAppPlain =
            PendingIntent.getActivity(
                context,
                2,
                Intent(context, MainActivity::class.java).apply {
                    flags =
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        // Aksi "Lanjutkan" = minta PIN dulu (ResumePinRequest → Routes.KUNCI).
        val openLock =
            PendingIntent.getActivity(
                context,
                3,
                Intent(context, MainActivity::class.java).apply {
                    flags =
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MainActivity.EXTRA_RESUME_AFTER_PIN, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val untilText =
            if (pausedUntilEpochMs != null) {
                val hhmm =
                    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(pausedUntilEpochMs))
                context.getString(R.string.pause_notify_until, hhmm)
            } else {
                context.getString(R.string.pause_notify_manual)
            }
        return NotificationCompat.Builder(context, CHANNEL_ID_SERVICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(untilText)
            .setContentText(context.getString(R.string.pause_notify_resume_hint))
            .setContentIntent(openAppPlain)
            .addAction(
                0,
                context.getString(R.string.pause_notify_resume_action),
                openLock,
            )
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    /**
     * Notifikasi peringatan ber-throttle — satu jendela [AlertScheduler.ALERT_INTERVAL_MS]
     * (poin #7; jendela lama 60 dtk + 180 dtk dihapus). Timestamp crucial/biasa
     * terpisah supaya alarm BLOCKED tidak tertelan peringatan biasa.
     * Clock: `SystemClock.elapsedRealtime()` (kebal ubah jam HP).
     */
    fun throttledAlert(
        context: Context,
        title: String,
        body: String,
        nowMs: Long = SystemClock.elapsedRealtime(),
        isCrucial: Boolean = false,
        notificationId: Int = NOTIF_ID_ALERT,
    ): Boolean {
        // T8: di Android 13+ tanpa POST_NOTIFICATIONS (atau notif dimatikan pengguna)
        // notify() dibuang diam-diam — jangan klaim sukses & jangan konsumsi jendela throttle.
        val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val lastAtMs = if (isCrucial) lastCrucialAtMs else lastNormalAtMs
        if (!shouldDeliverAlert(notificationsEnabled, nowMs, lastAtMs, AlertScheduler.ALERT_INTERVAL_MS)) return false
        if (isCrucial) {
            lastCrucialAtMs = nowMs
        } else {
            lastNormalAtMs = nowMs
        }
        return postAlert(context, title, body, isCrucial, notificationId)
    }

    /**
     * Kirim notifikasi peringatan TANPA throttle tambahan — dipakai fallback
     * WARNING OverlayService yang slotnya sudah diputuskan [AlertScheduler]
     * (satu gerbang saja, supaya selisih ms antar-jam tidak melewatkan 1 menit).
     */
    fun postAlert(
        context: Context,
        title: String,
        body: String,
        isCrucial: Boolean = false,
        notificationId: Int = NOTIF_ID_ALERT,
    ): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        val pending =
            PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(if (isCrucial) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .build()
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** Dipakai test — reset throttle. */
    fun resetThrottleForTest() {
        lastCrucialAtMs = 0L
        lastNormalAtMs = 0L
    }
}

/**
 * Logika murni keputusan kirim alert (T8) — dipisah dari Android agar bisa diuji
 * unit test: alert hanya boleh terkirim bila kanal notifikasi benar-benar aktif
 * DAN jendela throttle untuk jalur tersebut sudah terbuka.
 */
fun shouldDeliverAlert(
    notificationsEnabled: Boolean,
    nowMs: Long,
    lastAtMs: Long,
    windowMs: Long,
): Boolean = notificationsEnabled && (lastAtMs <= 0L || nowMs - lastAtMs >= windowMs)
