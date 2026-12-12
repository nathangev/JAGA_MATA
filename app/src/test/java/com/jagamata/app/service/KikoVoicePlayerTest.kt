package com.jagamata.app.service

import android.app.NotificationManager
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Logika murni pemutar suara Kiko (poin #6): mode senyap/DND/volume media,
 * pemilihan suara TTS cadangan, dan kelengkapan skrip `tools/kiko_lines.csv`.
 */
class KikoVoicePlayerTest {
    private val normal = AudioManager.RINGER_MODE_NORMAL
    private val allowAll = NotificationManager.INTERRUPTION_FILTER_ALL

    @Test
    fun `normal dengan volume media boleh bersuara`() {
        assertFalse(KikoVoicePlayer.shouldStaySilent(normal, allowAll, mediaVolume = 7))
        assertFalse(
            KikoVoicePlayer.shouldStaySilent(normal, NotificationManager.INTERRUPTION_FILTER_UNKNOWN, mediaVolume = 7),
        )
    }

    @Test
    fun `mode senyap atau getar membuat Kiko diam`() {
        assertTrue(KikoVoicePlayer.shouldStaySilent(AudioManager.RINGER_MODE_SILENT, allowAll, 7))
        assertTrue(KikoVoicePlayer.shouldStaySilent(AudioManager.RINGER_MODE_VIBRATE, allowAll, 7))
    }

    @Test
    fun `jangan ganggu aktif membuat Kiko diam`() {
        assertTrue(KikoVoicePlayer.shouldStaySilent(normal, NotificationManager.INTERRUPTION_FILTER_PRIORITY, 7))
        assertTrue(KikoVoicePlayer.shouldStaySilent(normal, NotificationManager.INTERRUPTION_FILTER_NONE, 7))
        assertTrue(KikoVoicePlayer.shouldStaySilent(normal, NotificationManager.INTERRUPTION_FILTER_ALARMS, 7))
    }

    @Test
    fun `volume media nol membuat Kiko diam`() {
        assertTrue(KikoVoicePlayer.shouldStaySilent(normal, allowAll, mediaVolume = 0))
    }

    @Test
    fun `suara cadangan memilih perempuan id-ID offline yang terpasang`() {
        val candidates =
            listOf(
                TtsVoiceCandidate("en-us-x-female", isIndonesian = false, installed = true, needsNetwork = false, quality = 500),
                TtsVoiceCandidate("id-id-x-male-local", isIndonesian = true, installed = true, needsNetwork = false, quality = 400),
                TtsVoiceCandidate("id-id-x-female-network", isIndonesian = true, installed = true, needsNetwork = true, quality = 500),
                TtsVoiceCandidate("id-id-x-female-local", isIndonesian = true, installed = true, needsNetwork = false, quality = 300),
                TtsVoiceCandidate("id-id-x-female-missing", isIndonesian = true, installed = false, needsNetwork = false, quality = 500),
            )
        assertEquals("id-id-x-female-local", KikoVoicePlayer.pickFallbackVoiceName(candidates))
    }

    @Test
    fun `tanpa suara id-ID biarkan suara default engine`() {
        val candidates =
            listOf(TtsVoiceCandidate("en-us-x-female", isIndonesian = false, installed = true, needsNetwork = false, quality = 500))
        assertNull(KikoVoicePlayer.pickFallbackVoiceName(candidates))
        assertNull(KikoVoicePlayer.pickFallbackVoiceName(emptyList()))
    }

    @Test
    fun `skrip kalimat memuat 2-3 variasi untuk semua event dan cukup pendek`() {
        val csv = listOf(File("../tools/kiko_lines.csv"), File("tools/kiko_lines.csv")).firstOrNull { it.isFile }
        if (csv == null) return // dijalankan di luar root proyek — lewati tanpa gagal
        val rows =
            csv.readLines(Charsets.UTF_8)
                .drop(1)
                .filter { it.isNotBlank() }
                .map { line ->
                    val event = line.substringBefore(',')
                    val text = line.substringAfter(',').substringAfter(',').trim('"')
                    event to text
                }
        val perEvent = rows.groupBy({ it.first }, { it.second })
        for (event in KikoVoiceEvent.values()) {
            val lines = perEvent[event.name].orEmpty()
            assertTrue("$event butuh 2–3 variasi, ada ${lines.size}", lines.size in 2..3)
            lines.forEach { text ->
                // ±13 karakter/detik pada tempo anak yang pelan → ≤ 50 karakter ≈ ≤ 4 detik.
                assertTrue("\"$text\" terlalu panjang untuk klip ≤ 4 dtk", text.length <= MAX_LINE_CHARS)
            }
        }
        assertEquals("tidak ada event asing di CSV", KikoVoiceEvent.values().map { it.name }.toSet(), perEvent.keys)
    }

    private companion object {
        const val MAX_LINE_CHARS = 50
    }
}
