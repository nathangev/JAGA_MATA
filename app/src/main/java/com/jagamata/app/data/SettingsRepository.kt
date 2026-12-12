package com.jagamata.app.data

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

/**
 * Status percobaan PIN yang dipersist (T3): jumlah kegagalan beruntun dan sisa
 * durasi lockout. [lockoutRemainingMs] memakai semantik sisa-durasi, bukan
 * timestamp absolut — lihat [SettingsRepository.effectiveLockoutRemainingMs].
 */
data class PinLockoutState(
    val failedAttempts: Int,
    val lockoutRemainingMs: Long,
) {
    val isLockedOut: Boolean get() = lockoutRemainingMs > 0L
}

/**
 * Pilihan mode tema UI (poin #5). Murni — tanpa Android/DataStore — supaya
 * bisa di-unit test: storage string ↔ enum ↔ keputusan dark boolean.
 */
enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        val DEFAULT: ThemeMode = SYSTEM

        /** Mapping longgar: nilai tak dikenal / null → default [SYSTEM]. */
        fun fromStorage(value: String?): ThemeMode = values().firstOrNull { it.storageValue == value } ?: DEFAULT

        /**
         * Resolusi dark untuk [JagaMataTheme(darkTheme=…)]:
         * system → ikuti [systemDark]; light → false; dark → true.
         */
        fun resolveDark(
            mode: ThemeMode,
            systemDark: Boolean,
        ): Boolean =
            when (mode) {
                SYSTEM -> systemDark
                LIGHT -> false
                DARK -> true
            }
    }
}

/**
 * Status jeda pemantauan hasil pembacaan DataStore (poin #3).
 *
 * - [isPaused] = masih dalam masa jeda (manual ATAU sisa durasi efektif > 0).
 * - [manual] = "sampai dilanjutkan manual" — tidak ada auto-resume.
 * - [remainingMs] = sisa durasi efektif (null saat manual / tidak jeda).
 * - [sinceMs] = epoch tepercaya saat jeda mulai (untuk tampilan HH:mm).
 * - [wasPaused] = ada state jeda tersimpan saat dibaca (termasuk yang sudah
 *   kedaluwarsa sebelum di-self-heal) — dipakai rehydrate untuk tahu bahwa
 *   jeda pernah aktif.
 */
data class PausePersistedState(
    val isPaused: Boolean,
    val manual: Boolean,
    val remainingMs: Long?,
    val sinceMs: Long?,
    val wasPaused: Boolean,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jagamata_settings")

/**
 * Pengaturan aplikasi (PRD §2.8, §2.17–18, US-11).
 * Ambang bisa diubah dari Settings dan langsung berlaku ke state machine
 * tanpa restart service. PIN disimpan sebagai SHA-256 + salt.
 *
 * Poin #10: juga menjadi [TimeAnchorStore] — anchor waktu tepercaya
 * (utc + elapsedRealtime + bootCount) disimpan di DataStore yang sama;
 * "Hapus Semua Data" ([clearAll]) ikut menghapus anchor.
 */
class SettingsRepository(private val context: Context) : TimeAnchorStore {
    val closeThresholdCm: Flow<Float> = read(KEY_CLOSE_CM, DEFAULT_CLOSE_CM)
    val luxThreshold: Flow<Float> = read(KEY_LUX, DEFAULT_LUX)
    val pitchThresholdDeg: Flow<Float> = read(KEY_PITCH, DEFAULT_PITCH)
    val lightModeEnabled: Flow<Boolean> = read(KEY_LIGHT_MODE, false)
    val safeBannerEnabled: Flow<Boolean> = read(KEY_SAFE_BANNER, true)
    val focalPx: Flow<Float> = read(KEY_FOCAL_PX, 0f)
    val onboardingDone: Flow<Boolean> = read(KEY_ONBOARDING_DONE, false)
    val parentPinHash: Flow<String> = read(KEY_PIN_HASH, "")
    val voiceEnabled: Flow<Boolean> = read(KEY_VOICE_ENABLED, true)
    val childName: Flow<String> = read(KEY_CHILD_NAME, "Sahabat")
    val childAge: Flow<Int> = read(KEY_CHILD_AGE, 8)
    val childGrade: Flow<String> = read(KEY_CHILD_GRADE, "Kelas 3 SD")
    val dailyLimitMinutes: Flow<Int> = read(KEY_DAILY_LIMIT_MINUTES, 60)

    /**
     * Poin #5: mode tema UI — "system" | "light" | "dark", default "system".
     * Nilai mentah disimpan; mapping ke [ThemeMode] lewat [ThemeMode.fromStorage].
     */
    val themeMode: Flow<String> = read(KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue)

    /** T5: keinginan memantau — dipersist agar BOOT_COMPLETED bisa melanjutkan pemantauan. */
    val monitoringDesired: Flow<Boolean> = read(KEY_MONITORING_DESIRED, false)

    suspend fun setCloseThresholdCm(value: Float) = write(KEY_CLOSE_CM, value)

    suspend fun setLuxThreshold(value: Float) = write(KEY_LUX, value)

    suspend fun setPitchThresholdDeg(value: Float) = write(KEY_PITCH, value)

    suspend fun setLightModeEnabled(value: Boolean) = write(KEY_LIGHT_MODE, value)

    suspend fun setSafeBannerEnabled(value: Boolean) = write(KEY_SAFE_BANNER, value)

    suspend fun setFocalPx(value: Float) = write(KEY_FOCAL_PX, value)

    suspend fun setOnboardingDone(value: Boolean) = write(KEY_ONBOARDING_DONE, value)

    suspend fun setVoiceEnabled(value: Boolean) = write(KEY_VOICE_ENABLED, value)

    suspend fun setChildName(value: String) = write(KEY_CHILD_NAME, value)

    suspend fun setChildAge(value: Int) = write(KEY_CHILD_AGE, value)

    suspend fun setChildGrade(value: String) = write(KEY_CHILD_GRADE, value)

    suspend fun setDailyLimitMinutes(value: Int) = write(KEY_DAILY_LIMIT_MINUTES, value)

    suspend fun setMonitoringDesired(value: Boolean) = write(KEY_MONITORING_DESIRED, value)

    suspend fun setThemeMode(value: String) = write(KEY_THEME_MODE, ThemeMode.fromStorage(value).storageValue)

    suspend fun setThemeMode(mode: ThemeMode) = write(KEY_THEME_MODE, mode.storageValue)

    suspend fun setParentPin(pin: String) {
        val salt = System.currentTimeMillis().toString()
        val hash = hashPin(pin, salt)
        // Salt + hash harus satu transaksi: dua write terpisah bisa menyisakan
        // salt baru + hash lama jika proses mati di tengah (PIN tidak bisa diverifikasi).
        context.dataStore.edit {
            it[KEY_PIN_SALT] = salt
            it[KEY_PIN_HASH] = hash
        }
    }

    /**
     * Verifikasi PIN orang tua. Tanpa hash tersimpan (belum dibuat, atau baru
     * "Hapus Semua Data") SEMUA PIN ditolak — tidak ada PIN default (T1).
     * Pembuatan PIN pertama lewat [setParentPin] yang tidak memverifikasi PIN lama.
     */
    suspend fun verifyParentPin(pin: String): Boolean {
        val hash = parentPinHash.first()
        val salt = context.dataStore.data.first()[KEY_PIN_SALT]
        return pinMatches(pin, salt, hash)
    }

    /** Status onboarding untuk routing splash (T2). */
    suspend fun isOnboardingDone(): Boolean = onboardingDone.first()

    /** true bila PIN orang tua sudah pernah dibuat (T2). */
    suspend fun hasParentPin(): Boolean = parentPinHash.first().isNotEmpty()

    /** Nilai focalPx hasil kalibrasi; 0 = belum dikalibrasi (T2). */
    suspend fun currentFocalPx(): Float = focalPx.first()

    /**
     * Baca status lockout persisten (T3). Sekaligus "decrement-on-read": sisa
     * durasi dikurangi selisih monotonic sejak penulisan lalu di-stamp ulang,
     * sehingga sisa waktu tidak hilang antar-sesi dan tetap kebal rollback jam dinding.
     */
    suspend fun pinLockoutState(nowElapsedMs: Long = SystemClock.elapsedRealtime()): PinLockoutState {
        var attempts = 0
        var remaining = 0L
        context.dataStore.edit { prefs ->
            attempts = prefs[KEY_PIN_FAILED_ATTEMPTS] ?: 0
            remaining =
                effectiveLockoutRemainingMs(
                    prefs[KEY_PIN_LOCKOUT_REMAINING_MS] ?: 0L,
                    prefs[KEY_PIN_LOCKOUT_STAMP_ELAPSED_MS] ?: 0L,
                    nowElapsedMs,
                )
            prefs[KEY_PIN_LOCKOUT_REMAINING_MS] = remaining
            prefs[KEY_PIN_LOCKOUT_STAMP_ELAPSED_MS] = nowElapsedMs
        }
        return PinLockoutState(attempts, remaining)
    }

    /**
     * Catat satu kegagalan verifikasi PIN (T3). Counter naik permanen (hanya
     * direset saat sukses) dan lockout eksponensial dipasang begitu mencapai
     * ambang [lockoutDurationMs].
     */
    suspend fun registerFailedPinAttempt(nowElapsedMs: Long = SystemClock.elapsedRealtime()): PinLockoutState {
        var attempts = 0
        var remaining = 0L
        context.dataStore.edit { prefs ->
            val prevRemaining =
                effectiveLockoutRemainingMs(
                    prefs[KEY_PIN_LOCKOUT_REMAINING_MS] ?: 0L,
                    prefs[KEY_PIN_LOCKOUT_STAMP_ELAPSED_MS] ?: 0L,
                    nowElapsedMs,
                )
            attempts = (prefs[KEY_PIN_FAILED_ATTEMPTS] ?: 0) + 1
            prefs[KEY_PIN_FAILED_ATTEMPTS] = attempts
            // Eskalasi jadwal tidak boleh memperpendek lockout yang masih berjalan.
            remaining = maxOf(prevRemaining, lockoutDurationMs(attempts))
            prefs[KEY_PIN_LOCKOUT_REMAINING_MS] = remaining
            prefs[KEY_PIN_LOCKOUT_STAMP_ELAPSED_MS] = nowElapsedMs
        }
        return PinLockoutState(attempts, remaining)
    }

    /** Reset counter percobaan + lockout setelah verifikasi sukses (T3). */
    suspend fun resetPinAttempts() {
        context.dataStore.edit {
            it[KEY_PIN_FAILED_ATTEMPTS] = 0
            it[KEY_PIN_LOCKOUT_REMAINING_MS] = 0L
            it[KEY_PIN_LOCKOUT_STAMP_ELAPSED_MS] = 0L
        }
    }

    // ------------------------------------------------- jeda pemantauan (poin #3)

    /**
     * Simpan state jeda (poin #3). [remainingMs] = durasi otomatis (null saat
     * manual); stamp [nowElapsedMs] dipakai agar sisa durasi terhitung dari
     * `elapsedRealtime` monotonik (kebal rollback jam dinding; reboot → sisa
     * dianggap penuh, fail-safe tidak pernah menyalakan service di tengah jeda).
     */
    suspend fun setPaused(
        remainingMs: Long?,
        manual: Boolean,
        sinceMs: Long,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        context.dataStore.edit {
            it[KEY_PAUSE_MANUAL] = manual
            it[KEY_PAUSE_REMAINING_MS] = if (manual) 0L else (remainingMs ?: 0L).coerceAtLeast(0L)
            it[KEY_PAUSE_STAMP_ELAPSED_MS] = nowElapsedMs
            it[KEY_PAUSE_SINCE_MS] = sinceMs
        }
    }

    /** Bersihkan state jeda (resume manual / auto-resume selesai). */
    suspend fun clearPaused() {
        context.dataStore.edit {
            it[KEY_PAUSE_MANUAL] = false
            it[KEY_PAUSE_REMAINING_MS] = 0L
            it[KEY_PAUSE_STAMP_ELAPSED_MS] = 0L
            it[KEY_PAUSE_SINCE_MS] = 0L
        }
    }

    /**
     * Baca state jeda dengan decrement-on-read (semantik sama dengan lockout T3):
     * sisa durasi dikurangi selisih monotonic sejak penulisan lalu di-stamp ulang.
     * Jeda yang sudah kedaluwarsa di-self-heal (keys dibersihkan) — [PausePersistedState.wasPaused]
     * tetap true agar pemanggil tahu jeda pernah ada.
     */
    suspend fun pauseState(nowElapsedMs: Long = SystemClock.elapsedRealtime()): PausePersistedState {
        var result = PausePersistedState(false, false, null, null, false)
        context.dataStore.edit { prefs ->
            val manual = prefs[KEY_PAUSE_MANUAL] ?: false
            val stored = prefs[KEY_PAUSE_REMAINING_MS] ?: 0L
            val sinceRaw = prefs[KEY_PAUSE_SINCE_MS] ?: 0L
            val since = if (sinceRaw > 0L) sinceRaw else null
            val wasPaused = manual || stored > 0L
            when {
                !wasPaused -> result = PausePersistedState(false, false, null, null, false)
                manual -> result = PausePersistedState(true, true, null, since, true)
                else -> {
                    val effective =
                        effectiveLockoutRemainingMs(
                            storedRemainingMs = stored,
                            stampElapsedMs = prefs[KEY_PAUSE_STAMP_ELAPSED_MS] ?: 0L,
                            nowElapsedMs = nowElapsedMs,
                        )
                    if (effective > 0L) {
                        prefs[KEY_PAUSE_REMAINING_MS] = effective
                        prefs[KEY_PAUSE_STAMP_ELAPSED_MS] = nowElapsedMs
                        result = PausePersistedState(true, false, effective, since, true)
                    } else {
                        // Kedaluwarsa — bersihkan sisa state.
                        prefs[KEY_PAUSE_MANUAL] = false
                        prefs[KEY_PAUSE_REMAINING_MS] = 0L
                        prefs[KEY_PAUSE_STAMP_ELAPSED_MS] = 0L
                        prefs[KEY_PAUSE_SINCE_MS] = 0L
                        result = PausePersistedState(false, false, null, null, true)
                    }
                }
            }
        }
        return result
    }

    suspend fun clearAll() {
        context.dataStore.edit { it.clear() }
    }

    // ------------------------------------------------- anchor waktu (poin #10)

    override suspend fun loadAnchor(): TimeAnchor? {
        val prefs = context.dataStore.data.first()
        val utcMs = prefs[KEY_TIME_ANCHOR_UTC_MS] ?: return null
        val elapsedMs = prefs[KEY_TIME_ANCHOR_ELAPSED_MS] ?: return null
        val bootCount = prefs[KEY_TIME_ANCHOR_BOOT_COUNT] ?: return null
        return TimeAnchor(
            utcMs = utcMs,
            elapsedMs = elapsedMs,
            bootCount = bootCount,
            lastSyncMs = prefs[KEY_TIME_LAST_SYNC_MS] ?: 0L,
        )
    }

    override suspend fun saveAnchor(anchor: TimeAnchor) {
        context.dataStore.edit {
            it[KEY_TIME_ANCHOR_UTC_MS] = anchor.utcMs
            it[KEY_TIME_ANCHOR_ELAPSED_MS] = anchor.elapsedMs
            it[KEY_TIME_ANCHOR_BOOT_COUNT] = anchor.bootCount
            it[KEY_TIME_LAST_SYNC_MS] = anchor.lastSyncMs
        }
    }

    private fun <T> read(
        key: Preferences.Key<T>,
        default: T,
    ): Flow<T> = context.dataStore.data.map { it[key] ?: default }

    private suspend fun <T> write(
        key: Preferences.Key<T>,
        value: T,
    ) {
        context.dataStore.edit { it[key] = value }
    }

    companion object {
        const val DEFAULT_CLOSE_CM = 30f
        const val DEFAULT_LUX = 150f
        const val DEFAULT_PITCH = 30f
        const val DEFAULT_FOCAL_PX = 560f

        // Rentang slider Settings (PRD §2.17)
        const val CLOSE_CM_RANGE_MIN = 20f
        const val CLOSE_CM_RANGE_MAX = 50f
        const val LUX_RANGE_MIN = 50f
        const val LUX_RANGE_MAX = 500f
        const val PITCH_RANGE_MIN = 20f
        const val PITCH_RANGE_MAX = 60f

        private val KEY_CLOSE_CM = floatPreferencesKey("close_threshold_cm")
        private val KEY_LUX = floatPreferencesKey("lux_threshold")
        private val KEY_PITCH = floatPreferencesKey("pitch_threshold_deg")
        private val KEY_LIGHT_MODE = booleanPreferencesKey("light_mode_enabled")
        private val KEY_SAFE_BANNER = booleanPreferencesKey("safe_banner_enabled")
        private val KEY_FOCAL_PX = floatPreferencesKey("focal_px")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val KEY_PIN_HASH = stringPreferencesKey("parent_pin_hash")
        private val KEY_PIN_SALT = stringPreferencesKey("parent_pin_salt")
        private val KEY_PIN_FAILED_ATTEMPTS = intPreferencesKey("pin_failed_attempts")
        private val KEY_PIN_LOCKOUT_REMAINING_MS = longPreferencesKey("pin_lockout_remaining_ms")
        private val KEY_PIN_LOCKOUT_STAMP_ELAPSED_MS = longPreferencesKey("pin_lockout_stamp_elapsed_ms")
        private val KEY_VOICE_ENABLED = booleanPreferencesKey("kiko_voice_enabled")
        private val KEY_CHILD_NAME = stringPreferencesKey("child_name")
        private val KEY_CHILD_AGE = intPreferencesKey("child_age")
        private val KEY_CHILD_GRADE = stringPreferencesKey("child_grade")
        private val KEY_DAILY_LIMIT_MINUTES = intPreferencesKey("daily_limit_minutes")
        private val KEY_MONITORING_DESIRED = booleanPreferencesKey("monitoring_desired")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")

        // State jeda pemantauan (poin #3) — sisa-durasi + stamp elapsedRealtime.
        private val KEY_PAUSE_MANUAL = booleanPreferencesKey("pause_manual")
        private val KEY_PAUSE_REMAINING_MS = longPreferencesKey("pause_remaining_ms")
        private val KEY_PAUSE_STAMP_ELAPSED_MS = longPreferencesKey("pause_stamp_elapsed_ms")
        private val KEY_PAUSE_SINCE_MS = longPreferencesKey("pause_since_ms")

        // Anchor waktu tepercaya (poin #10) — hilang = belum pernah sync / baru dihapus.
        private val KEY_TIME_ANCHOR_UTC_MS = longPreferencesKey("time_anchor_utc_ms")
        private val KEY_TIME_ANCHOR_ELAPSED_MS = longPreferencesKey("time_anchor_elapsed_ms")
        private val KEY_TIME_ANCHOR_BOOT_COUNT = intPreferencesKey("time_anchor_boot_count")
        private val KEY_TIME_LAST_SYNC_MS = longPreferencesKey("time_last_sync_ms")

        /**
         * Lockout eksponensial (T3): kegagalan ke-5 → 1 menit, ke-6 → 5 menit,
         * ke-7 → 15 menit, ke-8 dan seterusnya → 60 menit. Di bawah 5 kegagalan
         * beruntun tidak ada lockout. Counter TIDAK direset saat lockout habis —
         * hanya verifikasi sukses yang mereset.
         */
        fun lockoutDurationMs(failedAttempts: Int): Long =
            when {
                failedAttempts >= 8 -> 60 * 60_000L
                failedAttempts == 7 -> 15 * 60_000L
                failedAttempts == 6 -> 5 * 60_000L
                failedAttempts == 5 -> 1 * 60_000L
                else -> 0L
            }

        /**
         * Sisa lockout efektif dari semantik sisa-durasi (T3).
         * [storedRemainingMs] = sisa durasi saat penulisan, [stampElapsedMs] =
         * `SystemClock.elapsedRealtime()` saat penulisan. Dihitung dari selisih
         * monotonic sehingga rollback jam dinding tidak memendekkan lockout.
         * Bila elapsedRealtime turun (perangkat baru di-boot, delta < 0) sisa
         * waktu tetap penuh — fail-safe, restart tidak membobol lockout;
         * pemanggil (lihat [SettingsRepository.pinLockoutState]) men-stamp ulang
         * sehingga hitung mundur berjalan normal dari sisa penuh tersebut.
         */
        fun effectiveLockoutRemainingMs(
            storedRemainingMs: Long,
            stampElapsedMs: Long,
            nowElapsedMs: Long,
        ): Long {
            if (storedRemainingMs <= 0L) return 0L
            val delta = nowElapsedMs - stampElapsedMs
            return if (delta < 0L) {
                storedRemainingMs
            } else {
                (storedRemainingMs - delta).coerceAtLeast(0L)
            }
        }

        /**
         * Keputusan verifikasi PIN murni (T1): hash kosong (PIN belum dibuat atau
         * baru dihapus) menolak SEMUA PIN — tidak ada PIN default. Salt hilang
         * juga menolak. Selebihnya cocokkan [hashPin] == hash.
         */
        fun pinMatches(
            pin: String,
            salt: String?,
            hash: String,
        ): Boolean {
            if (hash.isEmpty() || salt == null) return false
            return hashPin(pin, salt) == hash
        }

        /** SHA-256(pin + salt) hex (US-11, implementasi minimal). */
        fun hashPin(
            pin: String,
            salt: String,
        ): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest((pin + salt).toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
