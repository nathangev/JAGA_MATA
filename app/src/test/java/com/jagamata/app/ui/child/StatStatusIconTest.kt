package com.jagamata.app.ui.child

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Poin 4: chip status Beranda — ikon mengikuti status
 * (AMAN=centang, WASPADA=peringatan, BAHAYA=bahaya, tanpa data=info).
 * Logic murni tanpa Compose/Android.
 */
class StatStatusIconTest {
    @Test
    fun `rata-rata nol atau kurang adalah NO_DATA`() {
        assertEquals(StatStatus.NO_DATA, statStatusFor(avgDistanceCm = 0, closeCm = 30f, safeCm = 50f))
        assertEquals(StatStatus.NO_DATA, statStatusFor(avgDistanceCm = -5, closeCm = 30f, safeCm = 50f))
    }

    @Test
    fun `jarak di bawah ambang dekat adalah DANGER`() {
        assertEquals(StatStatus.DANGER, statStatusFor(avgDistanceCm = 20, closeCm = 30f, safeCm = 50f))
        assertEquals(StatStatus.DANGER, statStatusFor(avgDistanceCm = 29, closeCm = 30f, safeCm = 50f))
    }

    @Test
    fun `jarak antara ambang dekat dan zona aman adalah WARNING`() {
        assertEquals(StatStatus.WARNING, statStatusFor(avgDistanceCm = 30, closeCm = 30f, safeCm = 50f))
        assertEquals(StatStatus.WARNING, statStatusFor(avgDistanceCm = 49, closeCm = 30f, safeCm = 50f))
    }

    @Test
    fun `jarak pada atau di atas zona aman adalah SAFE`() {
        assertEquals(StatStatus.SAFE, statStatusFor(avgDistanceCm = 50, closeCm = 30f, safeCm = 50f))
        assertEquals(StatStatus.SAFE, statStatusFor(avgDistanceCm = 75, closeCm = 30f, safeCm = 50f))
    }

    @Test
    fun `ikon mengikuti status untuk semua zona`() {
        assertEquals(StatusIconType.CHECK, statusIconTypeFor(StatStatus.SAFE))
        assertEquals(StatusIconType.WARNING, statusIconTypeFor(StatStatus.WARNING))
        assertEquals(StatusIconType.DANGER, statusIconTypeFor(StatStatus.DANGER))
        assertEquals(StatusIconType.INFO, statusIconTypeFor(StatStatus.NO_DATA))
    }

    @Test
    fun `waspada tidak memakai ikon centang`() {
        val icon = statusIconTypeFor(StatStatus.WARNING)
        assertEquals(StatusIconType.WARNING, icon)
        assertEquals(false, icon == StatusIconType.CHECK)
    }

    @Test
    fun `waktu main - status dari kuota harian bukan status jarak`() {
        assertEquals(StatStatus.NO_DATA, playTimeStatusFor(playTimeMinutes = 0, dailyLimitMinutes = 60))
        assertEquals(StatStatus.SAFE, playTimeStatusFor(playTimeMinutes = 30, dailyLimitMinutes = 60))
        assertEquals(StatStatus.SAFE, playTimeStatusFor(playTimeMinutes = 47, dailyLimitMinutes = 60))
        assertEquals(StatStatus.WARNING, playTimeStatusFor(playTimeMinutes = 48, dailyLimitMinutes = 60))
        assertEquals(StatStatus.WARNING, playTimeStatusFor(playTimeMinutes = 59, dailyLimitMinutes = 60))
        assertEquals(StatStatus.DANGER, playTimeStatusFor(playTimeMinutes = 60, dailyLimitMinutes = 60))
        assertEquals(StatStatus.DANGER, playTimeStatusFor(playTimeMinutes = 90, dailyLimitMinutes = 60))
        // Tanpa batas harian → tidak pernah waspada.
        assertEquals(StatStatus.SAFE, playTimeStatusFor(playTimeMinutes = 500, dailyLimitMinutes = 0))
    }

    @Test
    fun `mendekati batas mulai 80 persen kuota`() {
        assertEquals(false, isPlayTimeNearLimit(playTimeMinutes = 47, dailyLimitMinutes = 60))
        assertEquals(true, isPlayTimeNearLimit(playTimeMinutes = 48, dailyLimitMinutes = 60))
        assertEquals(false, isPlayTimeNearLimit(playTimeMinutes = 100, dailyLimitMinutes = 0))
    }

    @Test
    fun `ikon chip waktu main hampir batas adalah peringatan bukan centang`() {
        val icon = statusIconTypeFor(playTimeStatusFor(playTimeMinutes = 50, dailyLimitMinutes = 60))
        assertEquals(StatusIconType.WARNING, icon)
    }
}
