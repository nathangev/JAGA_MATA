package com.jagamata.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Status deteksi manipulasi jam HP (poin #10).
 *
 * Diputuskan oleh [TrustedTimeProvider.evaluateIntegrity] (selisih jam sistem
 * vs tepercaya > 5 menit); dipantau Dashboard Orang Tua sebagai chip peringatan.
 * Saat `true`: sesi orang tua dikunci, snapshot baru tidak diverifikasi
 * (streak/hadiah tidak bertambah), dan `ViolationLog` TIME_TAMPER dicatat.
 */
object TimeIntegrity {
    private val _tampered = MutableStateFlow(false)

    /** true bila jam HP terdeteksi diubah (chip "Jam HP diubah" di Dashboard). */
    val tampered: StateFlow<Boolean> = _tampered.asStateFlow()

    fun markTampered() {
        _tampered.value = true
    }

    fun clearTampered() {
        _tampered.value = false
    }
}
