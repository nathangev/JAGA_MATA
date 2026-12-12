package com.jagamata.app.detection

import androidx.annotation.StringRes
import com.jagamata.app.R

/**
 * Lebar zona KUNING (hati-hati) di atas ambang jarak: `[ambang, ambang + 15)`.
 * Satu sumber untuk zona jarak yang dilihat anak — halaman Pantau
 * (`kikoExpressionFor`, poin #8) dan penyebab banner [RiskReason.DISTANCE]
 * (poin #1) — supaya banner jarak tidak muncul saat Pantau sudah HIJAU.
 */
const val CAUTION_ZONE_MARGIN_CM = 15f

/**
 * Penyebab risiko pada level WARNING (poin #1) — dipakai untuk memilih teks
 * banner yang sesuai kondisi nyata (bukan selalu teks jarak).
 */
enum class RiskReason {
    DISTANCE,
    LOW_LIGHT,
    POSTURE,
    ;

    companion object {
        /** Urutan prioritas tampil: DISTANCE > POSTURE > LOW_LIGHT. */
        val PRIORITY: List<RiskReason> = listOf(DISTANCE, POSTURE, LOW_LIGHT)
    }
}

/**
 * Hitung semua penyebab risiko aktif dari satu sampel terhadap [th]:
 * - jarak di zona MERAH/KUNING (`< closeEnterCm + CAUTION_ZONE_MARGIN_CM`)
 *   → [RiskReason.DISTANCE]; zona HIJAU (sama dengan Pantau) bukan risiko
 * - lux < [Thresholds.lux] → [RiskReason.LOW_LIGHT]
 * - pitch > [Thresholds.pitchDeg] → [RiskReason.POSTURE]
 *
 * `null` pada salah satu nilai = fitur tidak terdeteksi → penyebab terkait
 * TIDAK dianggap aktif (US-03: null bukan 0).
 */
fun riskReasons(
    distanceCm: Float?,
    lux: Float?,
    pitchDeg: Float?,
    th: Thresholds,
): Set<RiskReason> {
    val reasons = LinkedHashSet<RiskReason>()
    if (distanceCm != null && distanceCm < th.closeEnterCm + CAUTION_ZONE_MARGIN_CM) reasons += RiskReason.DISTANCE
    if (lux != null && lux < th.lux) reasons += RiskReason.LOW_LIGHT
    if (pitchDeg != null && pitchDeg > th.pitchDeg) reasons += RiskReason.POSTURE
    return reasons
}

/**
 * Penyebab dengan prioritas tertinggi ([RiskReason.PRIORITY]: DISTANCE >
 * POSTURE > LOW_LIGHT), atau `null` bila tidak ada penyebab aktif.
 */
fun primaryReason(
    distanceCm: Float?,
    lux: Float?,
    pitchDeg: Float?,
    th: Thresholds,
): RiskReason? = RiskReason.PRIORITY.firstOrNull { it in riskReasons(distanceCm, lux, pitchDeg, th) }

/**
 * Pemetaan (level, jarak, lux, pitch) → penyebab banner (poin #1), dipakai
 * DetectionForegroundService sebelum meminta overlay:
 * - [RiskLevel.OK] → `null` (tidak ada banner; banner & notifikasi alert ditutup)
 * - [RiskLevel.BLOCKED] → [RiskReason.DISTANCE] (sheet layar penuh, aturan sendiri)
 * - [RiskLevel.WARNING] → [primaryReason]; `null` bila semua penyebab sudah aman
 *   tetapi state masih menunggu hysteresis (mis. 41 cm di zona hijau) → tidak
 *   ada banner BARU (bukan teks jarak yang salah).
 */
fun bannerReason(
    level: RiskLevel,
    distanceCm: Float?,
    lux: Float?,
    pitchDeg: Float?,
    th: Thresholds,
): RiskReason? =
    when (level) {
        RiskLevel.OK -> null
        RiskLevel.BLOCKED -> RiskReason.DISTANCE
        RiskLevel.WARNING -> primaryReason(distanceCm, lux, pitchDeg, th)
    }

/**
 * Resource teks banner WARNING untuk [reason] (poin #1) — satu sumber untuk
 * overlay sistem (OverlayService) dan banner in-app (AppWarningBanner).
 * DISTANCE/null → `overlay_warning_text` (format `%1$d` = ambang cm aktif).
 */
@StringRes
fun warningTextRes(reason: RiskReason?): Int =
    when (reason) {
        RiskReason.LOW_LIGHT -> R.string.risk_low_light
        RiskReason.POSTURE -> R.string.risk_posture
        RiskReason.DISTANCE, null -> R.string.overlay_warning_text
    }
