package com.jagamata.app.ui.components

import com.jagamata.app.detection.CAUTION_ZONE_MARGIN_CM

/**
 * Pemetaan jarak → ekspresi Kiko untuk zona risiko jarak (banding ketat `<`,
 * konsisten dengan `DetectionStateMachine` yang memakai `distance < closeEnterCm`).
 *
 * - null (wajah tidak terdeteksi) → [KikoExpression.NETRAL]
 * - MERAH (terlalu dekat, `< thresholdCm`) → [KikoExpression.FOKUS_PENGARIS]
 * - KUNING (zona hati-hati, `< thresholdCm + CAUTION_ZONE_MARGIN_CM` = +15 cm) → [KikoExpression.FOKUS]
 * - HIJAU (aman) → [KikoExpression.BANGGA]
 *
 * Catat batas: `distanceCm == thresholdCm` TIDAK masuk merah (banding ketat),
 * jadi masuk kuning; `distanceCm == thresholdCm + 15f` tidak lagi `< threshold+15`,
 * jadi masuk hijau. Batas kuning sama dengan penyebab banner jarak (poin #1).
 */
fun kikoExpressionFor(
    distanceCm: Float?,
    thresholdCm: Float,
): KikoExpression =
    when {
        distanceCm == null -> KikoExpression.NETRAL
        distanceCm < thresholdCm -> KikoExpression.FOKUS_PENGARIS
        distanceCm < thresholdCm + CAUTION_ZONE_MARGIN_CM -> KikoExpression.FOKUS
        else -> KikoExpression.BANGGA
    }
