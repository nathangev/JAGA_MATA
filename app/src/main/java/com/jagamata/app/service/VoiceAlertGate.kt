package com.jagamata.app.service

/**
 * Gerbang jadwal suara Kiko (poin #6 + #7) — murni Kotlin, clock diinjeksi
 * (produksi: `SystemClock.elapsedRealtime()`).
 *
 * - Suara peringatan ([KikoVoiceEvent.TOO_CLOSE], [KikoVoiceEvent.LOW_LIGHT],
 *   [KikoVoiceEvent.BAD_POSTURE]) berbagi SATU [AlertScheduler]: maks 1x per
 *   [AlertScheduler.ALERT_INTERVAL_MS], termasuk suara dari overlay BLOCKED
 *   (sheet BLOCKED boleh tampil ulang tiap beberapa detik, suaranya tidak).
 * - Suara yang ikut banner WARNING (`followsBanner = true`) sudah dijadwalkan
 *   scheduler banner di OverlayService; gerbang ini hanya memberi toleransi
 *   selama jendela banner ([AlertScheduler.BANNER_DISPLAY_MS]) supaya selisih
 *   beberapa ms antar-klaim tidak membuat suara terlewat satu menit penuh.
 * - [KikoVoiceEvent.BACK_TO_SAFE] punya jendela 60 dtk sendiri supaya
 *   bolak-balik aman/waspada tidak membuat Kiko bicara terus.
 * - Event lain (istirahat, sapaan, streak) dipicu eksplisit → selalu lolos.
 */
class VoiceAlertGate(
    now: () -> Long,
) {
    private val alertScheduler = AlertScheduler(now)
    private val safeScheduler = AlertScheduler(now)

    /** True bila [event] boleh dibunyikan sekarang; slot jadwal ikut diklaim. */
    fun allow(
        event: KikoVoiceEvent,
        followsBanner: Boolean = false,
    ): Boolean {
        val toleranceMs = if (followsBanner) AlertScheduler.BANNER_DISPLAY_MS else 0L
        return when (event) {
            KikoVoiceEvent.TOO_CLOSE,
            KikoVoiceEvent.LOW_LIGHT,
            KikoVoiceEvent.BAD_POSTURE,
            -> alertScheduler.shouldShowBanner(toleranceMs)
            KikoVoiceEvent.BACK_TO_SAFE -> safeScheduler.shouldShowBanner()
            else -> true
        }
    }

    /** Kembali ke kondisi awal (mis. setelah jeda / service berhenti). */
    fun reset() {
        alertScheduler.reset()
        safeScheduler.reset()
    }
}
