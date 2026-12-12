package com.jagamata.app.ui.navigation

import com.jagamata.app.data.appClock

/**
 * Mesin keputusan gerbang rute orang tua (DEV-37) — murni Kotlin, tanpa dependensi
 * Android/Compose supaya bisa diuji di JVM unit test.
 *
 * Aturannya:
 * - Rute di [GATED_ROUTES] hanya bisa dibuka saat [unlocked]; jika belum, tujuan
 *   disimpan ke [pending] dan caller diarahkan ke [Routes.KUNCI].
 * - Unlock menandai sesi terbuka dan mengembalikan tujuan tertunda (jika ada).
 * - [lock] menutup sesi (unlocked=false) tanpa menyentuh [pending].
 * - Relock saat meninggalkan area ortu ke rute anak: lihat
 *   [shouldLockOnDestinationChange] (POINT 2).
 * - [onAppBackground] mengunci sesi SEGERA (spec POINT 2 — menang aturan lama
 *   T4/DEV-37 "unlock bertahan <5 menit di background"). [onAppForeground] timeout
 *   dipertahankan agar minimal, meski praktisnya sudah tidak tercapai di produksi.
 * - Poin #10: stempel waktu relock memakai [appClock] (waktu tepercaya), bukan
 *   jam HP yang bisa dimundurkan untuk menunda relock.
 */
class ParentGate {
    /** True setelah PIN terverifikasi; false saat terkunci. */
    var unlocked: Boolean = false

    /** Tujuan yang tertunda saat pengguna diarahkan ke [Routes.KUNCI]. */
    var pending: String? = null
        internal set

    /** Waktu terakhir aplikasi masuk latar-belakang (0 = belum pernah). */
    var lastBackgroundAtMs: Long = 0L

    /**
     * T6: true bila hasil kalibrasi sudah pernah tersimpan. Kalibrasi berikutnya
     * berarti kalibrasi-ulang yang bisa membutakan deteksi jarak — wajib PIN.
     * Kalibrasi pertama (setup, focal belum ada) tidak digerbangkan.
     */
    var hasSavedFocal: Boolean = false

    /**
     * Apakah [route] wajib melewati PIN saat sesi terkunci. Mencakup rute mode
     * ortu di [GATED_ROUTES] plus [Routes.KALIBRASI] (kalibrasi-ulang, T6).
     */
    fun requiresGate(route: String): Boolean = route in GATED_ROUTES || (route == Routes.KALIBRASI && hasSavedFocal)

    /**
     * Mengembalikan route yang benar-benar dituju: [route] saat boleh, atau
     * [Routes.KUNCI] sambil menyimpan [pending] untuk rute sensitif yang masih terkunci.
     */
    fun tryNavigate(route: String): String {
        if (!unlocked && requiresGate(route)) {
            pending = route
            return Routes.KUNCI
        }
        return route
    }

    /**
     * Dipanggil setelah PIN berhasil: menandai sesi terbuka dan mengembalikan
     * tujuan tertunda untuk dilanjutkan, atau null jika tidak ada.
     */
    fun onUnlocked(): String? {
        unlocked = true
        return pending.also { pending = null }
    }

    /**
     * POINT 2: tutup sesi orang tua (unlocked=false). [pending] DIPERTAHANKAN —
     * lock murni menutup sesi, bukan membatalkan tujuan tertunda.
     */
    fun lock() {
        unlocked = false
    }

    /**
     * Mencatat waktu aplikasi masuk latar-belakang DAN mengunci sesi segera
     * (spec POINT 2: "Relock juga langsung saat app masuk background (onStop)").
     */
    fun onAppBackground(nowMs: Long = appClock().now()) {
        lastBackgroundAtMs = nowMs
        lock()
    }

    /**
     * POINT 2: terapkan relock untuk transisi navigasi [from] → [to]
     * (lihat [shouldLockOnDestinationChange]). @return true bila sesi dikunci.
     */
    fun onDestinationChanged(
        from: String?,
        to: String,
    ): Boolean {
        val shouldLock = shouldLockOnDestinationChange(from, to)
        if (shouldLock) lock()
        return shouldLock
    }

    /**
     * Dipanggil saat aplikasi kembali ke latar-depan: mencabut unlock bila jeda
     * latar-belakang melebihi [timeoutMs]. Sesi yang belum pernah di-background
     * ([lastBackgroundAtMs] == 0) tidak pernah di-relock.
     */
    fun onAppForeground(
        nowMs: Long = appClock().now(),
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ) {
        if (unlocked && lastBackgroundAtMs > 0L && nowMs - lastBackgroundAtMs > timeoutMs) {
            unlocked = false
            pending = null
        }
    }

    companion object {
        /**
         * Rute yang wajib melewati PIN orang tua. TERMASUK turunan dashboard:
         * [Routes.STATISTIK] dan [Routes.REPORT] (layar data ortu — keputusan
         * POINT 2: ikut terkunci saat sesi terkunci).
         */
        val GATED_ROUTES: Set<String> =
            setOf(Routes.SETTINGS, Routes.DELETE_DATA, Routes.DASHBOARD, Routes.STATISTIK, Routes.REPORT)

        /** Rute anak — meninggalkan area ortu menuju rute ini mengunci sesi. */
        val CHILD_ROUTES: Set<String> =
            setOf(Routes.BERANDA, Routes.PANTAU_LIVE, Routes.HADIAH, Routes.PERINGATAN, Routes.ISTIRAHAT)

        /**
         * Area orang tua: [GATED_ROUTES] plus turunannya (sub-menu dashboard/
         * settings yang bukan rute anak). Transisi dari sini ke [CHILD_ROUTES]
         * memicu [lock].
         */
        val PARENT_AREA_ROUTES: Set<String> =
            GATED_ROUTES +
                setOf(Routes.PRIVACY, Routes.PROFIL_ANAK, Routes.IZIN, Routes.KALIBRASI)

        /**
         * POINT 2: true bila transisi navigasi `from` → `to` harus mengunci sesi
         * orang tua — yaitu saat tujuan berada DI LUAR area ortu
         * ([PARENT_AREA_ROUTES]) dan bukan [Routes.KUNCI]: rute anak
         * ([CHILD_ROUTES]) maupun rute non-ortu lain (onboarding, galeri debug, …).
         * Pindah antar-rute ortu (mis. DASHBOARD→SETTINGS→PRIVACY) TIDAK mengunci.
         *
         * Pengecualian `from == KUNCI`: setelah PIN sukses, AppNav memanggil
         * `popBackStack()` lalu `navigate(tujuan)` — entri anak di bawah KUNCI
         * tampil sesaat dan tidak boleh mengunci ulang (loop PIN). Kasus "PIN
         * sukses tanpa tujuan ortu" ditutup [shouldLockAfterUnlock].
         * `from == null` (tujuan awal) juga tidak mengunci. Murni/deterministik.
         */
        fun shouldLockOnDestinationChange(
            from: String?,
            to: String,
        ): Boolean = from != null && from != Routes.KUNCI && to != Routes.KUNCI && to !in PARENT_AREA_ROUTES

        /**
         * POINT 2: setelah PIN sukses TANPA tujuan tertunda (mis. PIN hanya untuk
         * aksi "Lanjutkan" pemantauan dari notifikasi), sesi dikunci lagi bila
         * layar yang tampil setelah KUNCI ditutup ([landedRoute]) bukan area
         * ortu — sesi tidak boleh tetap terbuka di layar anak.
         */
        fun shouldLockAfterUnlock(
            pendingTarget: String?,
            landedRoute: String?,
        ): Boolean = pendingTarget == null && (landedRoute == null || landedRoute !in PARENT_AREA_ROUTES)

        /**
         * POINT 2: onStop karena aplikasi benar-benar ke latar → kunci sesi. onStop
         * akibat activity dibuat ulang (perubahan konfigurasi: tema gelap sistem,
         * bahasa, ukuran font) BUKAN masuk latar — sesi tetap terbuka agar orang tua
         * yang sedang di halaman ortu tidak diminta PIN lagi.
         */
        fun shouldLockOnStop(isChangingConfigurations: Boolean): Boolean = !isChangingConfigurations

        /** Batas latar-belakang sebelum unlock dicabut (5 menit). */
        const val DEFAULT_TIMEOUT_MS: Long = 5 * 60_000L
    }
}
