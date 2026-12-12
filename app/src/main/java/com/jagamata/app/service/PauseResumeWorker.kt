package com.jagamata.app.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jagamata.app.JagaMataApp
import com.jagamata.app.MainActivity
import com.jagamata.app.R
import com.jagamata.app.data.SettingsRepository
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Tindakan saat masa jeda selesai (poin #3) — hasil [PauseResumeWorker.resumeAction]. */
enum class ResumeAction {
    /** Nyalakan service deteksi sekarang. */
    START_SERVICE,

    /** Android 11+ di latar: kamera FGS tidak boleh start → minta anak/ortu ketuk notifikasi. */
    NOTIFY,

    /** Tidak perlu apa-apa (tidak diinginkan / masih jeda / sudah jalan). */
    NONE,
}

/**
 * Auto-resume jeda yang tahan proses mati & reboot (poin #3).
 *
 * Timer coroutine di [PauseSessionManager] hanya hidup selama proses hidup —
 * setelah service berhenti, Android bebas membunuh proses sehingga jeda tidak
 * pernah selesai. Worker ini dijadwalkan saat jeda berdurasi dimulai dan
 * memeriksa ulang [SettingsRepository.pauseState] (berbasis elapsedRealtime,
 * kebal ubah jam HP): masih jeda → jadwal ulang sisa; selesai → lanjutkan.
 *
 * Android 11+ melarang FGS kamera di-start dari latar belakang, jadi bila
 * aplikasi tidak sedang di depan, worker menampilkan notifikasi "Masa jeda
 * selesai" yang membuka aplikasi dan melanjutkan pemantauan.
 */
class PauseResumeWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val settings = SettingsRepository(ctx)
        val pause = settings.pauseState()
        if (pause.isPaused) {
            val remaining = pause.remainingMs
            // Jam/WorkManager meleset → jadwal ulang dengan sisa jeda yang sebenarnya.
            if (!pause.manual && remaining != null && remaining > 0L) schedule(ctx, remaining)
            return Result.success()
        }
        resumeNow(ctx, settings.monitoringDesired.first())
        return Result.success()
    }

    companion object {
        private const val TAG = "PauseResumeWorker"
        private const val WORK_NAME = "jagamata_pause_resume"
        private const val NOTIF_ID_RESUME = 1006

        /** Jadwalkan pemeriksaan akhir jeda setelah [delayMs]. */
        fun schedule(
            context: Context,
            delayMs: Long,
        ) {
            runCatching {
                val request =
                    OneTimeWorkRequestBuilder<PauseResumeWorker>()
                        .setInitialDelay(delayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                        .build()
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
            }.onFailure { Log.w(TAG, "Gagal menjadwalkan auto-resume: ${it.message}") }
        }

        /** Batalkan (resume manual / jeda manual tanpa durasi). */
        fun cancel(context: Context) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
        }

        /**
         * Keputusan murni (unit test): start langsung bila aplikasi di depan atau
         * Android < 11 (FGS kamera dari latar masih diizinkan); selain itu notifikasi.
         */
        fun resumeAction(
            monitoringDesired: Boolean,
            stillPaused: Boolean,
            alreadyRunning: Boolean,
            appInForeground: Boolean,
            sdkInt: Int,
        ): ResumeAction =
            when {
                !monitoringDesired || stillPaused || alreadyRunning -> ResumeAction.NONE
                appInForeground || sdkInt < Build.VERSION_CODES.R -> ResumeAction.START_SERVICE
                else -> ResumeAction.NOTIFY
            }

        /**
         * Lanjutkan pemantauan setelah jeda selesai — dipakai worker ini dan
         * timer in-process [PauseSessionManager]. Tidak pernah throw.
         */
        fun resumeNow(
            context: Context,
            monitoringDesired: Boolean = true,
        ) {
            val action =
                resumeAction(
                    monitoringDesired = monitoringDesired,
                    stillPaused = false,
                    alreadyRunning = DetectionForegroundService.isRunning.value,
                    appInForeground = JagaMataApp.appInForeground,
                    sdkInt = Build.VERSION.SDK_INT,
                )
            when (action) {
                ResumeAction.START_SERVICE ->
                    runCatching { DetectionForegroundService.start(context) }
                        .onFailure {
                            Log.w(TAG, "Start setelah jeda gagal: ${it.message}")
                            notifyResumeReady(context)
                        }
                ResumeAction.NOTIFY -> notifyResumeReady(context)
                ResumeAction.NONE -> Unit
            }
        }

        /** Hapus notifikasi "masa jeda selesai" (dipanggil saat service sudah jalan lagi). */
        fun cancelReminder(context: Context) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_RESUME) }
        }

        private fun notifyResumeReady(context: Context) {
            runCatching {
                NotificationHelper.ensureChannel(context)
                // Status jeda selesai — notifikasi "dijeda sampai HH:mm" tidak lagi benar.
                NotificationManagerCompat.from(context).cancel(NotificationHelper.NOTIF_ID_PAUSE)
                val intent =
                    Intent(context, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_RESUME_MONITORING, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                val pending =
                    PendingIntent.getActivity(
                        context,
                        NOTIF_ID_RESUME,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                val notification =
                    NotificationCompat.Builder(context, NotificationHelper.CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_launcher_foreground)
                        .setContentTitle(context.getString(R.string.pause_ended_title))
                        .setContentText(context.getString(R.string.pause_ended_body))
                        .setContentIntent(pending)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .build()
                NotificationManagerCompat.from(context).notify(NOTIF_ID_RESUME, notification)
            }.onFailure { Log.w(TAG, "Notifikasi akhir jeda gagal: ${it.message}") }
        }
    }
}
