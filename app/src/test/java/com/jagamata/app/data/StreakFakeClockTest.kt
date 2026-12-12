package com.jagamata.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jagamata.app.data.entity.CheckSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

/**
 * Unit test streak dengan FakeClock (poin #9) + gerbang verifikasi (poin #10).
 *
 * Kontrak:
 * - `consecutiveActiveDays` memakai clock yang diinjeksi (bukan jam global).
 * - FakeClock maju/mundur menggeser "hari ini"; siklus yang tercatat saat jam
 *   dimanipulasi ditolak (poin #10) sehingga streak TIDAK bertambah.
 * - Poin #10: hanya baris dengan `verifiedAtMs != null` yang dihitung.
 *   Fixture di bawah menandai barisnya terverifikasi secara default
 *   (skenario "sudah diverifikasi"); jalur belum-diverifikasi diuji di
 *   [TrustedTimeProviderTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreakFakeClockTest {
    private lateinit var db: AppDatabase
    private val wib: TimeZone = TimeZone.getTimeZone("Asia/Jakarta")

    private class FakeClock(
        var nowMs: Long,
        private var zone: TimeZone,
        private var trusted: Boolean = false,
    ) : AppClock {
        override fun now(): Long = nowMs

        override fun zone(): TimeZone = zone

        override fun isTrusted(): Boolean = trusted

        fun advanceDays(days: Int) {
            nowMs += days * DAY_MS
        }

        fun setZone(z: TimeZone) {
            zone = z
        }

        fun setTrusted(value: Boolean) {
            trusted = value
        }

        companion object {
            const val DAY_MS = 86_400_000L
        }
    }

    @Before
    fun setUp() {
        db =
            Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                AppDatabase::class.java,
            ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Timestamp tengah hari lokal pada epoch-day [dayEpoch] di [zone]. */
    private fun noonOf(
        dayEpoch: Long,
        zone: TimeZone,
    ): Long = localDayStartMs(dayEpoch, zone) + 12 * 3_600_000L

    private fun epochOf(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        zone: TimeZone,
    ): Long =
        Calendar
            .getInstance(zone)
            .apply {
                clear()
                set(year, month, day, hour, minute, 0)
            }.timeInMillis

    private suspend fun insertActiveDay(
        dayEpoch: Long,
        zone: TimeZone = wib,
        sampleCount: Int = 5,
        verified: Boolean = true,
        verifiedAtMs: Long? = null,
    ) {
        val ts = noonOf(dayEpoch, zone)
        db.snapshotDao().insert(
            CheckSnapshot(
                timestampMs = ts,
                cycleDurationMs = 60_000,
                sampleCount = sampleCount,
                noFaceCount = 0,
                minDistanceCm = 30f,
                avgDistanceCm = 40f,
                maxDistanceCm = 55f,
                avgLux = 300f,
                maxPitchDeg = 8f,
                violations = "",
                dayEpoch = dayEpoch,
                // Poin #10: default fixture = terverifikasi (agar skenario #9 tetap
                // mengukur gerbang streak, bukan status verifikasi). Kirim
                // verified = false untuk menguji baris "belum terverifikasi".
                verifiedAtMs = verifiedAtMs ?: if (verified) ts else null,
            ),
        )
    }

    // ----------------------------------------------------------------- dasar

    @Test
    fun streakKosongTanpaData_harian0() =
        runTest {
            val now = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val clock = FakeClock(now, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(0, stats.consecutiveActiveDays())
        }

    @Test
    fun streakSatuHariAktif_harian1() =
        runTest {
            val now = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val today = localDayEpoch(now, wib)
            insertActiveDay(today, wib)
            val clock = FakeClock(now, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(1, stats.consecutiveActiveDays())
        }

    @Test
    fun streakLimaHariBerturut_harian5() =
        runTest {
            val now = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val today = localDayEpoch(now, wib)
            for (i in 0 until 5) {
                insertActiveDay(today - i, wib)
            }
            val clock = FakeClock(now, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(5, stats.consecutiveActiveDays())
        }

    @Test
    fun bolongSatuHari_streakPutusKe1() =
        runTest {
            // Hari aktif: today, today-1, today-3 (today-2 bolong) → streak = 2 (today + today-1)
            // Skenario "bolong → putus → 1": hanya today aktif setelah celah.
            val now = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val today = localDayEpoch(now, wib)
            insertActiveDay(today, wib)
            insertActiveDay(today - 1, wib)
            insertActiveDay(today - 2, wib)
            // today-3 kosong, today-4 aktif (terputus)
            insertActiveDay(today - 4, wib)

            val clock = FakeClock(now, wib)
            val stats = StatsRepository(db, clock)
            // Dihitung dari today: 3 hari berturut (today..today-2), berhenti di celah.
            assertEquals(3, stats.consecutiveActiveDays())

            // Sesi baru: hanya today (kemarin bolong total dari data kemarin yang dihapus?)
            // Kasus klasik: data today saja setelah gap → 1
            db.snapshotDao().deleteAll()
            insertActiveDay(today, wib)
            insertActiveDay(today - 2, wib) // celah di today-1
            assertEquals(1, stats.consecutiveActiveDays())
        }

    @Test
    fun hariIniBelumAdaData_dihitungDariKemarin() =
        runTest {
            val now = epochOf(2026, Calendar.JUNE, 15, 6, 0, wib) // pagi, belum ada data hari ini
            val today = localDayEpoch(now, wib)
            insertActiveDay(today - 1, wib)
            insertActiveDay(today - 2, wib)
            insertActiveDay(today - 3, wib)
            val clock = FakeClock(now, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(3, stats.consecutiveActiveDays())
        }

    @Test
    fun melewatiTengahMalam_streakLanjutKeHariBerikutnya() =
        runTest {
            // 15 Juni 23:59 → 16 Juni 00:01 (data 15 sudah ada; 16 belum)
            val beforeMidnight = epochOf(2026, Calendar.JUNE, 15, 23, 59, wib)
            val afterMidnight = epochOf(2026, Calendar.JUNE, 16, 0, 1, wib)
            val day15 = localDayEpoch(beforeMidnight, wib)
            val day16 = localDayEpoch(afterMidnight, wib)
            assertEquals(day15 + 1, day16)

            insertActiveDay(day15, wib)
            insertActiveDay(day15 - 1, wib)

            val clock = FakeClock(beforeMidnight, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(2, stats.consecutiveActiveDays())

            // Lewat tengah malam: hari ini = 16 (belum ada data) → hitung dari kemarin (15) = 2
            clock.nowMs = afterMidnight
            assertEquals(2, stats.consecutiveActiveDays())

            // Setelah data 16 masuk → streak = 3
            insertActiveDay(day16, wib)
            assertEquals(3, stats.consecutiveActiveDays())
        }

    @Test
    fun pergantianZonaWaktuMenggeserHariLokal() =
        runTest {
            // 15 Jun 2026 00:30 WIB = 14 Jun 2026 17:30 UTC
            val ts = epochOf(2026, Calendar.JUNE, 15, 0, 30, wib)
            val utc = TimeZone.getTimeZone("UTC")
            val dayWib = localDayEpoch(ts, wib)
            val dayUtc = localDayEpoch(ts, utc)
            assertEquals(dayWib, dayUtc + 1)

            // Data pada "hari WIB" (15 Jun) — streak dengan clock WIB = 1
            insertActiveDay(dayWib, wib)
            val clockWib = FakeClock(ts, wib)
            val stats = StatsRepository(db, clockWib)
            assertEquals(1, stats.consecutiveActiveDays())

            // Zona berubah ke UTC di instan yang sama → "hari ini" = 14 Jun,
            // data 15 Jun belum termasuk (masih "besok") → streak 0 dari sudut UTC
            clockWib.setZone(utc)
            assertEquals(0, stats.consecutiveActiveDays())

            // Data juga pada hari UTC (14 Jun) → streak UTC = 1 (hari ini 14)
            insertActiveDay(dayUtc, utc)
            assertEquals(1, stats.consecutiveActiveDays())
        }

    @Test
    fun batasRetensi30Hari_tidakHitungLebihTua() =
        runTest {
            val now = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val today = localDayEpoch(now, wib)
            // 30 hari penuh (today .. today-29)
            for (i in 0 until 30) {
                insertActiveDay(today - i, wib)
            }
            // Data ke-31 hari lalu — di luar retensi
            insertActiveDay(today - 30, wib)

            val clock = FakeClock(now, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(StatsRepository.RETENTION_DAYS, stats.consecutiveActiveDays())
            assertEquals(30, stats.consecutiveActiveDays())
        }

    // ------------------------------------- manipulasi jam (kontrak #9 vs #10)

    @Test
    fun jamHPDimanipulasiMaju2Hari_streakTidakBertambah() =
        runTest {
            // Data aktif: hari D dan D-1. Clock di D → streak = 2.
            val base = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val dayD = localDayEpoch(base, wib)
            insertActiveDay(dayD, wib)
            insertActiveDay(dayD - 1, wib)

            val clock = FakeClock(base, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(2, stats.consecutiveActiveDays())

            // "Jam HP maju 2 hari" via FakeClock (isTrusted masih false).
            // KONTRAK #9: streak dihitung relatif clock.now() → hari ini = D+2.
            // Tidak ada data D+2/D+1 → streak = 0 (bukan "dilarang naik", tapi
            // memang tidak ada aktivitas di hari menurut clock).
            clock.advanceDays(2)
            assertFalse(clock.isTrusted())
            assertEquals(0, stats.consecutiveActiveDays())

            // Poin #10: siklus yang dicatat saat jam HP dimanipulasi DITOLAK
            // (TrustedTimeMath.stampCycle) → streak TIDAK bertambah.
            insertActiveDay(dayD + 2, wib, verifiedAtMs = CheckSnapshot.VERIFICATION_REJECTED)
            insertActiveDay(dayD + 1, wib, verifiedAtMs = CheckSnapshot.VERIFICATION_REJECTED)
            assertEquals(0, stats.consecutiveActiveDays())
            assertEquals(0, stats.pendingVerificationDays())

            // Jam dikembalikan ke D → streak kembali 2 (bukan 4).
            clock.advanceDays(-2)
            assertEquals(2, stats.consecutiveActiveDays())
        }

    @Test
    fun barisDitolakTidakPernahDihitungKeStreak() =
        runTest {
            val now = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val today = localDayEpoch(now, wib)
            insertActiveDay(today - 1, wib)
            insertActiveDay(today, wib, verifiedAtMs = CheckSnapshot.VERIFICATION_REJECTED)

            val stats = StatsRepository(db, FakeClock(now, wib, trusted = true))
            // Hari ini ditolak → dihitung dari kemarin saja.
            assertEquals(1, stats.consecutiveActiveDays())
        }

    @Test
    fun isTrustedFalseBelumMemblokirStreak_p10Menyusul() =
        runTest {
            val now = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val today = localDayEpoch(now, wib)
            insertActiveDay(today, wib)

            val clock = FakeClock(now, wib, trusted = false)
            val stats = StatsRepository(db, clock)
            assertFalse(clock.isTrusted())
            // Poin #10: gerbang streak = verifiedAtMs baris, BUKAN isTrusted clock
            // saat baca. Baris yang sudah terverifikasi tetap dihitung.
            assertEquals(1, stats.consecutiveActiveDays())

            clock.setTrusted(true)
            assertTrue(clock.isTrusted())
            assertEquals(1, stats.consecutiveActiveDays())
        }

    @Test
    fun fakeClockMundur_keHariSebelumnyaTidakRekonstruksiStreakLama() =
        runTest {
            // Data: D, D-1, D-2. Clock di D → 3.
            val base = epochOf(2026, Calendar.JUNE, 15, 12, 0, wib)
            val dayD = localDayEpoch(base, wib)
            for (i in 0 until 3) {
                insertActiveDay(dayD - i, wib)
            }
            val clock = FakeClock(base, wib)
            val stats = StatsRepository(db, clock)
            assertEquals(3, stats.consecutiveActiveDays())

            // Mundur 1 hari → "kemarin" = D-1, streak dihitung dari situ = 2
            clock.advanceDays(-1)
            assertEquals(2, stats.consecutiveActiveDays())
        }
}
