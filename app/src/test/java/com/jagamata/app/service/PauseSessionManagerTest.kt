package com.jagamata.app.service

import com.jagamata.app.data.entity.ViolationLog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PauseSessionManagerTest {
    private val recordedLogs = mutableListOf<ViolationLog>()
    private var notifyCount = 0
    private var stopCount = 0
    private var startCount = 0
    private var lastUntilEpochMs: Long? = null

    /** Elapsed monotonic yang bisa digeser test (untuk state sisa durasi). */
    private var nowElapsedMs = FIXED_ELAPSED_MS

    private val store = InMemoryPauseStateStore(elapsed = { nowElapsedMs })

    private fun manager(
        scope: kotlinx.coroutines.CoroutineScope,
        autoResumeDelayMs: Long = PauseSessionManager.AUTO_RESUME_DELAY_MS,
        stateStore: PauseStateStore = store,
    ) = PauseSessionManager(
        scope = scope,
        recordPause = { recordedLogs.add(it) },
        notifyParent = { notifyCount++ },
        stopMonitoring = { until ->
            stopCount++
            lastUntilEpochMs = until
        },
        startMonitoring = { startCount++ },
        clock = { FIXED_CLOCK_MS },
        autoResumeDelayMs = autoResumeDelayMs,
        stateStore = stateStore,
    )

    // ——— jalur lama (dipertahankan) ———

    @Test
    fun `pause mencatat ViolationLog dengan type PAUSED_BY_PARENT`() =
        runTest {
            val mgr = manager(this)
            mgr.pause()

            assertEquals(1, recordedLogs.size)
            val log = recordedLogs.first()
            assertEquals(PauseSessionManager.TYPE_PAUSED_BY_PARENT, log.type)
            assertEquals(FIXED_CLOCK_MS, log.timestampMs)
            assertNull(log.distanceCm)
            assertNull(log.lux)
            assertNull(log.pitchDeg)
        }

    @Test
    fun `pause memanggil notifyParent dan stopMonitoring dengan waktu sampai`() =
        runTest {
            val mgr = manager(this)
            mgr.pause()

            assertEquals(1, notifyCount)
            assertEquals(1, stopCount)
            // until = jam jeda + durasi bawaan 5 menit (jam tepercaya di produksi).
            assertEquals(FIXED_CLOCK_MS + PauseSessionManager.AUTO_RESUME_DELAY_MS, lastUntilEpochMs)
        }

    @Test
    fun `auto-resume setelah 5 menit memanggil startMonitoring`() =
        runTest {
            val mgr = manager(this)
            mgr.pause()
            assertEquals(0, startCount)

            advanceTimeBy(PauseSessionManager.AUTO_RESUME_DELAY_MS)
            runCurrent()

            assertEquals(1, startCount)
        }

    @Test
    fun `resume membatalkan auto-resume yang tertunda`() =
        runTest {
            val mgr = manager(this)
            mgr.pause()
            mgr.resume()
            assertEquals(1, startCount)

            advanceTimeBy(PauseSessionManager.AUTO_RESUME_DELAY_MS)
            runCurrent()

            // startMonitoring hanya dipanggil sekali oleh resume(), bukan oleh auto-resume
            assertEquals(1, startCount)
        }

    // ——— poin #3: durasi pilihan ortu ———

    @Test
    fun `pauseWithDuration 15 30 60 menit tersimpan sebagai sisa durasi`() =
        runTest {
            for (minutes in listOf(15L, 30L, 60L)) {
                nowElapsedMs = FIXED_ELAPSED_MS
                val mgr = manager(this)
                mgr.pauseWithDuration(minutes * 60_000L)
                runCurrent()

                val state = store.state(nowElapsedMs)
                assertTrue("durasi ${minutes}m harus aktif", state.isPaused)
                assertFalse(state.manual)
                assertEquals(minutes * 60_000L, state.remainingMs)
                assertEquals(FIXED_CLOCK_MS, state.sinceMs)
                assertEquals(FIXED_CLOCK_MS + minutes * 60_000L, lastUntilEpochMs)

                mgr.resume()
                runCurrent()
            }
        }

    @Test
    fun `durasi manual tidak menghasilkan auto-resume dan until kosong`() =
        runTest {
            val mgr = manager(this)
            mgr.pauseWithDuration(null)
            runCurrent()

            assertTrue(store.state(nowElapsedMs).manual)
            assertNull(lastUntilEpochMs)

            advanceTimeBy(60 * 60_000L)
            runCurrent()

            assertEquals("manual tidak boleh auto-resume", 0, startCount)
            assertTrue(store.state(nowElapsedMs).isPaused)
        }

    @Test
    fun `auto-resume tepat waktu setelah durasi 15 menit lalu state dibersihkan`() =
        runTest {
            val mgr = manager(this)
            mgr.pauseWithDuration(15 * 60_000L)
            runCurrent()

            advanceTimeBy(15 * 60_000L - 1L)
            runCurrent()
            assertEquals("belum boleh resume sebelum durasi habis", 0, startCount)

            advanceTimeBy(2L)
            runCurrent()

            assertEquals(1, startCount)
            assertFalse("state jeda harus bersih setelah auto-resume", store.state(nowElapsedMs).isPaused)
        }

    @Test
    fun `resume manual membatalkan timer dan membersihkan state`() =
        runTest {
            val mgr = manager(this)
            mgr.pauseWithDuration(30 * 60_000L)
            runCurrent()
            assertTrue(store.state(nowElapsedMs).isPaused)

            mgr.resume()
            runCurrent()

            assertEquals(1, startCount)
            assertFalse(store.state(nowElapsedMs).isPaused)

            advanceTimeBy(30 * 60_000L)
            runCurrent()
            assertEquals("timer lama tidak boleh fire setelah resume", 1, startCount)
        }

    // ——— poin #3: state bertahan setelah "restart" proses ———

    @Test
    fun `state jeda bertahan di store dan blokir start setelah restart`() =
        runTest {
            val m1 = manager(this)
            m1.pauseWithDuration(15 * 60_000L)
            runCurrent()

            // Simulasi proses mati: manager BARU dengan store yang sama (tanpa timer).
            nowElapsedMs = FIXED_ELAPSED_MS + 5 * 60_000L
            manager(this) // instance baru — sisa durasi datang dari store, bukan timer
            val duringPause = store.state(nowElapsedMs)
            assertTrue(duringPause.isPaused)
            assertFalse(
                PauseSessionManager.shouldStartAfterBoot(monitoringDesired = true, pauseActive = duringPause.isPaused),
            )

            // Sisa durasi habis → jeda kedaluwarsa → boot boleh start.
            nowElapsedMs = FIXED_ELAPSED_MS + 16 * 60_000L
            val afterExpiry = store.state(nowElapsedMs)
            assertFalse(afterExpiry.isPaused)
            assertTrue(afterExpiry.wasPaused)
            assertTrue(
                PauseSessionManager.shouldStartAfterBoot(monitoringDesired = true, pauseActive = afterExpiry.isPaused),
            )
            assertEquals("manager baru tidak boleh auto-resume tanpa jadwal ulang", 0, startCount)
        }

    @Test
    fun `shouldStartAfterBoot menghormati desired dan status jeda`() {
        assertTrue(PauseSessionManager.shouldStartAfterBoot(true, false))
        assertFalse(PauseSessionManager.shouldStartAfterBoot(true, true))
        assertFalse(PauseSessionManager.shouldStartAfterBoot(false, false))
        assertFalse(PauseSessionManager.shouldStartAfterBoot(false, true))
    }

    @Test
    fun `reboot elapsed reset dianggap sisa penuh tetap jeda`() =
        runTest {
            // Boot lama: stamp elapsed tinggi saat jeda disimpan.
            nowElapsedMs = 1_000_000L
            store.save(15 * 60_000L, manual = false, sinceMs = FIXED_CLOCK_MS)
            // Reboot: elapsedRealtime reset — now jauh di bawah stamp.
            nowElapsedMs = 5_000L

            val state = store.state(nowElapsedMs = 5_000L)
            assertTrue("fail-safe: jeda tidak hilang saat elapsed reset", state.isPaused)
            assertEquals(15 * 60_000L, state.remainingMs)
        }

    @Test
    fun `notifikasi jeda setelah reboot menampilkan waktu selesai dari sisa durasi`() {
        val now = FIXED_CLOCK_MS
        assertEquals(
            now + 15 * 60_000L,
            PauseSessionManager.pausedUntilEpochMs(manual = false, remainingMs = 15 * 60_000L, nowEpochMs = now),
        )
        // Manual → "sampai dilanjutkan manual" (tanpa jam selesai).
        assertNull(PauseSessionManager.pausedUntilEpochMs(manual = true, remainingMs = null, nowEpochMs = now))
        assertNull(PauseSessionManager.pausedUntilEpochMs(manual = true, remainingMs = 60_000L, nowEpochMs = now))
        // Sisa negatif (data rusak) tidak menghasilkan jam di masa lalu.
        assertEquals(now, PauseSessionManager.pausedUntilEpochMs(manual = false, remainingMs = -5L, nowEpochMs = now))
    }

    companion object {
        private const val FIXED_CLOCK_MS = 1_700_000_000_000L
        private const val FIXED_ELAPSED_MS = 100_000_000L
    }
}
