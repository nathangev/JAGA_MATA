package com.jagamata.app.detection

import com.jagamata.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pemetaan (jarak, lux, pitch) → (level, penyebab, teks) banner (poin #1).
 *
 * Ambang default [Thresholds.DEFAULT] = 30 cm / 150 lux / 30°. Zona jarak sama
 * dengan Pantau: MERAH < ambang, KUNING < ambang + 15, HIJAU sisanya. Teks
 * banner harus mengikuti penyebab prioritas, BUKAN selalu teks jarak (regresi
 * bug: 41 cm + 143 lux dengan ambang 25 cm dulu menampilkan "jaga jarak").
 */
class RiskReasonTest {
    private val th = Thresholds.DEFAULT

    /** Ambang di foto bug: "minimal 25 cm" → hijau mulai 40 cm. */
    private val th25 = Thresholds.fromClose(closeEnterCm = 25f)

    @Test
    fun `jarak aman dan lux rendah menghasilkan LOW_LIGHT`() {
        // 41 cm = zona HIJAU (>= 25 + 15), 143 lux < 150 → penyebab hanya cahaya.
        val reasons = riskReasons(distanceCm = 41f, lux = 143f, pitchDeg = 10f, th = th25)
        assertEquals(setOf(RiskReason.LOW_LIGHT), reasons)
        assertEquals(
            "teks harus cahaya, bukan jarak",
            RiskReason.LOW_LIGHT,
            primaryReason(distanceCm = 41f, lux = 143f, pitchDeg = 10f, th = th25),
        )
    }

    @Test
    fun `semua aman menghasilkan kosong dan primary null`() {
        // Jarak zona hijau, lux di atas ambang, pitch di bawah ambang.
        val reasons = riskReasons(distanceCm = 60f, lux = 300f, pitchDeg = 5f, th = th)
        assertTrue(reasons.isEmpty())
        assertNull(primaryReason(distanceCm = 60f, lux = 300f, pitchDeg = 5f, th = th))
    }

    @Test
    fun `zona kuning termasuk penyebab jarak`() {
        // 35 cm dengan ambang 30 = KUNING (Pantau: "Mulai terlalu dekat") → DISTANCE.
        assertEquals(setOf(RiskReason.DISTANCE), riskReasons(distanceCm = 35f, lux = 300f, pitchDeg = 5f, th = th))
        // KUNING + gelap → jarak tetap menang (DISTANCE > LOW_LIGHT).
        assertEquals(RiskReason.DISTANCE, primaryReason(distanceCm = 35f, lux = 100f, pitchDeg = 5f, th = th))
    }

    @Test
    fun `prioritas DISTANCE lebih tinggi dari POSTURE dan LOW_LIGHT`() {
        // Ketiga penyebab aktif → DISTANCE.
        assertEquals(
            setOf(RiskReason.DISTANCE, RiskReason.LOW_LIGHT, RiskReason.POSTURE),
            riskReasons(distanceCm = 25f, lux = 100f, pitchDeg = 45f, th = th),
        )
        assertEquals(
            RiskReason.DISTANCE,
            primaryReason(distanceCm = 25f, lux = 100f, pitchDeg = 45f, th = th),
        )
        // DISTANCE + LOW_LIGHT (postur aman) → DISTANCE.
        assertEquals(
            RiskReason.DISTANCE,
            primaryReason(distanceCm = 25f, lux = 100f, pitchDeg = 10f, th = th),
        )
        // POSTURE + LOW_LIGHT (jarak aman) → POSTURE.
        assertEquals(
            RiskReason.POSTURE,
            primaryReason(distanceCm = 60f, lux = 100f, pitchDeg = 45f, th = th),
        )
    }

    @Test
    fun `null distance tidak menghasilkan DISTANCE`() {
        val reasons = riskReasons(distanceCm = null, lux = 300f, pitchDeg = 5f, th = th)
        assertFalse(reasons.contains(RiskReason.DISTANCE))
        assertNull(primaryReason(distanceCm = null, lux = 300f, pitchDeg = 5f, th = th))

        // Null distance + gelap → tetap LOW_LIGHT (penyebab lain aktif).
        assertEquals(
            RiskReason.LOW_LIGHT,
            primaryReason(distanceCm = null, lux = 100f, pitchDeg = 5f, th = th),
        )
        // Null distance + postur menunduk → tetap POSTURE.
        assertEquals(
            RiskReason.POSTURE,
            primaryReason(distanceCm = null, lux = 300f, pitchDeg = 45f, th = th),
        )
    }

    @Test
    fun `batas ambang tidak dianggap aktif`() {
        // Tepat di batas hijau (ambang + 15 = 45 cm) bukan DISTANCE; lux == ambang
        // bukan LOW_LIGHT; pitch == ambang bukan POSTURE (sama dengan state machine).
        val reasons =
            riskReasons(distanceCm = th.closeEnterCm + CAUTION_ZONE_MARGIN_CM, lux = 150f, pitchDeg = 30f, th = th)
        assertTrue(reasons.isEmpty())
    }

    @Test
    fun `teks banner mengikuti penyebab prioritas`() {
        // Kasus foto bug: 41 cm (hijau, ambang 25) + 143 lux → teks cahaya, bukan teks jarak.
        assertEquals(
            R.string.risk_low_light,
            warningTextRes(primaryReason(distanceCm = 41f, lux = 143f, pitchDeg = 10f, th = th25)),
        )
        // Postur + cahaya → postur (POSTURE > LOW_LIGHT).
        assertEquals(
            R.string.risk_posture,
            warningTextRes(primaryReason(distanceCm = 50f, lux = 100f, pitchDeg = 40f, th = th)),
        )
        // Jarak + postur + cahaya → teks jarak.
        assertEquals(
            R.string.overlay_warning_text,
            warningTextRes(primaryReason(distanceCm = 20f, lux = 100f, pitchDeg = 40f, th = th)),
        )
    }

    // ------------------------------------------- (jarak, lux, pitch) → (level, reason, teks)

    /** Jalankan state machine [durationMs] dengan sampel konstan → level akhir. */
    private fun levelAfter(
        thresholds: Thresholds,
        distanceCm: Float?,
        lux: Float?,
        pitchDeg: Float?,
        durationMs: Long = 15_000L,
    ): RiskLevel {
        val sm = DetectionStateMachine().apply { updateThresholds(thresholds) }
        var level = RiskLevel.OK
        var t = 0L
        while (t <= durationMs) {
            level =
                sm.onResult(
                    DetectionResult(
                        timestampMs = t,
                        faceHeightPx = 100f,
                        pitchDeg = pitchDeg,
                        lux = lux,
                        distanceCm = distanceCm,
                    ),
                )
            t += 200L
        }
        return level
    }

    @Test
    fun `pemetaan lengkap jarak aman lux rendah menghasilkan WARNING dan teks cahaya`() {
        val level = levelAfter(th25, distanceCm = 41f, lux = 143f, pitchDeg = 10f)
        assertEquals(RiskLevel.WARNING, level)
        val reason = bannerReason(level, 41f, 143f, 10f, th25)
        assertEquals(RiskReason.LOW_LIGHT, reason)
        assertEquals(R.string.risk_low_light, warningTextRes(reason))
    }

    @Test
    fun `pemetaan lengkap semua aman tidak ada banner`() {
        val level = levelAfter(th, distanceCm = 60f, lux = 300f, pitchDeg = 5f)
        assertEquals(RiskLevel.OK, level)
        assertNull("semua aman → tidak ada banner", bannerReason(level, 60f, 300f, 5f, th))
    }

    @Test
    fun `pemetaan lengkap zona hijau saat hysteresis tidak memunculkan banner jarak`() {
        // 41 cm ambang 25: Pantau sudah HIJAU, state machine masih WARNING (zona
        // aman state machine = ambang + 20 = 45 cm) → tidak boleh ada banner baru.
        val level = levelAfter(th25, distanceCm = 41f, lux = 300f, pitchDeg = 5f)
        assertEquals(RiskLevel.WARNING, level)
        assertNull(bannerReason(level, 41f, 300f, 5f, th25))
    }

    @Test
    fun `pemetaan lengkap zona kuning menghasilkan WARNING dan teks jarak`() {
        val level = levelAfter(th, distanceCm = 35f, lux = 300f, pitchDeg = 5f)
        assertEquals(RiskLevel.WARNING, level)
        val reason = bannerReason(level, 35f, 300f, 5f, th)
        assertEquals(RiskReason.DISTANCE, reason)
        assertEquals(R.string.overlay_warning_text, warningTextRes(reason))
    }

    @Test
    fun `pemetaan lengkap postur menunduk menghasilkan teks postur`() {
        val level = levelAfter(th, distanceCm = 60f, lux = 300f, pitchDeg = 45f)
        assertEquals(RiskLevel.WARNING, level)
        assertEquals(R.string.risk_posture, warningTextRes(bannerReason(level, 60f, 300f, 45f, th)))
    }

    @Test
    fun `BLOCKED selalu penyebab jarak dan OK tanpa banner`() {
        assertEquals(RiskReason.DISTANCE, bannerReason(RiskLevel.BLOCKED, 20f, 300f, 5f, th))
        assertNull(bannerReason(RiskLevel.OK, 20f, 100f, 45f, th))
    }
}
