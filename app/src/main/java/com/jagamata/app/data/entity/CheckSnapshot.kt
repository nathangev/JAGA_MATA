package com.jagamata.app.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 1 baris per siklus 60 detik (PRD §2.9–11).
 * Retensi 30 hari (prune harian). Tidak pernah berisi gambar.
 */
@Entity(tableName = "check_snapshots")
data class CheckSnapshot(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val cycleDurationMs: Long,
    val sampleCount: Int,
    val noFaceCount: Int,
    val minDistanceCm: Float?,
    val avgDistanceCm: Float?,
    val maxDistanceCm: Float?,
    val avgLux: Float?,
    val maxPitchDeg: Float?,
    /** Dipisah dengan `|`: TOO_CLOSE|TOO_DARK|BAD_POSTURE */
    val violations: String,
    val dayEpoch: Long,
    /**
     * Poin #10: status verifikasi waktu tepercaya.
     * - `> 0`  = epoch ms saat siklus diverifikasi (dihitung ke streak/hadiah).
     * - `null` = belum terverifikasi (offline / anchor belum ada) — menunggu sync.
     * - [VERIFICATION_REJECTED] = ditolak (jam HP dimanipulasi / tidak bisa
     *   dikonfirmasi karena reboot) — tidak pernah dihitung ke streak.
     */
    val verifiedAtMs: Long? = null,
    /**
     * Poin #10: `SystemClock.elapsedRealtime()` saat siklus dicatat — dipakai
     * untuk mengonfirmasi tanggal siklus offline setelah sync (anchor pada boot
     * yang sama). null = baris lama (sebelum skema v3).
     */
    val elapsedRealtimeMs: Long? = null,
    /** Poin #10: `Settings.Global.BOOT_COUNT` saat siklus dicatat; null = baris lama. */
    val bootCount: Int? = null,
) {
    /** true bila baris terverifikasi waktu tepercaya (boleh dihitung ke streak/hadiah). */
    val isVerified: Boolean
        get() = (verifiedAtMs ?: 0L) > 0L

    companion object {
        /** Penanda baris yang ditolak verifikasi waktu (poin #10). */
        const val VERIFICATION_REJECTED: Long = -1L
    }
}
