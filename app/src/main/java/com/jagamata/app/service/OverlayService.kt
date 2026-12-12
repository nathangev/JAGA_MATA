package com.jagamata.app.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat
import com.jagamata.app.JagaMataApp
import com.jagamata.app.R
import com.jagamata.app.detection.RiskLevel
import com.jagamata.app.detection.RiskReason
import com.jagamata.app.detection.warningTextRes
import com.jagamata.app.ui.components.kikoExpressionFor
import com.jagamata.app.ui.theme.withAppThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * Overlay peringatan (PRD §2.12, US-05, DEV-16).
 *
 * - BLOCKED: Layar penuh peringatan + haptic 200 ms + tombol "Tutup" + auto-dismiss 5 detik.
 *   Aturan sendiri (re-show [BLOCKED_RESHOW_MS], regresi K1) — TIDAK lewat [AlertScheduler].
 * - WARNING: tampil maksimal 1x per [AlertScheduler.ALERT_INTERVAL_MS] selama
 *   [AlertScheduler.BANNER_DISPLAY_MS] — satu-satunya jadwal (banner + suara +
 *   notifikasi fallback). Saat aplikasi di depan (poin #1): TIDAK memakai system
 *   overlay — state [bannerState] dikoleksi MainActivity dan ditampilkan sebagai
 *   banner in-app yang mendorong konten ke bawah. Saat anak di aplikasi lain:
 *   overlay atas 56dp di BAWAH status bar (offset window insets), teks sesuai
 *   penyebab [RiskReason]. Tanpa izin overlay → notifikasi status bar (fallback).
 * - OK: overlay ditutup, banner in-app disembunyikan, NOTIF_ID_ALERT dibatalkan.
 * - Jeda pemantauan (poin #3): tidak ada banner/notifikasi/suara.
 */
class OverlayService : android.app.Service() {
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var currentLevel: RiskLevel = RiskLevel.OK
    private val mainHandler = Handler(Looper.getMainLooper())
    private var autoDismissRunnable: Runnable? = null

    /** Poin #1: banner in-app sedang dalam jendela tampil 5 detik. */
    private var inAppBannerVisible = false

    /** Runnable sembunyi banner in-app setelah [AlertScheduler.BANNER_DISPLAY_MS]. */
    private var inAppHideRunnable: Runnable? = null

    override fun onBind(intent: Intent?): android.os.IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
        // Init suara tidak boleh membunuh service (Android 16: AudioFocusRequest
        // tanpa listener → IllegalStateException → force-close saat buka app).
        runCatching { KikoVoiceHelper.initialize(this) }
            .onFailure { Log.w("OverlayService", "KikoVoice init gagal: ${it.message}") }
        // Poin #6: satu WARNING = banner + suara Kiko bersamaan (hook sudah
        // digate AlertScheduler di requestLevel → maks 1x/menit).
        warningAlertHook = { ctx, reason -> KikoVoiceHelper.playWarning(ctx, reason) }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val level =
            runCatching {
                RiskLevel.valueOf(intent?.getStringExtra(EXTRA_LEVEL) ?: RiskLevel.OK.name)
            }.getOrDefault(RiskLevel.OK)
        val reason =
            intent?.getStringExtra(EXTRA_REASON)
                ?.let { name -> runCatching { RiskReason.valueOf(name) }.getOrNull() }
        applyLevel(level, reason)
        return START_NOT_STICKY
    }

    private fun applyLevel(
        level: RiskLevel,
        reason: RiskReason?,
    ) {
        if (level == RiskLevel.OK) {
            val prevLevel = currentLevel
            currentLevel = RiskLevel.OK
            removeOverlay()
            hideInAppBanner()
            // Poin #1: semua penyebab aman (lewat hysteresis) → notifikasi alert ikut hilang.
            runCatching { NotificationManagerCompat.from(this).cancel(NotificationHelper.NOTIF_ID_ALERT) }
            // Poin #6: kembali aman → BACK_TO_SAFE — hanya bila pemantauan masih
            // berjalan (OK dari onDestroy saat stop/jeda tidak boleh bersuara dan
            // tidak boleh menghidupkan lagi TTS yang baru saja di-shutdown).
            val wasAlerting = prevLevel == RiskLevel.BLOCKED || prevLevel == RiskLevel.WARNING
            if (wasAlerting && DetectionForegroundService.isRunning.value) {
                KikoVoiceHelper.speakSafe(this)
            }
            return
        }

        // Jangan re-inflate jika level yang ditampilkan sama persis
        // (in-app: selama banner 5 detik masih tampil, jangan restart jendelanya).
        if (currentLevel == level && (overlayView != null || inAppBannerVisible)) {
            return
        }

        val now = SystemClock.elapsedRealtime()
        // Cooldown hanya berlaku setelah dismiss MANUAL (tombol tutup). Auto-dismiss tidak
        // boleh mengarminginya, dan level BLOCKED tidak pernah ditekan — keselamatan anak.
        if (level != RiskLevel.BLOCKED && now < userDismissedUntilMs) {
            // Sedang dalam masa jeda setelah pengguna menekan tutup (cooldown)
            return
        }

        // Poin #7 + #6: satu "peringatan" = banner 5 dtk + suara Kiko bersamaan.
        // Hook digate oleh AlertScheduler di requestLevel (1x/menit).
        if (level == RiskLevel.WARNING) {
            warningAlertHook?.invoke(this, reason)
        }

        // Poin #1: aplikasi di depan → banner in-app Compose (mendorong konten),
        // BUKAN system overlay yang menutupi judul halaman.
        if (level == RiskLevel.WARNING && JagaMataApp.appInForeground) {
            currentLevel = level
            showInAppBanner(reason)
            return
        }

        if (!canDrawOverlays()) {
            Log.w(TAG, "Izin overlay tidak ada — fallback notifikasi")
            currentLevel = level
            if (level == RiskLevel.WARNING) {
                // Poin #7: slot sudah diputuskan AlertScheduler di requestLevel
                // (1x/menit) → kirim langsung, tanpa jendela throttle kedua.
                NotificationHelper.postAlert(this, getString(R.string.alert_x_warning_notif_title), warningText(reason))
            } else {
                // BLOCKED: aturan sendiri (throttle crucial, jendela yang sama).
                NotificationHelper.throttledAlert(
                    this,
                    getString(R.string.alert_x_blocked_notif_title),
                    getString(R.string.alert_x_blocked_notif_body),
                    isCrucial = true,
                )
            }
            return
        }

        currentLevel = level
        showOverlay(level, reason)
    }

    private fun canDrawOverlays(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)

    /** Tinggi status bar (+cutout) dalam px — window insets di API 30+, dimen sistem di bawahnya. */
    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun statusBarHeightPx(): Int {
        val wm = windowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val insets =
                wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
                )
            return insets.top
        }
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else 0
    }

    /** Teks banner WARNING sesuai penyebab (poin #1); DISTANCE/null → teks jarak + ambang aktif. */
    private fun warningText(reason: RiskReason?): String =
        getString(warningTextRes(reason), DetectionForegroundService.activeThresholds.closeEnterCm.toInt())

    /** Banner in-app (poin #1): update state + sembunyi otomatis setelah 5 detik. */
    private fun showInAppBanner(reason: RiskReason?) {
        removeOverlay()
        _bannerState.value = RiskBannerState(reason = reason, visible = true)
        inAppBannerVisible = true
        inAppHideRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable =
            Runnable {
                inAppBannerVisible = false
                _bannerState.value = _bannerState.value?.copy(visible = false)
            }
        inAppHideRunnable = runnable
        mainHandler.postDelayed(runnable, AlertScheduler.BANNER_DISPLAY_MS)
    }

    /** Sembunyikan banner in-app segera (state OK / service hancur). */
    private fun hideInAppBanner() {
        inAppHideRunnable?.let { mainHandler.removeCallbacks(it) }
        inAppHideRunnable = null
        inAppBannerVisible = false
        _bannerState.value = null
    }

    private fun showOverlay(
        level: RiskLevel,
        reason: RiskReason?,
    ) {
        removeOverlay()

        val wm = windowManager ?: return
        // Poin #5: values-night overlay ikut setelan tema aplikasi, bukan hanya sistem.
        val inflater = android.view.LayoutInflater.from(withAppThemeMode())
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

        val density = resources.displayMetrics.density

        val (view, params) =
            when (level) {
                RiskLevel.WARNING -> {
                    val v = inflater.inflate(R.layout.overlay_warning, null, false)
                    // Poin #1: teks banner dari penyebab risiko (RiskReason) +
                    // ambang jarak aktif — bukan hardcoded "30 cm" di layout.
                    val warningTitle = v.findViewById<TextView>(R.id.warning_title)
                    warningTitle?.text = warningText(reason)
                    val p =
                        WindowManager.LayoutParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            (56 * density).toInt(),
                            type,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                            PixelFormat.TRANSLUCENT,
                        ).apply {
                            gravity = Gravity.TOP
                            // Poin #1: offset setinggi status bar — banner tidak
                            // menutupi status bar / tidak terpotong cutout kamera.
                            y = statusBarHeightPx()
                        }
                    v to p
                }
                RiskLevel.BLOCKED -> {
                    val v = inflater.inflate(R.layout.overlay_alert, null, false)
                    val title = v.findViewById<TextView>(R.id.overlay_title)
                    val subtitle = v.findViewById<TextView>(R.id.overlay_subtitle)
                    val btnDismiss = v.findViewById<Button>(R.id.btn_dismiss_overlay)

                    title?.text = getString(R.string.alarm_title)
                    subtitle?.text = getString(R.string.alarm_subtitle)
                    // Poin #8: ekspresi Kiko dari pemetaan jarak yang sama dengan Pantau
                    // (zona MERAH → Kiko memegang penggaris).
                    val kiko = v.findViewById<ImageView>(R.id.overlay_kiko)
                    val expression =
                        kikoExpressionFor(
                            DetectionForegroundService.latest.value?.distanceCm,
                            DetectionForegroundService.activeThresholds.closeEnterCm,
                        )
                    kiko?.setImageResource(expression.res)

                    // Tombol tutup eksplisit agar HP TIDAK PERNAH terkunci
                    val dismissAction =
                        View.OnClickListener {
                            userDismissedUntilMs = SystemClock.elapsedRealtime() + DISMISS_COOLDOWN_MS
                            onManualDismiss()
                            removeOverlay()
                        }
                    btnDismiss?.setOnClickListener(dismissAction)
                    // Tap di area kosong TIDAK menutup overlay (audit K1) — hanya tombol.

                    haptic(200)
                    KikoVoiceHelper.speakWarningClose(this)

                    val p =
                        WindowManager.LayoutParams(
                            WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.MATCH_PARENT,
                            type,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                            PixelFormat.TRANSLUCENT,
                        ).apply { gravity = Gravity.CENTER }
                    v to p
                }
                RiskLevel.OK -> return
            }

        runCatching {
            wm.addView(view, params)
            overlayView = view
            onOverlayVisibilityChanged(true)

            // Auto-dismiss safety timer: maksimal 5 detik agar tidak pernah menutupi HP secara permanen
            autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
            val runnable =
                Runnable {
                    // Auto-dismiss keselamatan TIDAK memicu cooldown — hanya dismiss
                    // manual yang boleh menahan level berikutnya.
                    removeOverlay()
                }
            autoDismissRunnable = runnable
            // WARNING: lama tampil dari AlertScheduler (poin #7); BLOCKED: aturan sendiri.
            val displayMs = if (level == RiskLevel.WARNING) AlertScheduler.BANNER_DISPLAY_MS else BLOCKED_AUTO_DISMISS_MS
            mainHandler.postDelayed(runnable, displayMs)
        }.onFailure { Log.e(TAG, "Gagal menampilkan overlay: ${it.message}") }
    }

    private fun removeOverlay() {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        autoDismissRunnable = null
        val view = overlayView ?: return
        runCatching { windowManager?.removeView(view) }
        overlayView = null
        onOverlayVisibilityChanged(false)
    }

    private fun haptic(durationMs: Long) {
        runCatching {
            val vibrator =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val manager = getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    manager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(VIBRATOR_SERVICE) as? Vibrator
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(durationMs)
            }
        }
    }

    override fun onDestroy() {
        removeOverlay()
        hideInAppBanner()
        // Cabut hook agar tidak menunjuk context service yang sudah mati.
        // Shutdown penuh (SoundPool/TTS) dilakukan DetectionForegroundService.onDestroy.
        warningAlertHook = null
        super.onDestroy()
    }

    /** State banner in-app (poin #1): `visible=false` setelah jendela 5 dtk; null saat OK. */
    data class RiskBannerState(
        val reason: RiskReason?,
        val visible: Boolean,
    )

    companion object {
        private const val TAG = "OverlayService"
        private const val EXTRA_LEVEL = "level"
        private const val EXTRA_REASON = "reason"

        /** Auto-dismiss keselamatan sheet BLOCKED (aturan BLOCKED sendiri, bukan jadwal WARNING). */
        private const val BLOCKED_AUTO_DISMISS_MS = 5_000L
        private const val DISMISS_COOLDOWN_MS = 8_000L

        /**
         * Interval kirim ulang intent BLOCKED saat sheet sudah tidak tampil tapi
         * level sama (regresi K1). KHUSUS BLOCKED — WARNING hanya memakai
         * [alertScheduler] (poin #7: konstanta jadwal di [AlertScheduler]).
         */
        private const val BLOCKED_RESHOW_MS = 4_000L

        /** Jeda singkat setelah tombol tutup ditekan sebelum overlay boleh tampil lagi. */
        private const val DISMISS_QUIET_MS = 3_000L

        @Volatile
        private var userDismissedUntilMs = 0L

        @Volatile
        private var overlayShowing = false

        @Volatile
        private var lastLevelSendAtMs = 0L

        @Volatile
        private var dismissQuietUntilMs = 0L

        private val lastLevel = AtomicReference(RiskLevel.OK)

        /**
         * Scheduler peringatan WARNING global (poin #7) — clock elapsedRealtime.
         * Satu keputusan konsumsi per tampilan: dipakai requestLevel (overlay/
         * banner in-app) dan menjadi acuan jendela notifikasi fallback.
         */
        private val alertScheduler = AlertScheduler { android.os.SystemClock.elapsedRealtime() }

        private val _bannerState = MutableStateFlow<RiskBannerState?>(null)

        /**
         * State banner in-app (poin #1) — dikoleksi MainActivity: non-null dan
         * `visible=true` saat banner tampil, `visible=false` setelah 5 detik,
         * `null` saat state kembali OK.
         */
        val bannerState: StateFlow<RiskBannerState?> = _bannerState

        /**
         * Hook suara Kiko untuk satu "peringatan" WARNING (poin #6).
         * Diisi OverlayService.onCreate → [KikoVoiceHelper.playWarning].
         * Signature: (context, riskReason) — reason memilih event suara.
         */
        @Volatile
        var warningAlertHook: ((Context, RiskReason?) -> Unit)? = null

        /** Dipanggil DetectionForegroundService setiap perubahan state. */
        fun requestLevel(
            context: Context,
            level: RiskLevel,
            reason: RiskReason? = null,
        ) {
            val prev = lastLevel.getAndSet(level)
            val nowMs = SystemClock.elapsedRealtime()
            // Poin #3: selama jeda tidak ada banner/notifikasi/suara (OK tetap
            // diteruskan supaya banner yang masih tampil langsung ditutup).
            val paused = DetectionForegroundService.pausedSinceEpochMs.value > 0L
            if (paused && level != RiskLevel.OK) return

            if (level == RiskLevel.WARNING) {
                if (!shouldClaimWarningSlot(reason, nowMs, dismissQuietUntilMs, userDismissedUntilMs)) return
                // Poin #7: WARNING hanya tampil saat AlertScheduler mengizinkan
                // (pertama kali → tampil; re-show setelah 60 dtk).
                if (!alertScheduler.shouldShowBanner()) return
                sendIntent(context, level, reason)
                return
            }

            // BLOCKED (aturan sendiri, regresi K1) & OK: gerbang lama dipertahankan.
            if (!shouldResendIntent(prev, level, overlayShowing, nowMs, lastLevelSendAtMs, dismissQuietUntilMs)) {
                return
            }
            sendIntent(context, level, reason)
        }

        /**
         * Murni (unit test): boleh mengklaim slot [alertScheduler] untuk WARNING?
         * - [reason] null = semua penyebab sudah aman tetapi state masih menunggu
         *   hysteresis (mis. 41 cm zona hijau) → tidak ada banner baru (poin #1).
         * - Masih dalam jeda/cooldown setelah tombol tutup → jangan buang slot
         *   (applyLevel akan menolak, lalu banner terlewat 1 menit penuh).
         */
        internal fun shouldClaimWarningSlot(
            reason: RiskReason?,
            nowMs: Long,
            quietUntilMs: Long,
            dismissedUntilMs: Long,
        ): Boolean = reason != null && nowMs >= quietUntilMs && nowMs >= dismissedUntilMs

        private fun sendIntent(
            context: Context,
            level: RiskLevel,
            reason: RiskReason?,
        ) {
            lastLevelSendAtMs = android.os.SystemClock.elapsedRealtime()
            val intent =
                Intent(context, OverlayService::class.java).apply {
                    putExtra(EXTRA_LEVEL, level.name)
                    if (reason != null) putExtra(EXTRA_REASON, reason.name)
                }
            runCatching { context.startService(intent) }
                .onFailure { Log.w(TAG, "OverlayService tidak bisa dijalankan: ${it.message}") }
        }

        /**
         * Keputusan pengiriman intent (murni, untuk unit test — regresi K1):
         * level berubah SELALU dikirim; level sama hanya dikirim ulang untuk
         * WARNING/BLOCKED saat overlay tidak tampil + lewat interval re-show + lewat
         * jeda setelah dismiss manual.
         *
         * Catatan poin #7: WARNING di produksi TIDAK lagi melewati fungsi ini —
         * `requestLevel` menggate-nya dengan [alertScheduler] (60 dtk). Fungsi
         * ini dipertahankan utuh untuk regresi K1 (BLOCKED).
         */
        internal fun shouldResendIntent(
            prev: RiskLevel,
            level: RiskLevel,
            overlayShowing: Boolean,
            nowMs: Long,
            lastSendAtMs: Long,
            quietUntilMs: Long,
        ): Boolean {
            if (prev != level) return true
            return level == RiskLevel.BLOCKED &&
                !overlayShowing &&
                nowMs - lastSendAtMs >= BLOCKED_RESHOW_MS &&
                nowMs >= quietUntilMs
        }

        fun currentLevel(): RiskLevel = lastLevel.get()

        internal fun onOverlayVisibilityChanged(showing: Boolean) {
            overlayShowing = showing
        }

        internal fun onManualDismiss() {
            dismissQuietUntilMs = android.os.SystemClock.elapsedRealtime() + DISMISS_QUIET_MS
        }
    }
}
