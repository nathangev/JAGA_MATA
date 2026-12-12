package com.jagamata.app.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Uji migrasi Room v1 → v2 (poin #10) dengan skema v1 BERTIPE sungguhan —
 * bukan kolom tanpa tipe yang pernah membuat validasi Room gagal palsu.
 *
 * Kontrak:
 * - MIGRATION_1_2 menambahkan `verifiedAtMs` tanpa membuang baris lama.
 * - Migrasi idempoten: kolom yang sudah ada tidak membuat ALTER kedua gagal.
 * - getInstance() membuka DB (migrasi dievaluasi saat buka, bukan query tertunda).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration12Test {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(AppDatabase.DB_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(AppDatabase.DB_NAME)
    }

    /** Buat file DB persis skema Room v1 (typed) + baris contoh. */
    private fun createTypedV1Database() {
        val config =
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(AppDatabase.DB_NAME)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            // Skema identik hasil generate Room untuk entitas v1
                            // (tanpa verifiedAtMs) — tipe NOT NULL/REAL/TEXT/INTEGER.
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `check_snapshots` (" +
                                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                                    "`timestampMs` INTEGER NOT NULL, " +
                                    "`cycleDurationMs` INTEGER NOT NULL, " +
                                    "`sampleCount` INTEGER NOT NULL, " +
                                    "`noFaceCount` INTEGER NOT NULL, " +
                                    "`minDistanceCm` REAL, `avgDistanceCm` REAL, " +
                                    "`maxDistanceCm` REAL, `avgLux` REAL, `maxPitchDeg` REAL, " +
                                    "`violations` TEXT NOT NULL, `dayEpoch` INTEGER NOT NULL)",
                            )
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `violation_logs` (" +
                                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                                    "`timestampMs` INTEGER NOT NULL, `type` TEXT NOT NULL, " +
                                    "`distanceCm` REAL, `lux` REAL, `pitchDeg` REAL)",
                            )
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `daily_stats` (" +
                                    "`dayEpoch` INTEGER NOT NULL, " +
                                    "`closeViolations` INTEGER NOT NULL, " +
                                    "`darkMinutes` INTEGER NOT NULL, " +
                                    "`postureViolations` INTEGER NOT NULL, " +
                                    "`totalCycles` INTEGER NOT NULL, " +
                                    "PRIMARY KEY(`dayEpoch`))",
                            )
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `app_settings` (" +
                                    "`id` INTEGER NOT NULL, " +
                                    "`closeThresholdCm` REAL NOT NULL, " +
                                    "`luxThreshold` REAL NOT NULL, " +
                                    "`pitchThresholdDeg` REAL NOT NULL, " +
                                    "`lightModeEnabled` INTEGER NOT NULL, " +
                                    "`safeBannerEnabled` INTEGER NOT NULL, " +
                                    "`focalPx` REAL NOT NULL, " +
                                    "`updatedAtMs` INTEGER NOT NULL, " +
                                    "PRIMARY KEY(`id`))",
                            )
                            db.execSQL(
                                "INSERT INTO check_snapshots (" +
                                    "timestampMs, cycleDurationMs, sampleCount, noFaceCount, " +
                                    "minDistanceCm, avgDistanceCm, maxDistanceCm, avgLux, " +
                                    "maxPitchDeg, violations, dayEpoch) " +
                                    "VALUES (1000, 60000, 5, 0, 25.0, 40.0, 60.0, 300.0, 10.0, '', 1)",
                            )
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase.use { /* buat skema v1 */ }
        helper.close()
    }

    @Test
    fun migrasi12MenambahKolomTanpaMenghapusData() =
        runTest {
            createTypedV1Database()

            // Buka lewat jalur produksi (addMigrations + recovery).
            val db = AppDatabase.getInstance(context)
            try {
                val rows = db.snapshotDao().getAll()
                assertEquals(1, rows.size)
                assertEquals(1000L, rows.first().timestampMs)
                // Kolom baru terisi null untuk baris lama (v1 → v2 → v3).
                assertEquals(null, rows.first().verifiedAtMs)
                assertEquals(null, rows.first().elapsedRealtimeMs)
                assertEquals(null, rows.first().bootCount)

                // Insert baru memakai kolom verifiedAtMs.
                db.snapshotDao().insert(
                    com.jagamata.app.data.entity.CheckSnapshot(
                        timestampMs = 2000,
                        cycleDurationMs = 60_000,
                        sampleCount = 3,
                        noFaceCount = 0,
                        minDistanceCm = 30f,
                        avgDistanceCm = 45f,
                        maxDistanceCm = 60f,
                        avgLux = 200f,
                        maxPitchDeg = 5f,
                        violations = "",
                        dayEpoch = 1,
                        verifiedAtMs = 2000L,
                    ),
                )
                assertEquals(2, db.snapshotDao().count())
            } finally {
                AppDatabase.resetInstanceForTest()
            }
        }

    @Test
    fun migrasiIdempotenKolomSudahAdaTidakGagal() {
        createTypedV1Database()
        // Paksa kolom sudah ada sebelum migrasi Room (simulasi proses terpotong).
        val config =
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(AppDatabase.DB_NAME)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            helper.writableDatabase.execSQL(
                "ALTER TABLE check_snapshots ADD COLUMN verifiedAtMs INTEGER",
            )
        }

        val db = AppDatabase.getInstance(context)
        try {
            runTest {
                assertTrue(db.snapshotDao().count() >= 1)
            }
        } finally {
            AppDatabase.resetInstanceForTest()
        }
    }

    @Test
    fun migrasiIdempotenPanggilanUlangTidakMelempar() {
        val config =
            SupportSQLiteOpenHelper.Configuration.builder(context)
                // null = in-memory (Android tidak menerima ":memory:" sebagai path).
                .name(null)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(1) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `check_snapshots` (" +
                                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                                    "`timestampMs` INTEGER NOT NULL, " +
                                    "`cycleDurationMs` INTEGER NOT NULL, " +
                                    "`sampleCount` INTEGER NOT NULL, " +
                                    "`noFaceCount` INTEGER NOT NULL, " +
                                    "`minDistanceCm` REAL, `avgDistanceCm` REAL, " +
                                    "`maxDistanceCm` REAL, `avgLux` REAL, `maxPitchDeg` REAL, " +
                                    "`violations` TEXT NOT NULL, `dayEpoch` INTEGER NOT NULL)",
                            )
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            val db = helper.writableDatabase
            AppDatabase.MIGRATION_1_2.migrate(db)
            // Panggilan kedua: kolom sudah ada — tidak boleh throw.
            AppDatabase.MIGRATION_1_2.migrate(db)
            // Poin #10: v2 → v3 (elapsedRealtimeMs + bootCount), juga idempoten.
            AppDatabase.MIGRATION_2_3.migrate(db)
            AppDatabase.MIGRATION_2_3.migrate(db)
            db.query("PRAGMA table_info(check_snapshots)").use { cursor ->
                val names =
                    buildList {
                        val idx = cursor.getColumnIndex("name")
                        while (cursor.moveToNext()) add(cursor.getString(idx))
                    }
                assertTrue("verifiedAtMs harus ada", names.contains("verifiedAtMs"))
                assertTrue("elapsedRealtimeMs harus ada", names.contains("elapsedRealtimeMs"))
                assertTrue("bootCount harus ada", names.contains("bootCount"))
            }
        }
    }

    /**
     * Naikkan file DB v1 ke skema Room v2 (kolom `verifiedAtMs`) + satu baris
     * terverifikasi — persis kondisi HP yang sudah memasang build v2.
     * [partialV3] = kolom `elapsedRealtimeMs` sudah ada (migrasi 2→3 pernah terpotong).
     */
    private fun upgradeFileToTypedV2(partialV3: Boolean) {
        createTypedV1Database()
        val config =
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(AppDatabase.DB_NAME)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(2) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) {
                            db.execSQL("ALTER TABLE check_snapshots ADD COLUMN verifiedAtMs INTEGER")
                            if (partialV3) {
                                db.execSQL("ALTER TABLE check_snapshots ADD COLUMN elapsedRealtimeMs INTEGER")
                            }
                            db.execSQL(
                                "INSERT INTO check_snapshots (" +
                                    "timestampMs, cycleDurationMs, sampleCount, noFaceCount, " +
                                    "minDistanceCm, avgDistanceCm, maxDistanceCm, avgLux, " +
                                    "maxPitchDeg, violations, dayEpoch, verifiedAtMs) " +
                                    "VALUES (5000, 60000, 4, 0, 30.0, 45.0, 60.0, 250.0, 8.0, '', 2, 5000)",
                            )
                        }
                    },
                )
                .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            helper.writableDatabase.use { /* jalankan upgrade 1 → 2 */ }
        }
    }

    @Test
    fun migrasi23DariV2MempertahankanDataDanStatusVerifikasi() =
        runTest {
            upgradeFileToTypedV2(partialV3 = false)

            val db = AppDatabase.getInstance(context)
            try {
                val rows = db.snapshotDao().getAll().sortedBy { it.timestampMs }
                assertEquals(2, rows.size)
                // Baris v1 lama: tetap belum terverifikasi.
                assertEquals(null, rows[0].verifiedAtMs)
                // Baris v2 terverifikasi: status verifikasi TIDAK hilang saat naik ke v3.
                assertEquals(5000L, rows[1].verifiedAtMs)
                assertTrue(rows[1].isVerified)
                // Kolom v3 baru = NULL untuk semua baris lama.
                rows.forEach { row ->
                    assertEquals(null, row.elapsedRealtimeMs)
                    assertEquals(null, row.bootCount)
                }
            } finally {
                AppDatabase.resetInstanceForTest()
            }
        }

    @Test
    fun migrasi23IdempotenSaatKolomV3SebagianSudahAda() =
        runTest {
            upgradeFileToTypedV2(partialV3 = true)

            val db = AppDatabase.getInstance(context)
            try {
                // Bukan jalur "hapus & bangun ulang": data v2 tetap utuh.
                assertEquals(2, db.snapshotDao().count())
                assertEquals(5000L, db.snapshotDao().getAll().first { it.timestampMs == 5000L }.verifiedAtMs)
            } finally {
                AppDatabase.resetInstanceForTest()
            }
        }
}
