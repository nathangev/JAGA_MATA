package com.jagamata.app

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import com.jagamata.app.data.TimeIntegrity
import com.jagamata.app.data.TrustedTimeProvider
import com.jagamata.app.data.entity.ViolationLog
import com.jagamata.app.service.DailyRollupWorker
import com.jagamata.app.service.NotificationHelper
import com.jagamata.app.service.TimeSyncWorker
import com.jagamata.app.ui.navigation.ParentSession
import com.jagamata.app.ui.viewModel.DetectionServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class JagaMataApp : Application() {
    /** Scope aplikasi untuk sync jam & pencatatan pelanggaran (poin #10). */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var trustedTime: TrustedTimeProvider

    /**
     * Poin #10: reaksi perubahan jam/zona — deteksi manipulasi + evaluasi
     * ulang integritas. Context-registered (aman selama proses hidup; tidak
     * perlu unregister — ikut mati bersama proses Application).
     */
    private val timeChangeReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (intent.action) {
                    Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                        // Cek segera (chip/lock kilat), lalu sync ulang NTP (poin #10).
                        checkTimeIntegrity()
                        appScope.launch {
                            runCatching {
                                trustedTime.ensureAnchorLoaded()
                                trustedTime.syncIfOnline()
                                checkTimeIntegrity()
                            }.onFailure { Log.w("JagaMataApp", "Sync setelah perubahan jam gagal: ${it.message}") }
                        }
                    }
                }
            }
        }

    override fun onCreate() {
        super.onCreate()
        // Tangkap stacktrace force-close ke file (HyperOS tidak selalu menampilkan detail).
        CrashLog.install(this)
        NotificationHelper.ensureChannel(this)
        DetectionServiceLocator.init(this)

        // Poin #10: provider waktu tepercaya + muat anchor + sync awal bila online.
        trustedTime = TrustedTimeProvider.init(this) { DetectionServiceLocator.database(this@JagaMataApp) }
        appScope.launch {
            // runCatching: DataStore/NTP gagal di unit test atau offline tidak boleh crash app.
            runCatching {
                trustedTime.ensureAnchorLoaded()
                trustedTime.syncIfOnline()
                checkTimeIntegrity()
            }.onFailure { Log.w("JagaMataApp", "Sync awal jam gagal: ${it.message}") }
        }
        try {
            ContextCompat.registerReceiver(
                this,
                timeChangeReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        } catch (t: Throwable) {
            Log.w("JagaMataApp", "Receiver perubahan jam tidak terdaftar: ${t.message}")
        }

        // Poin #1: lacak apakah aplikasi sedang di depan — OverlayService menampilkan
        // banner in-app (Compose) saat true, system overlay hanya saat false
        // (anak berada di aplikasi lain / layar lain).
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityResumed(activity: Activity) {
                    appInForeground = true
                }

                override fun onActivityPaused(activity: Activity) {
                    appInForeground = false
                }

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
        // WorkManager belum ter-init di unit test (Robolectric) — guard agar jangan crash.
        try {
            if (WorkManager.isInitialized()) {
                DailyRollupWorker.schedule(this)
                // Poin #10: sync jam ringan periodik 1x/jam (pilihan termudah yang aman).
                TimeSyncWorker.schedule(this)
            }
        } catch (t: Throwable) {
            Log.w("JagaMataApp", "Worker tidak terjadwalkan: ${t.message}")
        }
    }

    /**
     * Poin #10: bila selisih jam sistem vs tepercaya > 5 menit →
     * (a) catat `ViolationLog` TIME_TAMPER, (b) kunci sesi orang tua,
     * (c) nyalakan state [TimeIntegrity] untuk chip Dashboard.
     * `AUTO_TIME` ikut dicatat sebagai konteks (nyala-matinya auto-sync jam).
     */
    private fun checkTimeIntegrity() {
        val wasTampered = TimeIntegrity.tampered.value
        val tampered = trustedTime.evaluateIntegrity()
        if (!tampered) return
        val autoTime =
            Settings.Global.getInt(contentResolver, Settings.Global.AUTO_TIME, 0) == 1
        Log.w("JagaMataApp", "Manipulasi jam terdeteksi (AUTO_TIME=$autoTime)")
        if (!wasTampered) {
            ParentSession.lock()
            val trustedNow = trustedTime.now()
            appScope.launch {
                runCatching {
                    DetectionServiceLocator.database(this@JagaMataApp).violationDao().insert(
                        ViolationLog(
                            timestampMs = trustedNow,
                            type = TYPE_TIME_TAMPER,
                            distanceCm = null,
                            lux = null,
                            pitchDeg = null,
                        ),
                    )
                }
            }
        }
    }

    companion object {
        /**
         * True bila ada activity JagaMata yang sedang resumed (poin #1).
         * Dibaca OverlayService untuk memilih banner in-app vs system overlay.
         */
        @Volatile
        var appInForeground: Boolean = false

        /** Tipe pelanggaran jam (poin #10) — kolom `type` pada `violation_logs`. */
        const val TYPE_TIME_TAMPER = "TIME_TAMPER"
    }
}
