package com.jagamata.app.ui.theme

import android.content.Context
import android.content.res.Configuration
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.data.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Poin #5: cache proses untuk setelan tema (Ikuti Sistem / Terang / Gelap).
 * View non-Compose (overlay XML di OverlayService) tidak lewat JagaMataTheme,
 * jadi `values-night` hanya mengikuti sistem — cache ini membuat overlay juga
 * mengikuti pilihan di aplikasi.
 */
object AppThemeModeCache {
    @Volatile
    var current: ThemeMode = ThemeMode.DEFAULT
        private set

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Mulai mengamati DataStore sekali per proses (idempoten, murah dipanggil ulang). */
    fun ensureObserving(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val settings = SettingsRepository(context.applicationContext)
        scope.launch {
            runCatching {
                settings.themeMode.collect { raw -> current = ThemeMode.fromStorage(raw) }
            }
        }
    }
}

/**
 * Murni: ganti bit night di [uiMode] sesuai [mode]. SYSTEM → tidak diubah.
 */
fun uiModeForThemeMode(
    uiMode: Int,
    mode: ThemeMode,
): Int {
    val night =
        when (mode) {
            ThemeMode.SYSTEM -> return uiMode
            ThemeMode.LIGHT -> Configuration.UI_MODE_NIGHT_NO
            ThemeMode.DARK -> Configuration.UI_MODE_NIGHT_YES
        }
    return (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
}

/**
 * Context yang resource `values-night`-nya mengikuti setelan tema aplikasi.
 * Pakai untuk `LayoutInflater.from(...)` pada overlay sistem.
 */
fun Context.withAppThemeMode(): Context {
    AppThemeModeCache.ensureObserving(this)
    val mode = AppThemeModeCache.current
    if (mode == ThemeMode.SYSTEM) return this
    val config = Configuration(resources.configuration)
    config.uiMode = uiModeForThemeMode(config.uiMode, mode)
    return createConfigurationContext(config)
}
