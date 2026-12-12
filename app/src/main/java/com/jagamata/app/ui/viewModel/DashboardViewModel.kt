package com.jagamata.app.ui.viewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jagamata.app.data.AppClock
import com.jagamata.app.data.AppDatabase
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.data.StatsRepository
import com.jagamata.app.data.appClock
import com.jagamata.app.data.dayInitial
import com.jagamata.app.data.localDayEpoch
import com.jagamata.app.data.localDaysEndingAt
import com.jagamata.app.detection.CycleSummary
import com.jagamata.app.detection.RiskLevel
import com.jagamata.app.service.DetectionForegroundService
import com.jagamata.app.service.PauseSessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * State dasbor orang tua (PRD US-10): 3 angka pekan ini, strip siklus live,
 * grafik 7 hari dari rata-rata jarak snapshot (M10: satu rumus via [StatsRepository]).
 * #9: "sekarang" diinjeksi via [AppClock].
 */
class DashboardViewModel(
    private val database: AppDatabase,
    private val clock: AppClock = appClock(),
) : ViewModel() {
    constructor() : this(DetectionServiceLocator.database())

    private val stats = StatsRepository(database, clock)

    data class UiState(
        val weeklyCloseViolations: Int = 0,
        val weeklyDarkMinutes: Int = 0,
        val weeklyPostureViolations: Int = 0,
        val lastCycle: CycleSummary? = null,
        val riskLevel: RiskLevel = RiskLevel.OK,
        /** Rata-rata jarak 7 hari kalender terakhir — label "Jarak rata-rata 7 hari" (M10). */
        val avgDistance7DaysCm: Float? = null,
        /**
         * Seri grafik 7 hari kalender terakhir (berakhir hari ini):
         * null = hari tanpa data → celah garis (T14), bukan angka karangan.
         */
        val weeklyDistanceSeries: List<Float?> = emptyList(),
        /** Label hari (inisial Indonesia) untuk 7 titik seri — dari tanggal nyata (T14). */
        val weeklyDayLabels: List<String> = emptyList(),
        val pausedSessionsToday: Int = 0,
        val isMonitoring: Boolean = false,
        /** T5: waktu jeda dimulai (epoch ms); 0 = tidak sedang dijeda. */
        val pausedSinceEpochMs: Long = 0L,
        /** Poin #10: hari dengan siklus aktif tapi belum terverifikasi (caption jujur). */
        val pendingVerificationDays: Int = 0,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState

    init {
        viewModelScope.launch {
            DetectionForegroundService.lastCycle.collect { cycle ->
                _uiState.value = _uiState.value.copy(lastCycle = cycle)
            }
        }
        viewModelScope.launch {
            DetectionForegroundService.riskLevel.collect { level ->
                _uiState.value = _uiState.value.copy(riskLevel = level)
            }
        }
        viewModelScope.launch {
            DetectionForegroundService.isRunning.collect { running ->
                _uiState.value =
                    _uiState.value.copy(
                        isMonitoring = running,
                        pausedSinceEpochMs =
                            if (running) 0L else DetectionForegroundService.pausedSinceEpochMs.value,
                    )
            }
        }
        // T5: status jeda ikut berubah tanpa fluktuasi isRunning (mis. jeda dicatat).
        viewModelScope.launch {
            DetectionForegroundService.pausedSinceEpochMs.collect { since ->
                _uiState.value = _uiState.value.copy(pausedSinceEpochMs = since)
            }
        }
        refresh()
    }

    /**
     * Muat statistik dengan jendela eksplisit (M10).
     * [luxThresholdCm] ambang lux aktif dari pengaturan (T9) — dikirim dari layar
     * karena ViewModel tidak memegang Context.
     */
    fun refresh(luxThresholdCm: Float = SettingsRepository.DEFAULT_LUX) {
        viewModelScope.launch {
            val now = clock.now()
            val weekly = stats.weeklyCounts(luxThresholdCm, now)
            val todayStart = dayStartMs(now, clock.zone())
            // Poin #3: jeda baru dicatat PAUSED_BY_PARENT; data lama PAUSED_BY_CHILD tetap terhitung.
            val pausedToday =
                database.violationDao().countByTypeSince(PauseSessionManager.TYPE_PAUSED_BY_PARENT, todayStart) +
                    database.violationDao().countByTypeSince(PauseSessionManager.TYPE_PAUSED_BY_CHILD, todayStart)
            _uiState.value =
                _uiState.value.copy(
                    weeklyCloseViolations = weekly.closeViolations,
                    weeklyDarkMinutes = weekly.darkMinutes,
                    weeklyPostureViolations = weekly.postureViolations,
                    pausedSessionsToday = pausedToday,
                    avgDistance7DaysCm = stats.avgDistance7DaysCm(now),
                    weeklyDistanceSeries = stats.avgDistanceSeries(days = 7, nowMs = now),
                    weeklyDayLabels =
                        localDaysEndingAt(localDayEpoch(now, clock.zone()), 7).map { dayInitial(it) },
                    pendingVerificationDays = stats.pendingVerificationDays(now),
                )
        }
    }
}

/**
 * Awal hari kalender lokal (00:00.000) untuk [nowMs] — jendela hitungan "hari ini".
 * #9/#10: default dari [appClock] (waktu tepercaya); test boleh menginjeksi keduanya.
 */
internal fun dayStartMs(
    nowMs: Long = appClock().now(),
    zone: TimeZone = appClock().zone(),
): Long {
    val cal = java.util.Calendar.getInstance(zone)
    cal.timeInMillis = nowMs
    cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
    cal.set(java.util.Calendar.MINUTE, 0)
    cal.set(java.util.Calendar.SECOND, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}
