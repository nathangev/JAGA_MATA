package com.jagamata.app.ui

import com.jagamata.app.ui.components.KikoExpression
import com.jagamata.app.ui.components.kikoExpressionFor
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Poin 8: pemetaan jarak → ekspresi Kiko di halaman Pantau.
 *
 * Zona memakai banding ketat `<` (konsisten dengan DetectionStateMachine):
 * - MERAH: `< thresholdCm` → FOKUS_PENGARIS
 * - KUNING: `< thresholdCm + 15f` → FOKUS
 * - HIJAU: selain itu → BANGGA
 * - null → NETRAL
 */
class KikoExpressionTest {
    @Test
    fun `merah - jarak di bawah ambang memakai FOKUS_PENGARIS`() {
        assertEquals(
            KikoExpression.FOKUS_PENGARIS,
            kikoExpressionFor(distanceCm = 20f, thresholdCm = 30f),
        )
    }

    @Test
    fun `kuning - jarak di zona hati-hati memakai FOKUS`() {
        // 30 <= 40 < 45
        assertEquals(
            KikoExpression.FOKUS,
            kikoExpressionFor(distanceCm = 40f, thresholdCm = 30f),
        )
    }

    @Test
    fun `hijau - jarak aman memakai BANGGA`() {
        assertEquals(
            KikoExpression.BANGGA,
            kikoExpressionFor(distanceCm = 60f, thresholdCm = 30f),
        )
    }

    @Test
    fun `null - wajah tidak terdeteksi memakai NETRAL`() {
        assertEquals(
            KikoExpression.NETRAL,
            kikoExpressionFor(distanceCm = null, thresholdCm = 30f),
        )
    }

    @Test
    fun `edge - jarak sama dengan ambang masuk kuning bukan merah`() {
        // Banding ketat `<`: 30 < 30 false → jatuh ke zona kuning (30 < 45).
        // Konsisten dengan DetectionStateMachine (`distance < closeEnterCm`).
        assertEquals(
            KikoExpression.FOKUS,
            kikoExpressionFor(distanceCm = 30f, thresholdCm = 30f),
        )
    }

    @Test
    fun `edge - jarak sama dengan ambang plus 15 masuk hijau`() {
        // Banding ketat `<`: 45 < 45 false → jatuh ke else (hijau).
        assertEquals(
            KikoExpression.BANGGA,
            kikoExpressionFor(distanceCm = 45f, thresholdCm = 30f),
        )
    }
}
