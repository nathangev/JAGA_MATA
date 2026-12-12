package com.jagamata.app.service

import android.os.SystemClock
import android.util.Log
import com.jagamata.app.data.PausePersistedState
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.data.appClock
import com.jagamata.app.data.entity.ViolationLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Penyimpanan state jeda (poin #3) — kontrak agar [PauseSessionManager] bisa
 * diuji dengan fake in-memory dan dipakai produksi lewat DataStore.
 */
interface PauseStateStore {
    /** Simpan jeda: [remainingMs] durasi otomatis (null = manual), [sinceMs] epoch tampilan. */
    suspend fun save(
        remainingMs: Long?,
        manual: Boolean,
        sinceMs: Long,
    )

    /** Hapus state jeda (resume / auto-resume selesai). */
    suspend fun clear()

    /** Baca state jeda efektif pada [nowElapsedMs] (decrement-on-read). */
    suspend fun state(nowElapsedMs: Long): PausePersistedState
}

/** Implementasi produksi: state jeda di DataStore ([SettingsRepository]). */
class SettingsPauseStateStore(
    private val settings: SettingsRepository,
    private val elapsed: () -> Long = { SystemClock.elapsedRealtime() },
) : PauseStateStore {
    override suspend fun save(
        remainingMs: Long?,
        manual: Boolean,
        sinceMs: Long,
    ) = settings.setPaused(remainingMs, manual, sinceMs, elapsed())

    override suspend fun clear() = settings.clearPaused()

    override suspend fun state(nowElapsedMs: Long): PausePersistedState = settings.pauseState(nowElapsedMs)
}

/** Fake in-memory untuk test & default proses (tanpa persist). */
class InMemoryPauseStateStore(
    private val elapsed: () -> Long = { SystemClock.elapsedRealtime() },
) : PauseStateStore {
    @Volatile
    var remainingMs: Long? = null

    @Volatile
    var manual: Boolean = false

    @Volatile
    var sinceMs: Long? = null

    @Volatile
    private var stampElapsedMs: Long = 0L

    override suspend fun save(
        remainingMs: Long?,
        manual: Boolean,
        sinceMs: Long,
    ) {
        this.remainingMs = if (manual) null else remainingMs
        this.manual = manual
        this.sinceMs = sinceMs
        stampElapsedMs = elapsed()
    }

    override suspend fun clear() {
        remainingMs = null
        manual = false
        sinceMs = null
        stampElapsedMs = 0L
    }

    override suspend fun state(nowElapsedMs: Long): PausePersistedState {
        val wasPaused = manual || (remainingMs ?: 0L) > 0L
        if (!wasPaused) return PausePersistedState(false, false, null, null, false)
        if (manual) return PausePersistedState(true, true, null, sinceMs, true)
        val effective =
            SettingsRepository.effectiveLockoutRemainingMs(
                storedRemainingMs = remainingMs ?: 0L,
                stampElapsedMs = stampElapsedMs,
                nowElapsedMs = nowElapsedMs,
            )
        return if (effective > 0L) {
            remainingMs = effective
            stampElapsedMs = nowElapsedMs
            PausePersistedState(true, false, effective, sinceMs, true)
        } else {
            clear()
            PausePersistedState(false, false, null, null, true)
        }
    }
}

/**
 * Mengelola sesi jeda pemantauan (poin #3): mencatat pelanggaran, notifikasi
 * orang tua, stop service, mempersist state jeda, dan auto-resume setelah
 * durasi yang dipilih ortu (15/30/60 menit) — "sampai manual" tanpa timer.
 * Scope harus process-lifetime agar timer auto-resume tetap hidup saat navigasi.
 *
 * PIN bukan tanggung jawab class ini — gerbang PIN ada di [com.jagamata.app.ui.navigation.PauseGate]
 * (jeda tanpa PIN ditolak di UI sebelum metode ini dipanggil).
 */
class PauseSessionManager(
    private val scope: CoroutineScope,
    private val recordPause: (ViolationLog) -> Unit,
    private val notifyParent: () -> Unit,
    private val stopMonitoring: (pausedUntilEpochMs: Long?) -> Unit,
    private val startMonitoring: () -> Unit,
    // Poin #3/#10: epoch jeda (tampilan "sampai HH:mm" + log) dari jam tepercaya.
    private val clock: () -> Long = { appClock().now() },
    private val autoResumeDelayMs: Long = AUTO_RESUME_DELAY_MS,
    private val stateStore: PauseStateStore = InMemoryPauseStateStore(),
) {
    private var autoResumeJob: Job? = null

    /** Jeda bawaan (kompatibilitas): auto-resume 5 menit. */
    fun pause() = pauseWithDuration(autoResumeDelayMs)

    /**
     * Jeda pemantauan dengan durasi yang dipilih ortu.
     * [durationMs] = 15/30/60 menit (auto-resume), atau null = "sampai dilanjutkan
     * manual" (tanpa timer sampai resume ber-PIN).
     */
    fun pauseWithDuration(durationMs: Long?) {
        recordPause(
            ViolationLog(
                timestampMs = clock(),
                type = TYPE_PAUSED_BY_PARENT,
                distanceCm = null,
                lux = null,
                pitchDeg = null,
            ),
        )
        notifyParent()
        val since = clock()
        val untilEpoch = durationMs?.let { since + it }
        stopMonitoring(untilEpoch)
        autoResumeJob?.cancel()
        scope.launch { stateStore.save(durationMs, manual = durationMs == null, sinceMs = since) }
        if (durationMs != null && durationMs > 0L) {
            scheduleAutoResume(durationMs)
        }
    }

    /**
     * Jadwalkan ulang auto-resume dari sisa durasi tersimpan (rehydrate setelah
     * proses mati di tengah jeda — BootReceiver menutup kasus reboot).
     */
    fun scheduleAutoResume(delayMs: Long) {
        autoResumeJob?.cancel()
        if (delayMs <= 0L) return
        autoResumeJob =
            scope.launch {
                delay(delayMs)
                Log.d(TAG, "Auto-resume triggered after ${delayMs}ms pause window")
                stateStore.clear()
                // startMonitoring bisa melempar (mis. FGS dari latar di Android 12+);
                // jangan biarkan exception membunuh proses.
                runCatching { startMonitoring() }
                    .onFailure { Log.w(TAG, "Auto-resume gagal: ${it.message}") }
            }
    }

    /** Lanjutkan pemantauan segera, batalkan auto-resume, bersihkan state jeda. */
    fun resume() {
        autoResumeJob?.cancel()
        autoResumeJob = null
        scope.launch { stateStore.clear() }
        startMonitoring()
    }

    companion object {
        private const val TAG = "PauseSession"

        /** Data lama (sebelum poin #3): jeda dari layar anak — tidak lagi dipicu. */
        const val TYPE_PAUSED_BY_CHILD = "PAUSED_BY_CHILD"

        /** Poin #3: jeda hanya dari Dashboard orang tua (di balik PIN). */
        const val TYPE_PAUSED_BY_PARENT = "PAUSED_BY_PARENT"

        const val AUTO_RESUME_DELAY_MS = 5 * 60_000L

        /**
         * Keputusan BootReceiver (poin #3, murni): start service hanya bila
         * memang diinginkan DAN tidak sedang dalam masa jeda.
         */
        fun shouldStartAfterBoot(
            monitoringDesired: Boolean,
            pauseActive: Boolean,
        ): Boolean = monitoringDesired && !pauseActive

        /**
         * Waktu selesai jeda untuk teks notifikasi "dijeda sampai HH:mm" (poin #3, murni).
         * Dipakai BootReceiver untuk memasang ulang notifikasi jeda setelah reboot
         * (notifikasi hilang saat HP mati). null = "sampai dilanjutkan manual".
         */
        fun pausedUntilEpochMs(
            manual: Boolean,
            remainingMs: Long?,
            nowEpochMs: Long,
        ): Long? = if (manual || remainingMs == null) null else nowEpochMs + remainingMs.coerceAtLeast(0L)
    }
}
