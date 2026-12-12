package com.jagamata.app.ui.navigation

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jagamata.app.BuildConfig
import com.jagamata.app.MainActivity
import com.jagamata.app.R
import com.jagamata.app.data.AppDatabase
import com.jagamata.app.data.PinLockoutState
import com.jagamata.app.data.SettingsRepository
import com.jagamata.app.data.appClock
import com.jagamata.app.service.DetectionForegroundService
import com.jagamata.app.service.NotificationHelper
import com.jagamata.app.service.PauseResumeWorker
import com.jagamata.app.service.PauseSessionManager
import com.jagamata.app.service.SettingsPauseStateStore
import com.jagamata.app.ui.child.AlarmBlocked
import com.jagamata.app.ui.child.BerandaScreen
import com.jagamata.app.ui.child.BreakScreen
import com.jagamata.app.ui.common.OverlayDenied
import com.jagamata.app.ui.debug.DebugGallery
import com.jagamata.app.ui.live.PantauLiveScreen
import com.jagamata.app.ui.onboarding.CalibrationScreen
import com.jagamata.app.ui.onboarding.OnboardingFlow
import com.jagamata.app.ui.onboarding.PermissionWizardScreen
import com.jagamata.app.ui.onboarding.SplashScreen
import com.jagamata.app.ui.parent.ChildProfileScreen
import com.jagamata.app.ui.parent.DailyStatsScreen
import com.jagamata.app.ui.parent.DashboardScreen
import com.jagamata.app.ui.parent.DeleteDataScreen
import com.jagamata.app.ui.parent.LockScreen
import com.jagamata.app.ui.parent.PrivacyScreen
import com.jagamata.app.ui.parent.RewardsScreen
import com.jagamata.app.ui.parent.SettingsScreen
import com.jagamata.app.ui.parent.WeeklyReportScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Navigasi tab bottom nav: 0 Beranda · 1 Pantau · 2 Hadiah · 3 Orang Tua (via gerbang PIN, DEV-37). */
fun NavHostController.openTab(index: Int) {
    val route =
        when (index) {
            0 -> Routes.BERANDA
            1 -> Routes.PANTAU_LIVE
            2 -> Routes.HADIAH
            else -> Routes.DASHBOARD
        }
    // Tab 0/1/2 lolos apa adanya (rute non-sensitif); hanya DASHBOARD yang bisa
    // diarahkan ke KUNCI saat sesi masih terkunci.
    navigate(ParentSession.tryNavigate(route)) {
        popUpTo(Routes.BERANDA) { inclusive = false }
        launchSingleTop = true
    }
}

/**
 * Navigasi ter-gerbang (DEV-37): rute sensitif ([ParentGate.requiresGate]) hanya bisa
 * dibuka langsung saat [ParentSession.unlocked]; selain itu tujuan disimpan di [pending]
 * dan pengguna diarahkan ke [Routes.KUNCI] lebih dulu. Rute non-sensitif lolos apa adanya.
 * [options] hanya dipakai untuk navigasi langsung (tanpa pengalihan gerbang).
 */
private fun NavHostController.navigateGated(
    route: String,
    pending: MutableState<String?>,
    options: (NavOptionsBuilder.() -> Unit)? = null,
) {
    val target = ParentSession.tryNavigate(route)
    // target != route = dialihkan ke KUNCI (route == KUNCI sendiri bukan pengalihan).
    if (target != route) {
        pending.value = route
        navigate(target)
    } else if (options != null) {
        navigate(target, options)
    } else {
        navigate(target)
    }
}

/**
 * Penjaga rute terpusat (T4 + T6 + POINT 2). Memeriksa tujuan yang sedang tampil — termasuk
 * entri back stack yang di-restore setelah process death dan tujuan dari deep link —
 * dan menggantinya dengan [Routes.KUNCI] (+ pending = tujuan asli) bila sesi terkunci
 * sementara tujuannya butuh PIN. Juga menangani relock saat kembali dari latar-belakang
 * (status unlock berubah tanpa navigasi baru) dan relock saat navigasi meninggalkan
 * area ortu menuju rute anak (POINT 2).
 */
@Composable
private fun ParentRouteGuard(
    navController: NavHostController,
    pending: MutableState<String?>,
) {
    val unlocked = ParentSession.unlocked
    val currentEntry by navController.currentBackStackEntryAsState()
    val route = currentEntry?.destination?.route

    // POINT 2: listener perubahan destination NavController — setiap transisi
    // (termasuk yang terjadi beruntun di satu frame) dievaluasi; meninggalkan
    // area ortu menuju rute anak mengunci sesi orang tua
    // (logika murni: ParentGate.shouldLockOnDestinationChange).
    DisposableEffect(navController) {
        var previousRoute: String? = null
        val listener =
            NavController.OnDestinationChangedListener { _, destination, _ ->
                val to = destination.route ?: return@OnDestinationChangedListener
                ParentSession.onDestinationChanged(previousRoute, to)
                previousRoute = to
            }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    LaunchedEffect(route, unlocked) {
        // Baca tujuan saat eksekusi (bukan snapshot saat composition) agar reset
        // back stack yang berjalan di frame yang sama tidak digagalkan guard.
        val current = navController.currentBackStackEntry?.destination?.route
        if (current == null || current == Routes.KUNCI) return@LaunchedEffect
        if (unlocked || !ParentSession.requiresGate(current)) return@LaunchedEffect
        pending.value = current
        navController.navigate(Routes.KUNCI) {
            // Ganti entri sensitif: batal dari KUNCI tidak kembali ke layar terkunci.
            popUpTo(current) { inclusive = true }
            launchSingleTop = true
        }
    }
}

@Composable
fun AppNav(
    navController: NavHostController = rememberNavController(),
    startDestination: String = Routes.SPLASH,
    resetBackStackToBeranda: Boolean = false,
) {
    // Tujuan tertunda saat gerbang PIN menahan rute sensitif (DEV-37).
    val pending = ParentSession.pendingState
    val appContext = LocalContext.current.applicationContext
    // Poin #3: dialog durasi jeda di level AppNav — KUNCI membukanya setelah PIN
    // (jeda tertunda dieksekusi dengan pilihan durasi, bukan langsung pause).
    var pauseDialogVisible by remember { mutableStateOf(false) }

    // Sesi jeda (DEV-36 + poin #3) di level AppNav — satu instance agar KUNCI bisa
    // mengeksekusi jeda tertunda setelah PIN (T5) dan timer auto-resume tetap hidup.
    // Durasi dipilih ortu: 15/30/60 menit atau sampai manual (PauseSessionManager).
    val pauseManager =
        remember {
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            PauseSessionManager(
                scope = appScope,
                recordPause = { log ->
                    appScope.launch {
                        AppDatabase.getInstance(appContext).violationDao().insert(log)
                    }
                },
                notifyParent = {
                    NotificationHelper.throttledAlert(
                        appContext,
                        appContext.getString(R.string.pause_notify_title),
                        appContext.getString(R.string.pause_notify_body),
                        isCrucial = false,
                        notificationId = NotificationHelper.NOTIF_ID_PAUSE_INFO,
                    )
                },
                // T5/poin #3: jeda = service berhenti sementara (monitoringDesired
                // tetap true) + notifikasi jeda dengan sisa waktu (jam tepercaya).
                stopMonitoring = { untilEpoch ->
                    DetectionForegroundService.pauseMonitoring(appContext, untilEpoch)
                    // Auto-resume tahan proses mati/reboot (WorkManager); manual → tanpa timer.
                    if (untilEpoch != null) {
                        PauseResumeWorker.schedule(appContext, untilEpoch - appClock().now())
                    } else {
                        PauseResumeWorker.cancel(appContext)
                    }
                },
                // Start FGS dari latar dilarang di Android 12+ → resumeNow memilih
                // start langsung (app di depan) atau notifikasi "masa jeda selesai".
                startMonitoring = {
                    PauseResumeWorker.cancel(appContext)
                    PauseResumeWorker.resumeNow(appContext)
                },
                clock = { appClock().now() },
                stateStore = SettingsPauseStateStore(SettingsRepository(appContext)),
            )
        }

    // Poin #3: rehydrate — proses mati di tengah jeda → jadwalkan ulang auto-resume
    // dari sisa durasi; jeda sudah kedaluwarsa → bila memang diinginkan, start lagi.
    LaunchedEffect(pauseManager) {
        // Gagal baca DataStore / start service tidak boleh membunuh activity (Beranda).
        runCatching {
            val settings = SettingsRepository(appContext)
            val pause = settings.pauseState()
            val remaining = pause.remainingMs
            when {
                pause.isPaused && !pause.manual && remaining != null && remaining > 0L ->
                    pauseManager.scheduleAutoResume(remaining)
                pause.wasPaused && !pause.isPaused -> {
                    // Jeda habis saat proses mati — lanjutkan bila memang diinginkan.
                    val desired = settings.monitoringDesired.first()
                    if (desired && !DetectionForegroundService.isRunning.value) {
                        DetectionForegroundService.start(appContext)
                    }
                }
            }
        }
    }

    // Poin #3: permintaan resume dari notifikasi "Lanjutkan" / Dashboard → PIN dulu.
    // launchSingleTop: dari Dashboard hangat, KUNCI ditumpuk lalu popBackStack
    // kembali ke Dashboard; cold start ditangani splash/resetBackStack di bawah.
    val resumeSequence by ResumePinRequest.sequence.collectAsState()
    LaunchedEffect(resumeSequence) {
        if (resumeSequence > 0 && ResumePinRequest.pending) {
            navController.navigate(Routes.KUNCI) { launchSingleTop = true }
        }
    }

    // T4: setelah process death tanpa sesi ortu, buang back stack yang di-restore
    // dan mulai dari BERANDA. pending ikut dikosongkan agar unlock berikutnya netral.
    if (resetBackStackToBeranda) {
        LaunchedEffect(navController) {
            pending.value = null
            if (ResumePinRequest.pending) {
                // Poin #3: restore process death saat menunggu PIN resume → KUNCI dulu.
                navController.navigate(Routes.KUNCI) {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            } else {
                navController.navigate(Routes.BERANDA) {
                    popUpTo(navController.graph.id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    ParentRouteGuard(navController = navController, pending = pending)

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.SPLASH) {
            val context = LocalContext.current
            val settingsRepo = remember { SettingsRepository(context) }
            val scope = rememberCoroutineScope()
            val hasCamera =
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            // Capture desain (--es screen) tidak boleh terjebak onboarding —
            // koordinasi dengan MainActivity yang men-set ParentSession.unlocked (T2).
            val debugCapture =
                ParentSession.unlocked ||
                    (
                        BuildConfig.DEBUG &&
                            (context as? android.app.Activity)
                                ?.intent
                                ?.getStringExtra(MainActivity.EXTRA_SCREEN) != null
                    )
            SplashScreen(
                onFinished = {
                    when {
                        debugCapture -> {
                            navController.navigate(Routes.BERANDA) {
                                popUpTo(Routes.SPLASH) { inclusive = true }
                            }
                        }
                        // Poin #3: start dari notifikasi "Lanjutkan" → langsung ke
                        // PIN; jangan tertimpa routing splash biasa.
                        ResumePinRequest.pending -> {
                            navController.navigate(Routes.KUNCI) {
                                popUpTo(Routes.SPLASH) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                        else ->
                            scope.launch {
                                // T2: routing berdasarkan status setup nyata —
                                // onboarding selesai + PIN dibuat + kalibrasi menghasilkan focalPx.
                                // Gagal baca DataStore → anggap setup belum lengkap (ke onboarding),
                                // jangan biarkan exception membunuh activity.
                                val setupComplete =
                                    runCatching {
                                        hasCamera &&
                                            settingsRepo.isOnboardingDone() &&
                                            settingsRepo.hasParentPin() &&
                                            settingsRepo.currentFocalPx() > 0f
                                    }.getOrDefault(false)
                                navController.navigate(
                                    if (setupComplete) Routes.BERANDA else Routes.ONBOARDING,
                                ) {
                                    popUpTo(Routes.SPLASH) { inclusive = true }
                                }
                            }
                    }
                },
            )
        }
        composable(Routes.ONBOARDING) {
            OnboardingFlow(
                onDone = {
                    navController.navigate(Routes.IZIN) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                onOpenSettings = { navController.navigateGated(Routes.SETTINGS, pending) },
                onOpenReport = { navController.navigate(Routes.REPORT) },
                onOpenChildProfile = { navController.navigate(Routes.PROFIL_ANAK) },
                onOpenDailyStats = { navController.navigate(Routes.STATISTIK) },
                onTab = { navController.openTab(it) },
                // Poin #3: jeda hanya dari Dashboard ortu (sesi sudah terbuka =
                // lolos gerbang; bila terkunci → REQUEST_PIN ke KUNCI).
                onRequestPause = {
                    when (
                        ParentSession.pauseToggleDecision(
                            isRunning = DetectionForegroundService.isRunning.value,
                        )
                    ) {
                        PauseDecision.PAUSE_NOW -> pauseDialogVisible = true
                        PauseDecision.REQUEST_PIN -> navController.navigate(Routes.KUNCI)
                        PauseDecision.RESUME_NOW -> Unit // tidak berjalan — kartu jeda disembunyikan
                    }
                },
                onRequestResume = {
                    // Poin #3: lanjut dari jeda wajib PIN — buka KUNCI dulu.
                    ResumePinRequest.request()
                },
                pauseDialogVisible = pauseDialogVisible,
                onChoosePauseDuration = { duration ->
                    pauseDialogVisible = false
                    if (DetectionForegroundService.isRunning.value) {
                        pauseManager.pauseWithDuration(duration)
                    }
                },
                onPauseDialogDismiss = { pauseDialogVisible = false },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                // T6: kalibrasi ulang lewat gerbang PIN (sesi sudah terbuka = lolos langsung).
                onOpenCalibration = { navController.navigateGated(Routes.KALIBRASI, pending) },
                onOpenChildProfile = { navController.navigate(Routes.PROFIL_ANAK) },
                onOpenPermissions = { navController.navigate(Routes.IZIN) },
            )
        }
        composable(Routes.REPORT) {
            WeeklyReportScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.PRIVACY) {
            PrivacyScreen(
                onBack = { navController.popBackStack() },
                onDeleteData = { navController.navigateGated(Routes.DELETE_DATA, pending) },
            )
        }

        // ——— Layar desain FigCraft (17 frame) ———
        composable(Routes.BERANDA) {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            BerandaScreen(
                onStartPantau = {
                    val hasCamera =
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    if (!hasCamera) {
                        navController.navigate(Routes.IZIN)
                    } else {
                        scope.launch {
                            // Poin #3: anak tidak bisa membatalkan jeda — start
                            // dilewati bila masih jeda (layar Pantau tetap terbuka
                            // dengan status berhenti).
                            val paused =
                                runCatching {
                                    SettingsRepository(context).pauseState().isPaused
                                }.getOrDefault(false)
                            if (!paused) {
                                DetectionForegroundService.start(context)
                            }
                            navController.navigate(Routes.PANTAU_LIVE)
                        }
                    }
                },
                onTab = { navController.openTab(it) },
                onOpenDailyStats = { navController.navigate(Routes.STATISTIK) },
            )
        }
        composable(Routes.PANTAU_LIVE) {
            // Poin #3: layar anak tanpa kontrol jeda — status saja (tidak ada onPauseToggle).
            PantauLiveScreen(
                onTab = { navController.openTab(it) },
            )
        }
        composable(Routes.PERINGATAN) { AlarmBlocked() }
        composable(Routes.ISTIRAHAT) {
            BreakScreen(onDone = { navController.popBackStack() })
        }
        composable(Routes.STATISTIK) {
            DailyStatsScreen(
                onTab = { navController.openTab(it) },
            )
        }
        composable(Routes.HADIAH) {
            RewardsScreen(onTab = { navController.openTab(it) })
        }
        composable(Routes.PROFIL_ANAK) {
            ChildProfileScreen(
                onBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigateGated(Routes.SETTINGS, pending) },
            )
        }
        composable(Routes.IZIN) {
            PermissionWizardScreen(
                onNext = {
                    // T6: kalibrasi ulang (focal sudah tersimpan) wajib PIN; kalibrasi
                    // pertama saat setup lolos tanpa gerbang.
                    navController.navigateGated(Routes.KALIBRASI, pending) {
                        popUpTo(Routes.IZIN) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.KALIBRASI) {
            val context = LocalContext.current
            val viewModel: com.jagamata.app.ui.viewModel.CalibrationViewModel =
                androidx.lifecycle.viewmodel.compose.viewModel()
            val state by viewModel.uiState.collectAsState()

            LaunchedEffect(Unit) {
                val hasCamera =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                if (hasCamera && !DetectionForegroundService.isRunning.value) {
                    // Poin #3: kalibrasi tidak boleh menembus jeda tanpa PIN.
                    val paused =
                        runCatching { SettingsRepository(context).pauseState().isPaused }
                            .getOrDefault(false)
                    if (!paused) {
                        DetectionForegroundService.start(context)
                    }
                }
                // T6: kalibrasi TIDAK auto-start — tunggu CTA eksplisit di CalibrationScreen.
            }

            CalibrationScreen(
                faceHeightPx = state.faceHeightPx,
                distanceCm = state.distanceCm,
                progress = state.progress,
                isCalibrated = state.isCalibrated,
                focalReject = state.focalReject,
                onStart = { viewModel.startCalibration() },
                onRetry = { viewModel.retryCalibration() },
                onNext = {
                    if (!navController.popBackStack()) {
                        navController.navigate(Routes.BERANDA) {
                            popUpTo(Routes.KALIBRASI) { inclusive = true }
                        }
                    }
                },
                onBack = {
                    if (!navController.popBackStack()) {
                        navController.navigate(Routes.BERANDA) {
                            popUpTo(Routes.KALIBRASI) { inclusive = true }
                        }
                    }
                },
            )
        }
        composable(Routes.KUNCI) {
            val context = LocalContext.current
            val settingsRepo = remember { SettingsRepository(context) }
            val coroutineScope = rememberCoroutineScope()
            LockScreen(
                verifyPin = { pinInput, onResult ->
                    coroutineScope.launch {
                        val ok = settingsRepo.verifyParentPin(pinInput)
                        onResult(ok)
                    }
                },
                onUnlocked = {
                    // DEV-37: buka sesi, lalu lanjutkan ke tujuan yang tertunda bila ada.
                    ParentSession.unlocked = true
                    // T5/poin #3: jeda yang menunggu PIN → buka pilihan durasi
                    // (dieksekusi via onChoosePauseDuration, bukan langsung pause).
                    val shouldPause = ParentSession.consumePendingPause()
                    // Poin #3: resume menunggu PIN (notifikasi "Lanjutkan" / Dashboard).
                    val shouldResume = ResumePinRequest.consumePending()
                    val target = pending.value.also { pending.value = null }
                    if (target != null) {
                        navController.popBackStack()
                        navController.navigate(target)
                    } else if (!navController.popBackStack()) {
                        // KUNCI berada di root back stack (mis. start destination capture):
                        // tidak ada yang bisa di-pop — jatuhkan ke Beranda agar tidak macet.
                        navController.navigate(Routes.BERANDA) {
                            popUpTo(Routes.KUNCI) { inclusive = true }
                        }
                    }
                    // POINT 2: PIN tanpa tujuan ortu (mis. hanya "Lanjutkan" pemantauan)
                    // yang mendarat di layar anak → sesi dikunci lagi.
                    if (ParentGate.shouldLockAfterUnlock(target, navController.currentDestination?.route)) {
                        ParentSession.lock()
                    }
                    if (shouldPause && DetectionForegroundService.isRunning.value) {
                        pauseDialogVisible = true
                    }
                    if (shouldResume) {
                        pauseManager.resume()
                    }
                },
                onCancel = {
                    // T5: batal dari layar kunci membatalkan permintaan jeda tertunda.
                    ParentSession.cancelPendingPause()
                    ResumePinRequest.consumePending()
                    navController.popBackStack()
                },
                // T3: counter & lockout persisten — sama dengan dialog Ubah PIN (A11).
                loadLockout = { settingsRepo.pinLockoutState() },
                recordAttempt = { ok ->
                    if (ok) {
                        settingsRepo.resetPinAttempts()
                        PinLockoutState(0, 0L)
                    } else {
                        settingsRepo.registerFailedPinAttempt()
                    }
                },
            )
        }
        composable(Routes.DELETE_DATA) {
            val context = LocalContext.current
            val settingsRepo = remember { SettingsRepository(context) }
            var wiped by remember { mutableStateOf(false) }
            DeleteDataScreen(
                onDeleteAll = {
                    val db = AppDatabase.getInstance(context)
                    db.snapshotDao().deleteAll()
                    db.violationDao().deleteAll()
                    db.dailyDao().deleteAll()
                    db.dailyDao().deleteAppSettings()
                    settingsRepo.clearAll()
                    wiped = true
                },
                onDone = {
                    if (wiped) {
                        // T1: setelah "Hapus Semua Data" PIN ikut terhapus —
                        // wajib menjalankan onboarding lagi (buat PIN baru).
                        navController.navigate(Routes.ONBOARDING) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                    } else {
                        navController.popBackStack()
                    }
                },
            )
        }
        composable(Routes.OVERLAY_DITOLAK) { OverlayDenied() }
        composable(Routes.DEBUG_GALLERY) {
            DebugGallery(onOpen = { route -> navController.navigateGated(route, pending) })
        }
    }
}
