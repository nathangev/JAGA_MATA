package com.jagamata.app.service

import com.jagamata.app.detection.RiskReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Logika murni suara Kiko (poin #6) — tanpa pemutaran audio:
 * - [KikoVoiceEvent.nextClipIndex]: tanpa repeat dua kali berturut;
 * - [KikoVoiceEvent.resourceName]: mapping event → nama resource;
 * - [KikoVoiceEvent.playbackMode]: resource tidak ada → mode TTS fallback;
 * - [KikoVoiceEvent.fallbackSpeakTextRes]: semua event punya teks cadangan (string resource).
 */
class KikoVoiceEventTest {
    // ---------------------------------------------------------- nextClipIndex

    @Test
    fun `nextClipIndex tidak mengulang indeks yang sama dua kali berturut`() {
        val random = Random(42)
        val count = 3
        var last = -1
        repeat(200) {
            val idx = KikoVoiceEvent.nextClipIndex(last, count, random)
            assertTrue("idx $idx di luar 0 until $count", idx in 0 until count)
            if (last >= 0) {
                assertNotEquals("idx tidak boleh sama dengan last", last, idx)
            }
            last = idx
        }
    }

    @Test
    fun `nextClipIndex dengan dua variasi selalu bergantian ke kandidat lain`() {
        val random = Random(7)
        var last = 0
        repeat(50) {
            val idx = KikoVoiceEvent.nextClipIndex(last, 2, random)
            assertTrue(idx in 0..1)
            assertNotEquals(last, idx)
            last = idx
        }
    }

    @Test
    fun `nextClipIndex count=1 selalu 0`() {
        val random = Random(1)
        assertEquals(0, KikoVoiceEvent.nextClipIndex(-1, 1, random))
        assertEquals(0, KikoVoiceEvent.nextClipIndex(0, 1, random))
        assertEquals(0, KikoVoiceEvent.nextClipIndex(2, 1, random))
    }

    @Test
    fun `nextClipIndex last di luar range diacak normal`() {
        val random = Random(3)
        repeat(20) {
            val idx = KikoVoiceEvent.nextClipIndex(99, 3, random)
            assertTrue(idx in 0..2)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `nextClipIndex count=0 melempar IllegalArgumentException`() {
        KikoVoiceEvent.nextClipIndex(0, 0, Random(0))
    }

    // ---------------------------------------------------------- resource name

    @Test
    fun `resourceName memetakan semua event ke format kiko_event_n`() {
        val expected =
            mapOf(
                KikoVoiceEvent.TOO_CLOSE to "kiko_too_close_1",
                KikoVoiceEvent.BACK_TO_SAFE to "kiko_back_to_safe_2",
                KikoVoiceEvent.LOW_LIGHT to "kiko_low_light_3",
                KikoVoiceEvent.BAD_POSTURE to "kiko_bad_posture_1",
                KikoVoiceEvent.BREAK_START to "kiko_break_start_1",
                KikoVoiceEvent.BREAK_END to "kiko_break_end_2",
                KikoVoiceEvent.STREAK_REWARD to "kiko_streak_reward_1",
                KikoVoiceEvent.GREETING_MORNING to "kiko_greeting_morning_1",
                KikoVoiceEvent.GREETING_NOON to "kiko_greeting_noon_1",
                KikoVoiceEvent.GREETING_EVENING to "kiko_greeting_evening_1",
                KikoVoiceEvent.GREETING_NIGHT to "kiko_greeting_night_1",
            )
        // mapping value = event → (n) berbeda; hitung manual per kasus
        assertEquals("kiko_too_close_1", KikoVoiceEvent.resourceName(KikoVoiceEvent.TOO_CLOSE, 1))
        assertEquals("kiko_back_to_safe_2", KikoVoiceEvent.resourceName(KikoVoiceEvent.BACK_TO_SAFE, 2))
        assertEquals("kiko_low_light_3", KikoVoiceEvent.resourceName(KikoVoiceEvent.LOW_LIGHT, 3))
        assertEquals("kiko_bad_posture_1", KikoVoiceEvent.resourceName(KikoVoiceEvent.BAD_POSTURE, 1))
        assertEquals("kiko_break_start_1", KikoVoiceEvent.resourceName(KikoVoiceEvent.BREAK_START, 1))
        assertEquals("kiko_break_end_2", KikoVoiceEvent.resourceName(KikoVoiceEvent.BREAK_END, 2))
        assertEquals("kiko_streak_reward_1", KikoVoiceEvent.resourceName(KikoVoiceEvent.STREAK_REWARD, 1))
        assertEquals(
            "kiko_greeting_morning_1",
            KikoVoiceEvent.resourceName(KikoVoiceEvent.GREETING_MORNING, 1),
        )
        assertEquals("kiko_greeting_noon_1", KikoVoiceEvent.resourceName(KikoVoiceEvent.GREETING_NOON, 1))
        assertEquals(
            "kiko_greeting_evening_1",
            KikoVoiceEvent.resourceName(KikoVoiceEvent.GREETING_EVENING, 1),
        )
        assertEquals("kiko_greeting_night_1", KikoVoiceEvent.resourceName(KikoVoiceEvent.GREETING_NIGHT, 1))
        // pastikan tidak ada key yang terlewat
        assertEquals(KikoVoiceEvent.values().size, expected.keys.size)
    }

    @Test
    fun `resourceName selalu lowercase dengan prefix kiko_`() {
        for (event in KikoVoiceEvent.values()) {
            for (n in 1..3) {
                val name = KikoVoiceEvent.resourceName(event, n)
                assertEquals(name, name.lowercase())
                assertTrue(name.startsWith("kiko_"))
                assertTrue(name.endsWith("_$n"))
            }
        }
    }

    // ---------------------------------------------------------- playback mode

    @Test
    fun `playbackMode resource id 0 = TTS_FALLBACK`() {
        assertEquals(PlaybackMode.TTS_FALLBACK, KikoVoiceEvent.playbackMode(0))
        assertEquals(PlaybackMode.TTS_FALLBACK, KikoVoicePlayer.playbackMode(0))
    }

    @Test
    fun `playbackMode resource id positif = CLIP`() {
        assertEquals(PlaybackMode.CLIP, KikoVoiceEvent.playbackMode(1))
        assertEquals(PlaybackMode.CLIP, KikoVoicePlayer.playbackMode(2131427328))
    }

    // ---------------------------------------------------------- fallback text

    @Test
    fun `fallbackSpeakTextRes ada dan unik untuk semua event`() {
        val ids = KikoVoiceEvent.values().map { KikoVoiceEvent.fallbackSpeakTextRes(it) }
        ids.forEach { assertTrue("resource id harus valid", it != 0) }
        assertEquals("tiap event punya teks sendiri", ids.size, ids.toSet().size)
    }

    @Test
    fun `enum memuat 11 event sesuai spesifikasi`() {
        val expected =
            setOf(
                "TOO_CLOSE",
                "BACK_TO_SAFE",
                "LOW_LIGHT",
                "BAD_POSTURE",
                "BREAK_START",
                "BREAK_END",
                "STREAK_REWARD",
                "GREETING_MORNING",
                "GREETING_NOON",
                "GREETING_EVENING",
                "GREETING_NIGHT",
            )
        assertEquals(expected, KikoVoiceEvent.values().map { it.name }.toSet())
    }

    // ---------------------------------------------------------- risk mapping

    @Test
    fun `fromRiskReason memetakan tiga penyebab warning`() {
        assertEquals(KikoVoiceEvent.TOO_CLOSE, KikoVoiceEvent.fromRiskReason(RiskReason.DISTANCE))
        assertEquals(KikoVoiceEvent.LOW_LIGHT, KikoVoiceEvent.fromRiskReason(RiskReason.LOW_LIGHT))
        assertEquals(KikoVoiceEvent.BAD_POSTURE, KikoVoiceEvent.fromRiskReason(RiskReason.POSTURE))
    }

    @Test
    fun `fromRiskReason null menghasilkan null`() {
        assertEquals(null, KikoVoiceEvent.fromRiskReason(null))
    }

    // ---------------------------------------------------------- companion alias

    @Test
    fun `KikoVoicePlayer resourceName sama dengan KikoVoiceEvent`() {
        assertEquals(
            KikoVoiceEvent.resourceName(KikoVoiceEvent.TOO_CLOSE, 2),
            KikoVoicePlayer.resourceName(KikoVoiceEvent.TOO_CLOSE, 2),
        )
        assertNotNull(KikoVoicePlayer.nextClipIndex(0, 3, Random(0)))
    }
}
