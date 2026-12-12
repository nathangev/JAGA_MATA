package com.jagamata.app.ui.child

import com.jagamata.app.ui.components.KikoExpression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Poin 11: mood Kiko Beranda — data murni (ekspresi + kalimat + bobot)
 * dan pemilih kontekstual. Logic tanpa Compose/Android.
 */
class KikoMoodTest {
    @Test
    fun `semua 8 mood punya minimal 2 kalimat`() {
        assertEquals(8, KikoMood.ALL.size)
        for (mood in KikoMood.ALL) {
            assertTrue(
                "${mood.name} harus punya ≥2 kalimat, actual=${mood.sentenceResIds.size}",
                mood.sentenceResIds.size >= 2,
            )
        }
    }

    @Test
    fun `semua 8 ekspresi KikoExpression tercakup tepat sekali`() {
        val expressions = KikoMood.ALL.map { it.expression }.toSet()
        assertEquals(KikoExpression.values().toSet(), expressions)
        assertEquals(8, expressions.size)
    }

    @Test
    fun `malam menaikkan bobot NGANTUK dibanding siang`() {
        val malam = moodWeights(MoodContext(hour = 22, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false))
        val siang = moodWeights(MoodContext(hour = 14, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false))
        assertTrue(
            "NGANTUK malam (${malam[KikoMood.NGANTUK]}) harus > siang (${siang[KikoMood.NGANTUK]})",
            malam.getValue(KikoMood.NGANTUK) > siang.getValue(KikoMood.NGANTUK),
        )
        // Pagi tetap condong SENANG, bukan NGANTUK.
        val pagi = moodWeights(MoodContext(hour = 8, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false))
        assertTrue(pagi.getValue(KikoMood.SENANG) > pagi.getValue(KikoMood.NGANTUK))
    }

    @Test
    fun `pickMood tidak mengembalikan mood yang sama dengan previous`() {
        val random = Random(0)
        val ctx = MoodContext(hour = 12, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false)
        var previous: KikoMood? = null
        repeat(50) {
            val mood = pickMood(ctx, previous, random)
            if (previous != null) {
                assertNotEquals("iterasi $it tidak boleh ulang mood", previous, mood)
            }
            previous = mood
        }
    }

    @Test
    fun `SAFE mendominasi bobot BANGGA`() {
        val weights =
            moodWeights(
                MoodContext(hour = 15, avgStatus = AvgStatus.SAFE, playTimeNearLimit = false, streakUp = false),
            )
        val maxMood = weights.maxBy { it.value }.key
        assertEquals(KikoMood.BANGGA, maxMood)
        // Dominasi ketat: BANGGA > semua mood lain
        val bangga = weights.getValue(KikoMood.BANGGA)
        for ((mood, w) in weights) {
            if (mood != KikoMood.BANGGA) {
                assertTrue("BANGGA($bangga) harus > ${mood.name}($w)", bangga > w)
            }
        }
    }

    @Test
    fun `DANGER mendominasi bobot FOKUS_PENGARIS`() {
        val weights =
            moodWeights(
                MoodContext(hour = 15, avgStatus = AvgStatus.DANGER, playTimeNearLimit = false, streakUp = false),
            )
        val maxMood = weights.maxBy { it.value }.key
        assertEquals(KikoMood.FOKUS_PENGARIS, maxMood)
        val fokus = weights.getValue(KikoMood.FOKUS_PENGARIS)
        for ((mood, w) in weights) {
            if (mood != KikoMood.FOKUS_PENGARIS) {
                assertTrue("FOKUS_PENGARIS($fokus) harus > ${mood.name}($w)", fokus > w)
            }
        }
    }

    @Test
    fun `semua mood tercapai dalam 200 pick dengan berbagai seed`() {
        val contexts =
            listOf(
                MoodContext(hour = 8, avgStatus = AvgStatus.SAFE, playTimeNearLimit = false, streakUp = true),
                MoodContext(hour = 15, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false),
                MoodContext(hour = 22, avgStatus = AvgStatus.DANGER, playTimeNearLimit = true, streakUp = false),
            )
        val seeds = listOf(0L, 1L, 42L, 123L, 999L)
        for (ctx in contexts) {
            for (seed in seeds) {
                val random = Random(seed)
                val seen = mutableSetOf<KikoMood>()
                var previous: KikoMood? = null
                repeat(200) {
                    val mood = pickMood(ctx, previous, random)
                    seen.add(mood)
                    previous = mood
                }
                assertEquals(
                    "ctx=$ctx seed=$seed harus melihat semua mood",
                    KikoMood.ALL.size,
                    seen.size,
                )
            }
        }
    }

    @Test
    fun `pickSentenceIndex SENANG mengikuti jam`() {
        val morning = MoodContext(hour = 7, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false)
        val noon = MoodContext(hour = 13, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false)
        val night = MoodContext(hour = 22, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false)
        assertEquals(0, pickSentenceIndex(KikoMood.SENANG, morning))
        assertEquals(1, pickSentenceIndex(KikoMood.SENANG, noon))
        assertEquals(3, pickSentenceIndex(KikoMood.SENANG, night))
    }

    @Test
    fun `selectKikoMood selalu mengembalikan mood valid`() {
        val moods =
            setOf(
                selectKikoMood(MoodContext(8, AvgStatus.SAFE, false, true)),
                selectKikoMood(MoodContext(22, AvgStatus.DANGER, true, false)),
                selectKikoMood(MoodContext(12, AvgStatus.NONE, false, false)),
            )
        for (mood in moods) {
            assertTrue(mood in KikoMood.ALL)
        }
    }

    @Test
    fun `waktu main dekat batas menaikkan bobot NGANTUK`() {
        val near =
            moodWeights(
                MoodContext(hour = 15, avgStatus = AvgStatus.NONE, playTimeNearLimit = true, streakUp = false),
            )
        val normal =
            moodWeights(
                MoodContext(hour = 15, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false),
            )
        assertTrue(
            near.getValue(KikoMood.NGANTUK) > normal.getValue(KikoMood.NGANTUK),
        )
    }

    @Test
    fun `streak up menaikkan bobot BANGGA`() {
        val withStreak =
            moodWeights(
                MoodContext(hour = 15, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = true),
            )
        val without =
            moodWeights(
                MoodContext(hour = 15, avgStatus = AvgStatus.NONE, playTimeNearLimit = false, streakUp = false),
            )
        assertTrue(
            withStreak.getValue(KikoMood.BANGGA) > without.getValue(KikoMood.BANGGA),
        )
    }

    @Test
    fun `semua id kalimat unik antar mood`() {
        val ids = KikoMood.ALL.flatMap { it.sentenceResIds }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `pagi paling condong SENANG`() {
        val weights = moodWeights(ctx(hour = 7))
        val senang = weights.getValue(KikoMood.SENANG)
        for ((mood, w) in weights) {
            if (mood != KikoMood.SENANG) assertTrue("SENANG($senang) > ${mood.name}($w)", senang > w)
        }
    }

    @Test
    fun `waspada paling condong FOKUS_PENGARIS`() {
        val weights = moodWeights(ctx(hour = 15, avgStatus = AvgStatus.WARNING))
        assertEquals(KikoMood.FOKUS_PENGARIS, weights.maxBy { it.value }.key)
    }

    @Test
    fun `malam - NGANTUK muncul jauh lebih sering daripada siang`() {
        val malam = frequency(ctx(hour = 22), KikoMood.NGANTUK)
        val siang = frequency(ctx(hour = 14), KikoMood.NGANTUK)
        assertTrue("frekuensi NGANTUK malam ($malam) harus > siang ($siang)", malam > siang)
        // Batas jam: 21:00 sudah malam, 20:59 belum.
        assertTrue(isNightHour(21))
        assertTrue(isNightHour(3))
        assertFalse(isNightHour(20))
        assertFalse(isNightHour(5))
    }

    @Test
    fun `waktu main hampir habis - NGANTUK lebih sering`() {
        val near = frequency(ctx(hour = 14, playTimeNearLimit = true), KikoMood.NGANTUK)
        val normal = frequency(ctx(hour = 14), KikoMood.NGANTUK)
        assertTrue("NGANTUK dekat batas ($near) > normal ($normal)", near > normal)
    }

    @Test
    fun `tidak ada mood berulang berturut-turut di semua konteks`() {
        val contexts =
            listOf(
                ctx(hour = 7),
                ctx(hour = 22, playTimeNearLimit = true),
                ctx(hour = 15, avgStatus = AvgStatus.SAFE, streakUp = true),
                ctx(hour = 15, avgStatus = AvgStatus.DANGER),
            )
        for (c in contexts) {
            val random = Random(7)
            var previous: KikoMood? = null
            repeat(500) {
                val mood = pickMood(c, previous, random)
                assertNotEquals("ctx=$c iterasi $it", previous, mood)
                previous = mood
            }
        }
    }

    @Test
    fun `BANGGA memakai kalimat streak saat streak naik`() {
        val idx = pickSentenceIndex(KikoMood.BANGGA, ctx(hour = 15, avgStatus = AvgStatus.SAFE, streakUp = true))
        assertEquals(KikoMood.BANGGA_STREAK_INDEX, idx)
    }

    @Test
    fun `BANGGA tanpa streak memuji jarak aman atau pujian umum`() {
        assertEquals(
            KikoMood.BANGGA_SAFE_INDEX,
            pickSentenceIndex(KikoMood.BANGGA, ctx(hour = 15, avgStatus = AvgStatus.SAFE)),
        )
        assertEquals(
            KikoMood.BANGGA_GENERIC_INDEX,
            pickSentenceIndex(KikoMood.BANGGA, ctx(hour = 15, avgStatus = AvgStatus.NONE)),
        )
    }

    @Test
    fun `NGANTUK - kalimat sudah malam hanya di malam hari`() {
        assertEquals(KikoMood.NGANTUK_NIGHT_INDEX, pickSentenceIndex(KikoMood.NGANTUK, ctx(hour = 22)))
        val random = Random(3)
        repeat(50) {
            val idx = pickSentenceIndex(KikoMood.NGANTUK, ctx(hour = 14, playTimeNearLimit = true), random)
            assertNotEquals(KikoMood.NGANTUK_NIGHT_INDEX, idx)
            assertTrue(idx in KikoMood.NGANTUK.sentenceResIds.indices)
        }
    }

    @Test
    fun `interval rotasi otomatis 6 sampai 8 detik`() {
        assertTrue(KIKO_ROTATION_MIN_MS >= 6_000L)
        assertTrue(KIKO_ROTATION_MAX_MS <= 8_000L)
        assertTrue(KIKO_ROTATION_MIN_MS <= KIKO_ROTATION_MAX_MS)
        val random = Random(11)
        repeat(200) {
            val delay = nextRotationDelayMs(random)
            assertTrue("delay=$delay", delay in KIKO_ROTATION_MIN_MS..KIKO_ROTATION_MAX_MS)
        }
    }

    @Test
    fun `hapus animasi sistem mematikan gerak tetapi bukan pergantian mood`() {
        assertFalse(motionEnabledFor(0f))
        assertTrue(motionEnabledFor(1f))
        assertTrue(motionEnabledFor(0.5f))
        // Pemilih mood tidak bergantung pada setelan animasi → tetap berganti.
        val ctx = ctx(hour = 12)
        val first = pickMood(ctx, null, Random(1))
        assertNotEquals(first, pickMood(ctx, first, Random(2)))
    }

    private fun ctx(
        hour: Int,
        avgStatus: AvgStatus = AvgStatus.NONE,
        playTimeNearLimit: Boolean = false,
        streakUp: Boolean = false,
    ) = MoodContext(hour = hour, avgStatus = avgStatus, playTimeNearLimit = playTimeNearLimit, streakUp = streakUp)

    /** Frekuensi [target] pada rotasi berantai (tanpa ulang berurutan), beberapa seed. */
    private fun frequency(
        ctx: MoodContext,
        target: KikoMood,
    ): Int {
        var count = 0
        for (seed in 0L until 5L) {
            val random = Random(seed)
            var previous: KikoMood? = null
            repeat(1_000) {
                val mood = pickMood(ctx, previous, random)
                if (mood == target) count++
                previous = mood
            }
        }
        return count
    }
}
