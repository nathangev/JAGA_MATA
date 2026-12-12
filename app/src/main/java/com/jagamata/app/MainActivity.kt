package com.jagamata.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.data.ThemeMode
import com.jagamata.app.service.DetectionForegroundService
import com.jagamata.app.service.OverlayService
import com.jagamata.app.ui.components.AppWarningBanner
import com.jagamata.app.ui.navigation.AppNav
import com.jagamata.app.ui.navigation.ParentGate
import com.jagamata.app.ui.navigation.ParentSession
import com.jagamata.app.ui.navigation.ResumePinRequest
import com.jagamata.app.ui.navigation.Routes
import com.jagamata.app.ui.theme.JagaMataTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // DEBUG: tampilkan stacktrace force-close sebelumnya (dari CrashLog)
        // agar bisa di-screenshot tanpa adb. Hapus file setelah dibaca.
        if (BuildConfig.DEBUG) {
            CrashLog.readAndClear(this)?.let { trace ->
                android.app.AlertDialog.Builder(this)
                    .setTitle("Crash sebelumnya")
                    .setMessage(trace.take(3500))
                    .setPositiveButton("Tutup", null)
                    .show()
            }
        }
        // B37: cegah screenshot/preview Recents memperlihatkan layar anak/PIN.
        window.setFlags(
            android.view.WindowManager.LayoutParams.FLAG_SECURE,
            android.view.WindowManager.LayoutParams.FLAG_SECURE,
        )
        // Poin #3: aksi notifikasi "Lanjutkan" → minta PIN dulu, baru resume.
        handleResumeAfterPin(intent)
        handleResumeMonitoring(intent)
        // Capture desain: adb shell am start ... --es screen "<slug>"
        val screenSlug = intent.getStringExtra(EXTRA_SCREEN)
        // Hanya debug: bypass gerbang PIN agar pipeline screenshot (--es screen) tetap
        // bisa menangkap layar sensitif tanpa PIN (DEV-37, deviasi yang didokumentasikan).
        if (BuildConfig.DEBUG && screenSlug != null) {
            ParentSession.unlocked = true
        }
        val startDestination =
            if (BuildConfig.DEBUG) {
                Routes.routeForSlug(screenSlug) ?: Routes.SPLASH
            } else {
                Routes.SPLASH
            }
        // T6: cermin status "pernah terkalibrasi" dari DataStore ke gerbang rute —
        // kalibrasi ulang (focal tersimpan) wajib PIN, kalibrasi pertama tidak.
        lifecycleScope.launch {
            SettingsRepository(applicationContext).focalPx.collect { focal ->
                ParentSession.hasSavedFocal = focal > 0f
            }
        }
        // T4: setelah process death, back stack yang di-restore `rememberNavController`
        // tidak boleh langsung memperlihatkan layar sensitif tanpa PIN — buang seluruh
        // back stack yang di-restore dan mulai dari BERANDA.
        val restoreWithoutSession = savedInstanceState != null && !ParentSession.unlocked
        val settingsRepo = SettingsRepository(applicationContext)
        setContent {
            // Poin #5: themeMode DataStore → darkTheme; system → isSystemInDarkTheme().
            val themeModeRaw by settingsRepo.themeMode.collectAsState(initial = ThemeMode.DEFAULT.storageValue)
            val darkTheme =
                ThemeMode.resolveDark(
                    ThemeMode.fromStorage(themeModeRaw),
                    systemDark = isSystemInDarkTheme(),
                )
            JagaMataTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    // Poin #1: slot banner in-app di atas — mendorong konten ke bawah
                    // sehingga tidak menutupi judul halaman (bukan overlay sistem).
                    val bannerState by OverlayService.bannerState.collectAsState()
                    Column(modifier = Modifier.fillMaxSize()) {
                        AppWarningBanner(state = bannerState)
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            AppNav(
                                startDestination = startDestination,
                                resetBackStackToBeranda = restoreWithoutSession,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // DEV-37: auto-relock bila sesi lebih dari 5 menit di latar-belakang.
        ParentSession.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        // POINT 2: relock saat ke latar — tetapi bukan saat activity dibuat ulang
        // karena perubahan konfigurasi (mis. tema gelap sistem berganti).
        if (ParentGate.shouldLockOnStop(isChangingConfigurations)) {
            ParentSession.onAppBackground()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTop: notifikasi "Lanjutkan" saat activity sudah hidup → onNewIntent.
        handleResumeAfterPin(intent)
        handleResumeMonitoring(intent)
    }

    /**
     * Poin #3: notifikasi "Masa jeda selesai" (Android 11+ tidak boleh start FGS
     * kamera dari latar) → activity di depan, lanjutkan pemantauan bila jeda
     * memang sudah habis. Tanpa PIN: jeda berakhir sesuai pilihan orang tua.
     */
    private fun handleResumeMonitoring(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_RESUME_MONITORING, false) != true) return
        intent.removeExtra(EXTRA_RESUME_MONITORING)
        val settings = SettingsRepository(applicationContext)
        lifecycleScope.launch {
            runCatching {
                val desired = settings.monitoringDesired.first()
                val paused = settings.pauseState().isPaused
                if (desired && !paused && !DetectionForegroundService.isRunning.value) {
                    DetectionForegroundService.start(applicationContext)
                }
            }
        }
    }

    /** Poin #3: extra notifikasi jeda → AppNav membuka KUNCI (PIN) sebelum resume. */
    private fun handleResumeAfterPin(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_RESUME_AFTER_PIN, false) == true) {
            ResumePinRequest.request()
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val EXTRA_RESUME_AFTER_PIN = "resume_after_pin"
        const val EXTRA_RESUME_MONITORING = "resume_monitoring"
    }
}
