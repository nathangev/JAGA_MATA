package com.jagamata.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.jagamata.app.data.entity.CheckSnapshot

@Dao
interface SnapshotDao {
    @Insert
    suspend fun insert(snapshot: CheckSnapshot): Long

    @Query("SELECT * FROM check_snapshots ORDER BY timestampMs DESC")
    suspend fun getAll(): List<CheckSnapshot>

    @Query("SELECT * FROM check_snapshots WHERE timestampMs >= :sinceMs ORDER BY timestampMs ASC")
    suspend fun getSince(sinceMs: Long): List<CheckSnapshot>

    @Query("SELECT COUNT(*) FROM check_snapshots")
    suspend fun count(): Int

    /** Prune retensi 30 hari (PRD §2.9). @return jumlah baris terhapus. */
    @Query("DELETE FROM check_snapshots WHERE timestampMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM check_snapshots")
    suspend fun deleteAll()

    /**
     * Poin #10: verifikasi retroaktif SATU query setelah sync NTP berhasil —
     * isi `verifiedAtMs` untuk semua baris yang masih NULL dan timestamp-nya
     * berada dalam rentang waktu tepercaya (`timestampMs <= upperBoundMs`).
     * @return jumlah baris yang diverifikasi.
     */
    @Query(
        "UPDATE check_snapshots SET verifiedAtMs = :verifiedAtMs " +
            "WHERE verifiedAtMs IS NULL AND elapsedRealtimeMs IS NULL AND timestampMs <= :upperBoundMs",
    )
    suspend fun verifyPendingUpTo(
        verifiedAtMs: Long,
        upperBoundMs: Long,
    ): Int

    /**
     * Poin #10: baris offline (skema v3, punya elapsedRealtime + bootCount)
     * yang masih menunggu konfirmasi tanggal.
     */
    @Query("SELECT * FROM check_snapshots WHERE verifiedAtMs IS NULL AND elapsedRealtimeMs IS NOT NULL")
    suspend fun getPendingWithElapsed(): List<CheckSnapshot>

    /** Poin #10: konfirmasi baris offline — timestamp & hari dikoreksi ke waktu tepercaya. */
    @Query("UPDATE check_snapshots SET timestampMs = :timestampMs, dayEpoch = :dayEpoch, verifiedAtMs = :verifiedAtMs WHERE id = :id")
    suspend fun markVerified(
        id: Long,
        timestampMs: Long,
        dayEpoch: Long,
        verifiedAtMs: Long,
    )

    /** Poin #10: tolak verifikasi baris (jam dimanipulasi / beda boot). */
    @Query("UPDATE check_snapshots SET verifiedAtMs = :rejected WHERE id = :id")
    suspend fun markRejected(
        id: Long,
        rejected: Long,
    )
}
