package com.jagamata.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.provider.Settings
import com.jagamata.app.data.entity.CheckSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.TimeZone

/**
 * Anchor waktu tepercaya hasil sync NTP (poin #10).
 *
 * Waktu tepercaya = [utcMs] + (elapsedRealtime() − [elapsedMs]) — monotonic,
 * kebal terhadap perubahan jam dinding HP. [bootCount] membuat anchor invalid
 * setelah reboot (elapsedRealtime reset) sampai sync ulang saat online.
 */
data class TimeAnchor(
    /** Waktu UTC (epoch ms) hasil query NTP pada saat sync. */
    val utcMs: Long,
    /** `SystemClock.elapsedRealtime()` pada saat sync yang sama. */
    val elapsedMs: Long,
    /** `Settings.Global.BOOT_COUNT` pada saat sync. */
    val bootCount: Int,
    /** Waktu tepercaya saat terakhir sync (informatif; epoch ms). */
    val lastSyncMs: Long,
)

/** Persistensi anchor — implementasi produksi: DataStore via [SettingsRepository]. */
interface TimeAnchorStore {
    suspend fun loadAnchor(): TimeAnchor?

    suspend fun saveAnchor(anchor: TimeAnchor)
}

/**
 * Logika murni anchor/validasi/deteksi manipulasi (poin #10) —
 * tanpa UDP/Android agar bisa diuji di JVM murni.
 *
 * KEPUTUSAN:
 * - Usia anchor maksimal 24 jam ([MAX_ANCHOR_AGE_MS]) — anchor lebih tua
 *   dianggap tidak tepercaya sampai sync ulang.
 * - Ambang manipulasi 5 menit ([TAMPER_THRESHOLD_MS]) antara jam sistem dan
 *   jam tepercaya.
 */
object TrustedTimeMath {
    /** Anchor kedaluwarsa setelah 24 jam tanpa sync ulang. */
    const val MAX_ANCHOR_AGE_MS: Long = 24L * 60L * 60L * 1000L

    /** Selisih jam sistem vs tepercaya yang dianggap manipulasi. */
    const val TAMPER_THRESHOLD_MS: Long = 5L * 60L * 1000L

    /** Waktu tepercaya dari anchor pada [currentElapsedMs]; null bila anchor null. */
    fun trustedNowMs(
        anchor: TimeAnchor?,
        currentElapsedMs: Long,
    ): Long? = anchor?.let { it.utcMs + (currentElapsedMs - it.elapsedMs) }

    /**
     * Anchor valid bila: ada, bootCount cocok (belum reboot), dan usia
     * (delta elapsedRealtime) dalam `0..MAX_ANCHOR_AGE_MS`.
     * Delta negatif (elapsed menyusut di luar reboot yang sudah ditangani
     * bootCount) juga menggagalkan validasi — fail-safe.
     */
    fun isAnchorValid(
        anchor: TimeAnchor?,
        currentBootCount: Int,
        currentElapsedMs: Long,
    ): Boolean {
        if (anchor == null) return false
        if (anchor.bootCount != currentBootCount) return false
        val age = currentElapsedMs - anchor.elapsedMs
        return age in 0L..MAX_ANCHOR_AGE_MS
    }

    /** true bila anchor valid pada kondisi sekarang (dasar [AppClock.isTrusted]). */
    fun isTrusted(
        anchor: TimeAnchor?,
        currentBootCount: Int,
        currentElapsedMs: Long,
    ): Boolean = isAnchorValid(anchor, currentBootCount, currentElapsedMs)

    /** true bila jam sistem menyimpang > [thresholdMs] dari waktu tepercaya. */
    fun isTampered(
        systemMs: Long,
        trustedMs: Long,
        thresholdMs: Long = TAMPER_THRESHOLD_MS,
    ): Boolean = kotlin.math.abs(systemMs - trustedMs) > thresholdMs

    /**
     * Snapshot dengan [timestampMs] ≤ [trustedNowMs] boleh diverifikasi
     * retroaktif setelah sync berhasil (rentang waktu yang terbukti tepercaya).
     * Timestamp "masa depan" relatif jam tepercaya tidak pernah diisi.
     */
    fun withinVerificationWindow(
        timestampMs: Long,
        trustedNowMs: Long,
    ): Boolean = timestampMs <= trustedNowMs

    /**
     * Waktu ekstrapolasi anchor pada boot yang SAMA walau usia > 24 jam
     * (elapsedRealtime tetap monotonic dalam satu boot) — dipakai [AppClock.now]
     * agar "hari ini" tidak jatuh ke jam HP yang bisa dimanipulasi. Tidak
     * dianggap "tepercaya" ([isTrusted]) — hanya lebih baik dari jam sistem.
     */
    fun sameBootNowMs(
        anchor: TimeAnchor?,
        currentBootCount: Int,
        currentElapsedMs: Long,
    ): Long? {
        if (anchor == null || anchor.bootCount != currentBootCount) return null
        if (currentElapsedMs < anchor.elapsedMs) return null
        return trustedNowMs(anchor, currentElapsedMs)
    }

    /**
     * Konfirmasi retroaktif siklus offline (poin #10): siklus dicatat dengan
     * elapsedRealtime + bootCount; bila anchor hasil sync berada di boot yang
     * sama, waktu sebenarnya siklus = `utcMs + (elapsedSiklus − elapsedAnchor)`.
     *
     * Ditolak (null) bila: baris lama tanpa elapsed/boot, beda boot (reboot di
     * antaranya → tanggal tidak bisa dibuktikan), atau jam HP saat pencatatan
     * menyimpang > [thresholdMs] dari waktu sebenarnya (jam dimanipulasi —
     * mis. dimundurkan saat offline untuk "menambal" hari bolong).
     */
    fun confirmedCycleTimeMs(
        recordedTimestampMs: Long,
        recordedElapsedMs: Long?,
        recordedBootCount: Int?,
        anchor: TimeAnchor,
        thresholdMs: Long = TAMPER_THRESHOLD_MS,
    ): Long? {
        if (recordedElapsedMs == null || recordedBootCount == null) return null
        if (recordedBootCount != anchor.bootCount) return null
        val actual = anchor.utcMs + (recordedElapsedMs - anchor.elapsedMs)
        return if (isTampered(recordedTimestampMs, actual, thresholdMs)) null else actual
    }

    /**
     * Cap waktu siklus baru (poin #10).
     * - Ada waktu tepercaya → timestamp dikoreksi ke jam tepercaya; terverifikasi
     *   bila jam HP jujur (selisih ≤ 5 menit) dan tidak ada status tamper,
     *   selain itu DITOLAK (tidak menambah streak/hadiah).
     * - Tanpa waktu tepercaya (offline / setelah reboot) → jam HP apa adanya,
     *   status "belum terverifikasi" (null) — dikonfirmasi saat sync berikutnya.
     */
    fun stampCycle(
        systemStartedAtMs: Long,
        systemNowMs: Long,
        trustedNowMs: Long?,
        tamperFlag: Boolean,
    ): CycleStamp {
        if (trustedNowMs == null) {
            return CycleStamp(
                timestampMs = systemStartedAtMs,
                verifiedAtMs = if (tamperFlag) CheckSnapshot.VERIFICATION_REJECTED else null,
            )
        }
        val corrected = systemStartedAtMs + (trustedNowMs - systemNowMs)
        val dishonest = tamperFlag || isTampered(systemNowMs, trustedNowMs)
        return CycleStamp(
            timestampMs = corrected,
            verifiedAtMs = if (dishonest) CheckSnapshot.VERIFICATION_REJECTED else trustedNowMs,
        )
    }
}

/** Hasil [TrustedTimeMath.stampCycle]: timestamp baris + status verifikasi. */
data class CycleStamp(
    val timestampMs: Long,
    val verifiedAtMs: Long?,
)

/** Cap lengkap siklus (poin #10) — termasuk elapsed + boot untuk konfirmasi offline. */
data class RecordedCycleStamp(
    val timestampMs: Long,
    val verifiedAtMs: Long?,
    val elapsedRealtimeMs: Long,
    val bootCount: Int,
)

/**
 * Klien SNTP minimal (UDP ke [DEFAULT_HOST]:123, timeout ~5 dtk) —
 * tanpa dependency baru (poin #10; play-services TrustedTime tidak tersedia
 * di gradle/libs.versions.toml → KEPUTUSAN: SNTP mandiri saja).
 * Hanya untuk mencocokkan jam; tidak ada data yang dikirim selain paket NTP.
 */
object SntpClient {
    const val DEFAULT_HOST: String = "time.google.com"
    const val DEFAULT_PORT: Int = 123
    const val TIMEOUT_MS: Int = 5_000

    /** Detik antara 1900-01-01 (epoch NTP) dan 1970-01-01 (epoch Unix). */
    private const val SECONDS_1900_TO_1970: Long = 2_208_988_800L

    /**
     * Query waktu UTC dari server NTP; null bila gagal (offline/timeout/paket tidak sah).
     * Dipanggil di luar main thread oleh pemanggil ([TrustedTimeProvider.syncIfOnline]).
     */
    fun queryUtcMs(
        host: String = DEFAULT_HOST,
        port: Int = DEFAULT_PORT,
        timeoutMs: Int = TIMEOUT_MS,
    ): Long? =
        try {
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val address = InetAddress.getByName(host)
                val buf = ByteArray(48)
                // LI=0, VN=4, Mode=3 (client).
                buf[0] = 0x23
                val sendElapsed = SystemClock.elapsedRealtime()
                socket.send(DatagramPacket(buf, buf.size, address, port))
                val receive = DatagramPacket(buf, buf.size)
                socket.receive(receive)
                val recvElapsed = SystemClock.elapsedRealtime()
                val seconds =
                    ((buf[40].toLong() and 0xff) shl 24) or
                        ((buf[41].toLong() and 0xff) shl 16) or
                        ((buf[42].toLong() and 0xff) shl 8) or
                        (buf[43].toLong() and 0xff)
                if (seconds < SECONDS_1900_TO_1970) {
                    null
                } else {
                    val fraction =
                        ((buf[44].toLong() and 0xff) shl 24) or
                            ((buf[45].toLong() and 0xff) shl 16) or
                            ((buf[46].toLong() and 0xff) shl 8) or
                            (buf[47].toLong() and 0xff)
                    val transmitMs = (seconds - SECONDS_1900_TO_1970) * 1000L + (fraction * 1000L ushr 32)
                    // Kira-kira satu-arah: terima di pertengahan RTT.
                    val rtt = (recvElapsed - sendElapsed).coerceAtLeast(0L)
                    transmitMs + rtt / 2
                }
            }
        } catch (t: Throwable) {
            null
        }
}

/**
 * Implementasi [AppClock] berbasis anchor NTP (poin #10).
 *
 * - [now]/[isTrusted] memakai anchor + elapsedRealtime (kebal jam HP);
 *   tanpa anchor valid → jatuh ke jam sistem dengan `isTrusted()==false`.
 * - [zone] = zona waktu sistem (bukan lokasi; tanpa izin lokasi).
 * - Sync SNTP: saat app start (bila online), saat ACTION_TIME_CHANGED/
 *   TIMEZONE_CHANGED, dan periodik 1x/jam ([com.jagamata.app.service.TimeSyncWorker]).
 * - Setelah sync sukses: konfirmasi retroaktif siklus offline
 *   (elapsedRealtime + bootCount, lihat [TrustedTimeMath.confirmedCycleTimeMs]);
 *   baris lama tanpa elapsed memakai satu query update `timestampMs <=` waktu tepercaya.
 *
 * @param databaseProvider sumber database untuk verifikasi retroaktif; null aman (skip).
 * @param sntpFetch penyedia waktu jaringan — bisa dipalsukan di test (tanpa UDP).
 */
class TrustedTimeProvider(
    private val anchorStore: TimeAnchorStore,
    private val databaseProvider: () -> AppDatabase?,
    private val bootCountProvider: () -> Int,
    private val elapsedProvider: () -> Long,
    private val systemNowProvider: () -> Long,
    private val networkAvailableProvider: () -> Boolean,
    private val sntpFetch: () -> Long?,
) : AppClock {
    @Volatile
    private var cachedAnchor: TimeAnchor? = null

    @Volatile
    private var anchorLoaded: Boolean = false

    private val loadMutex = Mutex()

    /**
     * Urutan sumber: anchor valid → ekstrapolasi anchor boot sama (> 24 jam) →
     * jam sistem, dengan lantai = waktu sync terakhir (waktu nyata tidak pernah
     * mundur, jadi jam HP yang dimundurkan setelah reboot tidak bisa
     * "kembali" ke hari sebelum sync terakhir).
     */
    override fun now(): Long {
        trustedNowOrNull()?.let { return it }
        val anchor = cachedAnchor
        TrustedTimeMath.sameBootNowMs(anchor, bootCountProvider(), elapsedProvider())?.let { return it }
        val system = systemNowProvider()
        return if (anchor != null) maxOf(system, anchor.utcMs) else system
    }

    override fun zone(): TimeZone = TimeZone.getDefault()

    override fun isTrusted(): Boolean = trustedNowOrNull() != null

    /** Waktu tepercaya sekarang; null bila anchor tidak valid (offline/reboot/lewat 24 jam). */
    fun trustedNowOrNull(): Long? {
        val anchor = cachedAnchor ?: return null
        val elapsed = elapsedProvider()
        if (!TrustedTimeMath.isAnchorValid(anchor, bootCountProvider(), elapsed)) return null
        return TrustedTimeMath.trustedNowMs(anchor, elapsed)
    }

    /** Muat anchor dari persistensi (sekali per proses; idempoten). */
    suspend fun ensureAnchorLoaded() {
        loadMutex.withLock {
            if (!anchorLoaded) {
                cachedAnchor = anchorStore.loadAnchor()
                anchorLoaded = true
            }
        }
    }

    /**
     * Sinkronisasi jam via SNTP bila online. Sukses → simpan anchor +
     * verifikasi retroaktif snapshot tertunda. Evaluasi integritas jam TIDAK
     * di sini agar transisi tamper pertama terlihat oleh
     * [com.jagamata.app.JagaMataApp] (lock + ViolationLog) — lihat checkTimeIntegrity.
     * @return true bila anchor baru tersimpan.
     */
    suspend fun syncIfOnline(): Boolean {
        ensureAnchorLoaded()
        if (!networkAvailableProvider()) return false
        val fetchedUtc =
            withContext(Dispatchers.IO) {
                runCatching { sntpFetch() }.getOrNull()
            } ?: return false
        val anchor =
            TimeAnchor(
                utcMs = fetchedUtc,
                elapsedMs = elapsedProvider(),
                bootCount = bootCountProvider(),
                lastSyncMs = fetchedUtc,
            )
        anchorStore.saveAnchor(anchor)
        cachedAnchor = anchor
        val trustedNow = trustedNowOrNull()
        if (trustedNow != null) {
            confirmPendingCycles(anchor, trustedNow)
        }
        return true
    }

    /**
     * Poin #10: konfirmasi siklus yang dicatat offline.
     * - Baris v3 (punya elapsed + boot): dikonfirmasi lewat
     *   [TrustedTimeMath.confirmedCycleTimeMs] — timestamp/hari dikoreksi ke
     *   waktu sebenarnya; beda boot / jam dimanipulasi → ditolak.
     * - Baris lama (tanpa elapsed): satu query update, isi NULL ≤ waktu tepercaya.
     */
    private suspend fun confirmPendingCycles(
        anchor: TimeAnchor,
        trustedNow: Long,
    ) {
        val dao = databaseProvider()?.snapshotDao() ?: return
        dao.verifyPendingUpTo(verifiedAtMs = trustedNow, upperBoundMs = trustedNow)
        for (row in dao.getPendingWithElapsed()) {
            val actual =
                TrustedTimeMath.confirmedCycleTimeMs(
                    recordedTimestampMs = row.timestampMs,
                    recordedElapsedMs = row.elapsedRealtimeMs,
                    recordedBootCount = row.bootCount,
                    anchor = anchor,
                )
            if (actual != null && actual <= trustedNow) {
                dao.markVerified(
                    id = row.id,
                    timestampMs = actual,
                    dayEpoch = localDayEpoch(actual, zone()),
                    verifiedAtMs = trustedNow,
                )
            } else {
                dao.markRejected(row.id, CheckSnapshot.VERIFICATION_REJECTED)
            }
        }
    }

    /**
     * Cap siklus baru untuk [com.jagamata.app.service.DetectionForegroundService]
     * (poin #10): waktu tepercaya bila ada, elapsed + boot untuk konfirmasi offline.
     */
    fun stampCycle(systemStartedAtMs: Long): RecordedCycleStamp {
        val stamp =
            TrustedTimeMath.stampCycle(
                systemStartedAtMs = systemStartedAtMs,
                systemNowMs = systemNowProvider(),
                trustedNowMs = trustedNowOrNull(),
                tamperFlag = TimeIntegrity.tampered.value,
            )
        return RecordedCycleStamp(
            timestampMs = stamp.timestampMs,
            verifiedAtMs = stamp.verifiedAtMs,
            elapsedRealtimeMs = elapsedProvider(),
            bootCount = bootCountProvider(),
        )
    }

    /**
     * Bandingkan jam sistem vs tepercaya; update [TimeIntegrity].
     * @return status tamper terkini (bila belum ada anchor, pertahankan status lama).
     */
    fun evaluateIntegrity(): Boolean {
        val trusted = trustedNowOrNull() ?: return TimeIntegrity.tampered.value
        val tampered = TrustedTimeMath.isTampered(systemNowProvider(), trusted)
        if (tampered) {
            TimeIntegrity.markTampered()
        } else {
            TimeIntegrity.clearTampered()
        }
        return tampered
    }

    companion object {
        @Volatile
        private var instance: TrustedTimeProvider? = null

        /** Fallback bila [init] belum dipanggil (mis. unit test tanpa Application). */
        private val systemFallback: AppClock =
            object : AppClock {
                override fun now(): Long = System.currentTimeMillis()

                override fun zone(): TimeZone = TimeZone.getDefault()

                override fun isTrusted(): Boolean = false
            }

        /**
         * Injeksi sekali per proses (dipanggil dari [com.jagamata.app.JagaMataApp]).
         * Idempoten — pemanggil berikutnya mendapat instans yang sama.
         */
        fun init(
            context: Context,
            databaseProvider: () -> AppDatabase?,
        ): TrustedTimeProvider {
            instance?.let { return it }
            synchronized(this) {
                instance?.let { return it }
                val app = context.applicationContext
                val created =
                    TrustedTimeProvider(
                        anchorStore = SettingsRepository(app),
                        databaseProvider = databaseProvider,
                        bootCountProvider = {
                            Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0)
                        },
                        elapsedProvider = { SystemClock.elapsedRealtime() },
                        systemNowProvider = { System.currentTimeMillis() },
                        networkAvailableProvider = { isNetworkAvailable(app) },
                        sntpFetch = { SntpClient.queryUtcMs() },
                    )
                instance = created
                return created
            }
        }

        /** Instans global bila sudah di-[init]; null sebelumnya. */
        fun current(): TrustedTimeProvider? = instance

        /** Clock untuk [appClock]: provider bila ada, fallback sistem bila belum. */
        fun clockOrFallback(): AppClock = instance ?: systemFallback

        private fun isNetworkAvailable(context: Context): Boolean =
            try {
                val cm = context.getSystemService(ConnectivityManager::class.java)
                val network = cm?.activeNetwork
                if (network == null) {
                    false
                } else {
                    cm.getNetworkCapabilities(network)
                        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                }
            } catch (t: Throwable) {
                false
            }
    }
}
