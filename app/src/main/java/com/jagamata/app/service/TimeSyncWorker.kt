package com.jagamata.app.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jagamata.app.JagaMataApp
import com.jagamata.app.data.AppDatabase
import com.jagamata.app.data.TimeIntegrity
import com.jagamata.app.data.TrustedTimeProvider
import com.jagamata.app.data.entity.ViolationLog
import com.jagamata.app.ui.navigation.ParentSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Sync jam tepercaya periodik (poin #10) — 1x/jam (interval ringan yang aman;
 * WorkManager minimal 15 menit). Sinkronisasi utama tetap di app start dan
 * saat ACTION_TIME_CHANGED/TIMEZONE_CHANGED; worker ini menjaga usia anchor
 * di bawah 24 jam selama perangkat sesekali online.
 *
 * Gagal/offline → Result.success() (coba lagi di jadwal berikutnya; tidak retry agresif).
 */
class TimeSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val provider = TrustedTimeProvider.current() ?: return Result.success()
        // Pastikan anchor termuat dulu (proses bisa saja baru saja start).
        provider.ensureAnchorLoaded()
        provider.syncIfOnline()
        // Segarkan flag chip Dashboard. Bila worker yang PERTAMA melihat tamper
        // (mis. jam diubah saat proses mati), reaksinya tetap lengkap:
        // ViolationLog TIME_TAMPER + kunci sesi orang tua.
        evaluateAndReact(applicationContext, provider)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "jagamata_time_sync"

        /**
         * Poin #10: evaluasi integritas jam; pada transisi aman → tamper:
         * kunci sesi orang tua dan catat `ViolationLog` TIME_TAMPER.
         * @return status tamper terkini.
         */
        suspend fun evaluateAndReact(
            context: Context,
            provider: TrustedTimeProvider,
        ): Boolean {
            val wasTampered = TimeIntegrity.tampered.value
            val tampered = provider.evaluateIntegrity()
            if (tampered && !wasTampered) {
                withContext(Dispatchers.Main) { ParentSession.lock() }
                runCatching {
                    AppDatabase.getInstance(context).violationDao().insert(
                        ViolationLog(
                            timestampMs = provider.now(),
                            type = JagaMataApp.TYPE_TIME_TAMPER,
                            distanceCm = null,
                            lux = null,
                            pitchDeg = null,
                        ),
                    )
                }
            }
            return tampered
        }

        fun schedule(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<TimeSyncWorker>(1, TimeUnit.HOURS)
                    .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
