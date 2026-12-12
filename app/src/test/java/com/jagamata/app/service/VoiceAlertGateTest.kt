package com.jagamata.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [VoiceAlertGate] (poin #6 + #7): suara peringatan maks 1x per menit. */
class VoiceAlertGateTest {
    private var nowMs = 0L
    private val gate = VoiceAlertGate { nowMs }

    @Test
    fun `suara BLOCKED tiap 4 detik selama 3 menit hanya bunyi 3-4 kali`() {
        var count = 0
        var t = 0L
        while (t <= 180_000L) {
            nowMs = t
            if (gate.allow(KikoVoiceEvent.TOO_CLOSE)) count++
            t += 4_000L
        }
        assertTrue("aktual $count", count in 3..4)
    }

    @Test
    fun `peringatan jarak lalu cahaya dalam 1 menit berbagi slot yang sama`() {
        nowMs = 0L
        assertTrue(gate.allow(KikoVoiceEvent.TOO_CLOSE))
        nowMs = 20_000L
        assertFalse(gate.allow(KikoVoiceEvent.LOW_LIGHT))
        assertFalse(gate.allow(KikoVoiceEvent.BAD_POSTURE))
        nowMs = 60_000L
        assertTrue(gate.allow(KikoVoiceEvent.LOW_LIGHT))
    }

    @Test
    fun `kembali aman punya jendela sendiri dan tidak terus berulang`() {
        nowMs = 0L
        assertTrue(gate.allow(KikoVoiceEvent.TOO_CLOSE))
        nowMs = 5_000L
        assertTrue(gate.allow(KikoVoiceEvent.BACK_TO_SAFE))
        nowMs = 15_000L
        assertFalse(gate.allow(KikoVoiceEvent.BACK_TO_SAFE))
    }

    @Test
    fun `event eksplisit selalu lolos`() {
        nowMs = 0L
        repeat(5) {
            assertTrue(gate.allow(KikoVoiceEvent.BREAK_START))
            assertTrue(gate.allow(KikoVoiceEvent.GREETING_MORNING))
        }
    }

    @Test
    fun `reset membuka slot lagi`() {
        nowMs = 0L
        assertTrue(gate.allow(KikoVoiceEvent.TOO_CLOSE))
        assertFalse(gate.allow(KikoVoiceEvent.TOO_CLOSE))
        gate.reset()
        assertEquals(true, gate.allow(KikoVoiceEvent.TOO_CLOSE))
    }

    @Test
    fun `suara pengikut banner tidak terlewat karena selisih klaim beberapa ms`() {
        // Banner WARNING diklaim scheduler banner di t=0 dan t=60.000; suara
        // diklaim setelah baca DataStore (lebih lambat 300 ms di slot pertama,
        // 50 ms di slot kedua) → tetap bunyi tiap banner, maks 1x/menit.
        nowMs = 300L
        assertTrue(gate.allow(KikoVoiceEvent.TOO_CLOSE, followsBanner = true))
        nowMs = 60_050L
        assertTrue(gate.allow(KikoVoiceEvent.LOW_LIGHT, followsBanner = true))
        // Suara BLOCKED tanpa banner dalam menit yang sama tetap ditahan.
        nowMs = 80_000L
        assertFalse(gate.allow(KikoVoiceEvent.TOO_CLOSE))
    }
}
