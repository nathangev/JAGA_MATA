package com.jagamata.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.jagamata.app.R
import com.jagamata.app.detection.RiskLevel
import com.jagamata.app.ui.child.AlarmBlocked
import com.jagamata.app.ui.child.WarningBanner
import com.jagamata.app.ui.theme.JagaMataTheme
import java.util.concurrent.atomic.AtomicReference

/**
 * Overlay peringatan berbasis Jetpack Compose (PRD §2.12, US-05, DEV-16, Blueprint §7.3).
 *
 * - BLOCKED: [AlarmBlocked] full-screen di atas aplikasi lain
 *   (`TYPE_APPLICATION_OVERLAY`) + haptic 200 ms.
 * - WARNING: [WarningBanner] non-blocking di bagian atas layar.
 * - OK     : hapus overlay.
 * Tanpa izin overlay -> fallback notifikasi (layar recovery [com.jagamata.app.ui.common.OverlayDenied]).
 */
class OverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var overlayOwner: OverlayWindowOwner? = null
    private var currentLevel: RiskLevel = RiskLevel.OK

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as? WindowManager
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
        applyLevel(level)
        return START_NOT_STICKY
    }

    private fun applyLevel(level: RiskLevel) {
        if (level == RiskLevel.OK) {
            currentLevel = RiskLevel.OK
            removeOverlay()
            return
        }
        if (level == currentLevel && overlayView != null) {
            return
        }
        currentLevel = level
        if (!canDrawOverlays()) {
            Log.w(TAG, "Izin overlay tidak ada — fallback notifikasi")
            NotificationHelper.throttledAlert(
                this,
                getString(R.string.notif_title, level.name),
                getString(R.string.overlay_denied_fallback),
            )
            return
        }
        showOverlay(level)
    }

    private fun canDrawOverlays(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)

    private fun showOverlay(level: RiskLevel) {
        removeOverlay()
        val owner = OverlayWindowOwner().apply { onCreate() }
        val composeView = buildComposeView(level, owner)
        val params = buildLayoutParams(level)
        if (level == RiskLevel.BLOCKED) {
            haptic(HAPTIC_DURATION_MS)
        }
        runCatching {
            windowManager?.addView(composeView, params)
            owner.onResume()
            overlayView = composeView
            overlayOwner = owner
        }.onFailure {
            owner.onDestroy()
            Log.e(TAG, "Gagal menampilkan overlay: ${it.message}")
        }
    }

    private fun buildComposeView(
        level: RiskLevel,
        owner: OverlayWindowOwner,
    ): ComposeView =
        ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                JagaMataTheme {
                    when (level) {
                        RiskLevel.BLOCKED ->
                            AlarmBlocked(
                                title = getString(R.string.alarm_title),
                                subtitle = getString(R.string.alarm_subtitle),
                                onConfirm = { removeOverlay() },
                            )
                        RiskLevel.WARNING ->
                            WarningBanner(
                                message = getString(R.string.per_status_pill),
                            )
                        RiskLevel.OK -> Unit
                    }
                }
            }
        }

    private fun buildLayoutParams(level: RiskLevel): WindowManager.LayoutParams {
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
        val height =
            if (level == RiskLevel.BLOCKED) {
                WindowManager.LayoutParams.MATCH_PARENT
            } else {
                WindowManager.LayoutParams.WRAP_CONTENT
            }
        val baseFlags =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val flags =
            if (level == RiskLevel.WARNING) {
                baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                baseFlags
            }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            height,
            type,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP }
    }

    private fun removeOverlay() {
        val view = overlayView
        val owner = overlayOwner
        overlayView = null
        overlayOwner = null
        if (view != null) {
            runCatching { view.disposeComposition() }
            runCatching { windowManager?.removeView(view) }
        }
        owner?.onDestroy()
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
            vibrator?.vibrate(
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE),
            )
        }
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }

    /** Lifecycle & SavedState owner khusus untuk [ComposeView] di WindowManager. */
    private class OverlayWindowOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun onCreate() {
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun onResume() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun onDestroy() {
            if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
            if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
        }
    }

    companion object {
        private const val TAG = "OverlayService"
        private const val EXTRA_LEVEL = "level"
        private const val HAPTIC_DURATION_MS = 200L

        private val lastLevel = AtomicReference(RiskLevel.OK)

        /** Dipanggil DetectionForegroundService setiap perubahan state. */
        fun requestLevel(
            context: Context,
            level: RiskLevel,
        ) {
            lastLevel.set(level)
            val intent =
                Intent(context, OverlayService::class.java).apply {
                    putExtra(EXTRA_LEVEL, level.name)
                }
            runCatching { context.startService(intent) }
                .onFailure { Log.w(TAG, "OverlayService tidak bisa dijalankan: ${it.message}") }
        }

        fun currentLevel(): RiskLevel = lastLevel.get()
    }
}
