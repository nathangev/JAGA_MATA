package com.jagamata.app.data

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.jagamata.app.data.dao.DailyDao
import com.jagamata.app.data.dao.SnapshotDao
import com.jagamata.app.data.dao.ViolationDao
import com.jagamata.app.data.entity.AppSettings
import com.jagamata.app.data.entity.CheckSnapshot
import com.jagamata.app.data.entity.DailyStats
import com.jagamata.app.data.entity.ViolationLog

@Database(
    entities = [
        CheckSnapshot::class,
        ViolationLog::class,
        DailyStats::class,
        AppSettings::class,
    ],
    version = 3,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun snapshotDao(): SnapshotDao

    abstract fun violationDao(): ViolationDao

    abstract fun dailyDao(): DailyDao

    companion object {
        private const val TAG = "AppDatabase"
        const val DB_NAME = "jagamata.db"

        /**
         * Poin #10: kolom verifikasi waktu pada `check_snapshots`.
         * Migrasi EKSPLISIT (ALTER TABLE) — idempoten: kolom boleh sudah ada
         * bila proses pernah terpotong di tengah migrasi sebelumnya.
         */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    if (!columnExists(db, "check_snapshots", "verifiedAtMs")) {
                        db.execSQL("ALTER TABLE check_snapshots ADD COLUMN verifiedAtMs INTEGER")
                    }
                }
            }

        /**
         * Poin #10: `elapsedRealtimeMs` + `bootCount` pada `check_snapshots` —
         * dasar konfirmasi tanggal siklus offline setelah sync (tanpa reboot di
         * antaranya). Idempoten seperti [MIGRATION_1_2]; baris lama = NULL.
         */
        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    if (!columnExists(db, "check_snapshots", "elapsedRealtimeMs")) {
                        db.execSQL("ALTER TABLE check_snapshots ADD COLUMN elapsedRealtimeMs INTEGER")
                    }
                    if (!columnExists(db, "check_snapshots", "bootCount")) {
                        db.execSQL("ALTER TABLE check_snapshots ADD COLUMN bootCount INTEGER")
                    }
                }
            }

        private fun columnExists(
            db: SupportSQLiteDatabase,
            table: String,
            column: String,
        ): Boolean {
            db.query("PRAGMA table_info(`$table`)").use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                if (nameIndex < 0) return false
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIndex) == column) return true
                }
            }
            return false
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: buildWithRecovery(context.applicationContext).also { instance = it }
            }

        /**
         * Bangun DB dan paksa buka (migrasi jalan di sini). Bila Room tetap
         * gagal (skema korup / validasi), hapus file DB lalu bangun ulang —
         * lebih baik kehilangan riwayat siklus daripada force-close berulang
         * di Beranda/kalibrasi yang sama-sama membuka DB ini.
         */
        private fun buildWithRecovery(context: Context): AppDatabase {
            return try {
                forceOpen(build(context))
            } catch (t: Throwable) {
                Log.e(TAG, "Buka DB gagal (${t.message}) — hapus & bangun ulang", t)
                runCatching { context.deleteDatabase(DB_NAME) }
                forceOpen(build(context))
            }
        }

        private fun forceOpen(db: AppDatabase): AppDatabase {
            // Sentuh helper sekali agar migrasi + validasi skema dievaluasi
            // saat getInstance, bukan tertunda ke query pertama di UI/service.
            db.openHelper.writableDatabase
            return db
        }

        private fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, DB_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration()
                .build()

        /** Hanya untuk unit test migrasi — tutup & lepas singleton. */
        @androidx.annotation.VisibleForTesting
        fun resetInstanceForTest() {
            synchronized(this) {
                runCatching { instance?.close() }
                instance = null
            }
        }
    }
}
