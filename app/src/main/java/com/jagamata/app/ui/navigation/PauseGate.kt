package com.jagamata.app.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Keputusan permintaan jeda (T5 + poin #3 — dipanggil dari Dashboard ortu). */
enum class PauseDecision {
    /** Pemantauan berjalan + sesi terbuka → langsung tampilkan pilihan durasi. */
    PAUSE_NOW,

    /** Pemantauan berjalan tapi sesi terkunci → minta PIN; pilihan durasi setelah unlock. */
    REQUEST_PIN,

    /** Pemantauan tidak berjalan → tidak ada yang bisa dijeda. */
    RESUME_NOW,
}

/**
 * Permintaan "lanjutkan pemantauan" yang menunggu PIN (poin #3):
 * dipicu dari aksi notifikasi "Lanjutkan" atau tombol lanjut di Dashboard.
 * [sequence] naik tiap request agar Compose bisa men-trigger navigasi ke
 * [Routes.KUNCI] berulang; [consumePending] dihapus saat PIN sukses/dibatalkan.
 */
object ResumePinRequest {
    private val _sequence = MutableStateFlow(0)
    val sequence: StateFlow<Int> = _sequence

    @Volatile
    var pending: Boolean = false
        private set

    fun request() {
        pending = true
        _sequence.value = _sequence.value + 1
    }

    /** Ambil + bersihkan flag (true bila ada permintaan lanjut yang harus dieksekusi). */
    fun consumePending(): Boolean {
        val was = pending
        pending = false
        return was
    }
}

/**
 * Gerbang jeda (T5 + poin #3) — murni Kotlin, tanpa dependensi Android/Compose supaya bisa
 * diuji di JVM unit test. Hanya menghasilkan keputusan; eksekusi (pause/resume/
 * navigasi Routes.KUNCI) tetap di caller.
 *
 * Aturannya:
 * - Menghentikan pemantauan (pause) wajib PIN — anak tidak bisa mematikan
 *   pemantauan sendiri. Di Dashboard ortu sesi biasanya terbuka → PAUSE_NOW
 *   lalu pilihan durasi; sesi terkunci → REQUEST_PIN.
 * - Resume saat sedang jeda lewat [ResumePinRequest] (wajib PIN), bukan
 *   [PauseDecision.RESUME_NOW] yang bebas.
 * - Jeda tertunda ([pausePending]) dieksekusi tepat sekali setelah PIN sukses,
 *   atau dibatalkan bila layar kunci ditinggalkan.
 */
class PauseGate {
    /** True bila ada permintaan jeda yang menunggu verifikasi PIN. */
    var pausePending: Boolean = false
        private set

    /** Hold tombol jeda selesai: tentukan apakah langsung jeda, minta PIN, atau lanjut. */
    fun onToggle(
        isRunning: Boolean,
        unlocked: Boolean,
    ): PauseDecision =
        when {
            !isRunning -> {
                pausePending = false
                PauseDecision.RESUME_NOW
            }
            unlocked -> PauseDecision.PAUSE_NOW
            else -> {
                pausePending = true
                PauseDecision.REQUEST_PIN
            }
        }

    /** Setelah PIN sukses: true bila jeda tertunda harus dieksekusi (flag ikut direset). */
    fun consumePendingPause(): Boolean = pausePending.also { pausePending = false }

    /** Meninggalkan layar kunci tanpa PIN membatalkan jeda tertunda. */
    fun cancelPendingPause() {
        pausePending = false
    }
}
