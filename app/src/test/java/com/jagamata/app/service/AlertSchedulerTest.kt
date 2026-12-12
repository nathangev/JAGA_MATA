package com.jagamata.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AlertScheduler] (poin #7): peringatan WARNING maksimal 1x per 60 detik,
 * tampil 5 detik. Clock diinjeksi (murni JVM) — skenario dari PRD:
 * - pemicu terus-menerus 3 menit → tepat 3–4 kali tampil, masing-masing < 5 dtk;
 * - risiko hilang di detik-30 → tidak ada tampilan berikutnya sampai 60 dtk;
 * - gap antar tampilan selalu >= 60 dtk.
 */
class AlertSchedulerTest {
    private var nowMs = 0L
    private val scheduler = AlertScheduler { nowMs }

    @Test
    fun `pemicu terus-menerus 3 menit tampil 3-4 kali masing-masing kurang dari 5 detik`() {
        val showTimes = mutableListOf<Long>()
        var t = 0L
        // Frame 200 ms (5 FPS, sama dengan pipeline deteksi) selama 3 menit penuh.
        while (t <= 180_000L) {
            nowMs = t
            if (scheduler.shouldShowBanner()) showTimes += t

            // Banner visible hanya selama < 5 detik sejak tampilan terakhir.
            val expectVisible =
                showTimes.isNotEmpty() && t - showTimes.last() < AlertScheduler.BANNER_DISPLAY_MS
            assertEquals("visible salah di t=$t", expectVisible, scheduler.bannerVisible(t))
            t += 200L
        }
        assertTrue(
            "harus tampil 3-4 kali, aktual ${showTimes.size}x ($showTimes)",
            showTimes.size in 3..4,
        )
        // Tepat di batas 5 detik: sudah tidak visible.
        val last = showTimes.last()
        nowMs = last + AlertScheduler.BANNER_DISPLAY_MS
        assertFalse(scheduler.bannerVisible(nowMs))
        // Satu ms sebelum batas: masih visible.
        nowMs = last + AlertScheduler.BANNER_DISPLAY_MS - 1
        assertTrue(scheduler.bannerVisible(nowMs))
    }

    @Test
    fun `risiko hilang di detik 30 tidak menampilkan lagi sampai 60 detik`() {
        nowMs = 0L
        assertTrue("tampilan pertama selalu lolos", scheduler.shouldShowBanner())

        // Jendela 5 detik berakhir — banner hilang sendiri.
        nowMs = AlertScheduler.BANNER_DISPLAY_MS
        assertFalse(scheduler.bannerVisible(nowMs))

        // Sampel risiko antara 5 dtk dan 60 dtk (risiko hilang di dtk-30, lalu
        // muncul lagi / state masih WARNING sesaat) — tidak boleh tampil lagi.
        var t = AlertScheduler.BANNER_DISPLAY_MS
        while (t < AlertScheduler.ALERT_INTERVAL_MS) {
            nowMs = t
            assertFalse("t=$t belum boleh tampil lagi", scheduler.shouldShowBanner())
            assertFalse(scheduler.bannerVisible(t))
            t += 1_000L
        }

        // Setelah interval 60 dtk penuh, tampilan berikutnya diizinkan.
        nowMs = AlertScheduler.ALERT_INTERVAL_MS
        assertTrue(scheduler.shouldShowBanner())
    }

    @Test
    fun `risiko hilang di detik 30 tidak ada tampilan berikutnya selama 3 menit`() {
        // Simulasi alur produksi: requestLevel hanya mengklaim slot selama risiko
        // masih ada (reason != null). Risiko hilang di dtk-30 → total 1 tampilan.
        val showTimes = mutableListOf<Long>()
        var visibleMs = 0L
        var t = 0L
        while (t <= 180_000L) {
            nowMs = t
            val riskActive = t < 30_000L
            if (riskActive && scheduler.shouldShowBanner()) showTimes += t
            if (scheduler.bannerVisible(t)) visibleMs += 200L
            t += 200L
        }
        assertEquals("hanya tampilan pertama", listOf(0L), showTimes)
        assertEquals("tampil 5 detik lalu hilang sendiri", AlertScheduler.BANNER_DISPLAY_MS, visibleMs)
    }

    @Test
    fun `toleransi pengikut slot tidak membuat suara terlewat satu menit`() {
        // Banner diklaim di t=0 dan t=60.000; suara (scheduler terpisah) diklaim
        // sedikit LEBIH LAMBAT pada slot pertama dan sedikit lebih cepat pada slot kedua.
        val voice = AlertScheduler { nowMs }
        val strict = AlertScheduler { nowMs }
        nowMs = 250L
        assertTrue(voice.shouldShowBanner(toleranceMs = AlertScheduler.BANNER_DISPLAY_MS))
        assertTrue(strict.shouldShowBanner())
        nowMs = 60_010L
        assertFalse("tanpa toleransi suara terlewat", strict.shouldShowBanner())
        assertTrue(voice.shouldShowBanner(toleranceMs = AlertScheduler.BANNER_DISPLAY_MS))
        // Toleransi tidak membuka slot jauh sebelum menit berikutnya.
        nowMs = 90_000L
        assertFalse(voice.shouldShowBanner(toleranceMs = AlertScheduler.BANNER_DISPLAY_MS))
    }

    @Test
    fun `gap antar tampilan selalu minimal 60 detik`() {
        val showTimes = mutableListOf<Long>()
        var t = 0L
        while (t <= 300_000L) {
            nowMs = t
            if (scheduler.shouldShowBanner()) showTimes += t
            t += 500L
        }
        assertTrue("minimal 2 tampilan, aktual ${showTimes.size}", showTimes.size >= 2)
        for (i in 1 until showTimes.size) {
            val gap = showTimes[i] - showTimes[i - 1]
            assertTrue("gap $gap ms < 60 dtk", gap >= AlertScheduler.ALERT_INTERVAL_MS)
        }
    }

    @Test
    fun `reset mengembalikan ke kondisi belum pernah tampil`() {
        val fresh = AlertScheduler { 0L }
        nowMs = 10_000L
        assertTrue(scheduler.shouldShowBanner())
        nowMs = 20_000L
        assertFalse(scheduler.shouldShowBanner())

        scheduler.reset()
        assertEquals(fresh.lastShownMs(), scheduler.lastShownMs())
        nowMs = 20_000L
        assertTrue("setelah reset tampilan pertama lolos", scheduler.shouldShowBanner())
    }

    @Test
    fun `bannerVisible sebelum tampilan pertama selalu false`() {
        val fresh = AlertScheduler { nowMs }
        nowMs = 100_000L
        assertFalse(fresh.bannerVisible(nowMs))
        assertFalse(fresh.bannerVisible(0L))
    }
}
