package com.jagamata.app.service

/**
 * Jadwal peringatan WARNING global (poin #7) — murni Kotlin, clock diinjeksi
 * (pemakaian produksi: `SystemClock.elapsedRealtime()`).
 *
 * Aturan:
 * - [ALERT_INTERVAL_MS] (60 detik): jarak minimal antar-peringatan. Tampilan
 *   pertama SELALU lolos; re-show hanya setelah interval penuh.
 * - [BANNER_DISPLAY_MS] (5 detik): lama banner tampil sebelum hilang sendiri.
 *
 * Ini SATU-SATUNYA tempat konstanta jadwal peringatan: banner WARNING
 * (overlay sistem / in-app), notifikasi fallback tanpa izin overlay, dan
 * suara Kiko ([VoiceAlertGate]) semuanya memakai [ALERT_INTERVAL_MS] /
 * [BANNER_DISPLAY_MS] dari sini.
 *
 * Catatan: overlay BLOCKED TIDAK melewati scheduler ini — sheet layar penuh
 * memakai aturannya sendiri (re-show via `OverlayService.shouldResendIntent`).
 * Satu "peringatan" WARNING = banner 5 dtk + suara Kiko bersamaan.
 */
class AlertScheduler(
    private val now: () -> Long,
) {
    private var lastShownAtMs: Long = NEVER_SHOWN

    /**
     * Klaim slot peringatan berikutnya. Mengembalikan `true` hanya bila jarak
     * dari tampilan terakhir sudah >= [ALERT_INTERVAL_MS] (atau belum pernah
     * tampil); saat `true`, waktu tampilan dicatat sehingga panggilan berikutnya
     * dalam 60 detik selalu `false`.
     *
     * [toleranceMs] (>= 0) hanya untuk pengikut slot yang SUDAH diputuskan
     * scheduler lain (suara Kiko yang ikut banner): selisih beberapa ms antara
     * klaim banner dan klaim suara tidak boleh membuat suara terlewat 1 menit.
     */
    @Synchronized
    fun shouldShowBanner(toleranceMs: Long = 0L): Boolean {
        val t = now()
        if (lastShownAtMs != NEVER_SHOWN && t - lastShownAtMs < ALERT_INTERVAL_MS - toleranceMs) {
            return false
        }
        lastShownAtMs = t
        return true
    }

    /** True bila banner dari tampilan terakhir masih dalam jendela 5 detik. */
    fun bannerVisible(nowMs: Long): Boolean = lastShownAtMs != NEVER_SHOWN && nowMs - lastShownAtMs < BANNER_DISPLAY_MS

    /** Waktu (clock injeksi) tampilan terakhir; [NEVER_SHOWN]-sentinel bila belum pernah. */
    fun lastShownMs(): Long = lastShownAtMs

    /** Kembali ke kondisi "belum pernah tampil" (dipakai test / reset sesi). */
    @Synchronized
    fun reset() {
        lastShownAtMs = NEVER_SHOWN
    }

    companion object {
        /** Jarak minimal antar-peringatan (1 menit). */
        const val ALERT_INTERVAL_MS = 60_000L

        /** Lama banner tampil sebelum hilang sendiri (5 detik). */
        const val BANNER_DISPLAY_MS = 5_000L

        /** Sentinel "belum pernah tampil" — aman dari overflow saat dikurangi waktu normal. */
        private const val NEVER_SHOWN = Long.MIN_VALUE / 2
    }
}
