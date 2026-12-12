package com.jagamata.app.data

import com.jagamata.app.BuildConfig
import java.util.TimeZone

/**
 * Sumber waktu untuk tanggal/streak/rollup (poin #9).
 *
 * KEPUTUSAN zona waktu: memakai [TimeZone] (bukan `java.time.ZoneId`)
 * agar konsisten dengan [localDayEpoch] (DayKeys) dan aman di minSdk 24
 * tanpa core-library desugaring.
 *
 * [isTrusted] = true hanya bila [TrustedTimeProvider] (poin #10) punya
 * anchor NTP yang valid (boot cocok + usia < 24 jam).
 */
interface AppClock {
    /** Epoch millis "sekarang" menurut clock ini. */
    fun now(): Long

    /** Zona lokal untuk menghitung hari kalender dari [now]. */
    fun zone(): TimeZone

    /** true bila waktu berasal dari sumber tepercaya (poin #10). */
    fun isTrusted(): Boolean
}

/** Clock produksi: jam sistem HP. */
class SystemAppClock : AppClock {
    override fun now(): Long = System.currentTimeMillis()

    override fun zone(): TimeZone = TimeZone.getDefault()

    override fun isTrusted(): Boolean = false
}

/**
 * Offset Time Travel — hanya ditulis dari DebugGallery (ter-gate BuildConfig.DEBUG).
 * Tidak dipersist; proses baru kembali ke 0. [SystemAppClock] tidak membaca offset ini.
 */
object DebugTimeOffset {
    @Volatile
    var offsetMs: Long = 0L
}

/**
 * Clock uji manual: membungkus clock dasar + [DebugTimeOffset].
 * Saat offset 0 (default), perilaku identik dengan clock dasar.
 * Dipakai UI/worker hanya lewat [appClock] pada build DEBUG.
 */
class DebugClock(
    private val base: AppClock = SystemAppClock(),
) : AppClock {
    override fun now(): Long = base.now() + DebugTimeOffset.offsetMs

    override fun zone(): TimeZone = base.zone()

    override fun isTrusted(): Boolean = base.isTrusted()
}

// Instans stabil — default param Compose/ViewModel tidak boleh membuat clock baru
// tiap recomposition (LaunchedEffect(clock) akan reload tanpa henti).
// Poin #10: base clock produksi = [TrustedTimeProvider] (waktu tepercaya NTP);
// sebelum JagaMataApp memanggil init, jatuh ke jam sistem dengan isTrusted=false.
private val sharedTrustedClock: AppClock =
    object : AppClock {
        override fun now(): Long = TrustedTimeProvider.clockOrFallback().now()

        override fun zone(): TimeZone = TrustedTimeProvider.clockOrFallback().zone()

        override fun isTrusted(): Boolean = TrustedTimeProvider.clockOrFallback().isTrusted()
    }
private val sharedDebugClock: AppClock = DebugClock(sharedTrustedClock)

/**
 * Factory clock default untuk UI / ViewModel / worker:
 * - DEBUG → [DebugClock] (mengikuti Time Travel bila offset di-set)
 * - release → clock tepercaya [TrustedTimeProvider] (offset debug tidak pernah dibaca)
 *
 * Mengembalikan instans stabil agar identitas clock tidak berubah tiap recomposition.
 */
fun appClock(): AppClock =
    if (BuildConfig.DEBUG) {
        sharedDebugClock
    } else {
        sharedTrustedClock
    }
