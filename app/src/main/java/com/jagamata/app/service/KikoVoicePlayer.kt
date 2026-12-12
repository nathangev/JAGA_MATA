package com.jagamata.app.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.random.Random

/**
 * Pemutar klip pra-rekam Kiko (poin #6) — SoundPool + fallback TTS bawaan.
 *
 * - Memuat `res/raw/kiko_<event>_<n>` bila ada; jika tidak ada / gagal load,
 *   jatuh ke [TtsFallback] tanpa crash.
 * - Variasi dipilih acak tanpa mengulang indeks yang sama dua kali berturut
 *   ([KikoVoiceEvent.nextClipIndex]).
 * - Stream MEDIA ([kikoAudioAttributes]) → mengikuti volume media.
 * - Mode senyap/getar atau Jangan Ganggu (DND) aktif, atau volume media 0
 *   → diam ([shouldStaySilent]).
 * - Audio focus AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK; dilepas lagi setelah klip
 *   selesai supaya musik aplikasi lain tidak tertahan pelan.
 * - Pemanggil wajib memeriksa toggle suara + status jeda (lihat [KikoVoiceHelper]).
 *
 * Lifecycle: [initialize] saat service mulai, [release] saat berhenti.
 */
class KikoVoicePlayer(
    private val context: Context,
) {
    /** Abstraksi TTS agar logika player bisa diuji tanpa engine Android. */
    fun interface TtsFallback {
        fun speak(
            text: String,
            force: Boolean,
        )
    }

    private val appContext: Context = context.applicationContext
    private var soundPool: SoundPool? = null
    private val soundIds = mutableMapOf<String, Int>() // resource name → soundId
    private val lastIndices = mutableMapOf<KikoVoiceEvent, Int>()
    private var loaded = false
    private var released = false
    private var tts: TtsFallback? = null
    private val random: Random = Random.Default

    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var lastSpokenAtMs: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val releaseFocusRunnable = Runnable { abandonFocus() }

    fun setTtsFallback(fallback: TtsFallback?) {
        tts = fallback
    }

    /** Muat semua klip yang tersedia (async load SoundPool). Idempoten. */
    fun initialize() {
        if (released || loaded) return
        val attrs = kikoAudioAttributes()
        soundPool =
            SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(attrs)
                .build()
        audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Android 16 (SDK 36): AudioFocusRequest.build() melempar IllegalStateException
            // bila DELAY_OK / pause-on-duck dipasang tanpa OnAudioFocusChangeListener.
            // Klip Kiko pendek → delayed focus tidak diperlukan; listener no-op
            // tetap dipasang agar GAIN_TRANSIENT_MAY_DUCK valid di semua OEM.
            focusRequest =
                try {
                    AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener { /* no-op: klip pendek, tidak perlu reaksi */ }
                        .build()
                } catch (t: Throwable) {
                    Log.w(TAG, "AudioFocusRequest gagal dibuat: ${t.message}")
                    null
                }
        }
        preloadClips()
        loaded = true
    }

    private fun preloadClips() {
        val pool = soundPool ?: return
        for (event in KikoVoiceEvent.values()) {
            var n = 1
            while (n <= MAX_VARIATIONS) {
                val name = KikoVoiceEvent.resourceName(event, n)
                val resId = resolveRawResId(name)
                if (resId == 0) break
                val soundId = pool.load(appContext, resId, 1)
                if (soundId != 0) {
                    soundIds[name] = soundId
                }
                n++
            }
        }
        Log.i(TAG, "KikoVoicePlayer load ${soundIds.size} klip pra-rekam")
    }

    private fun resolveRawResId(name: String): Int = appContext.resources.getIdentifier(name, "raw", appContext.packageName)

    /**
     * Putar event. [force] = lewati throttle internal 1 dtk (mis. BREAK_START).
     * Mode senyap/DND/volume media 0 SELALU dihormati (juga saat [force]).
     * Tidak throw — bila klip tidak ada, gunakan TTS cadangan.
     */
    fun play(
        event: KikoVoiceEvent,
        force: Boolean = false,
    ): Boolean {
        if (released) return false
        if (!loaded) initialize()
        if (isSilencedBySystem()) return false
        if (!force && !shouldSpeak()) return false
        if (!acquireFocus()) return false
        if (tryPlayClip(event)) {
            scheduleFocusRelease(CLIP_FOCUS_HOLD_MS)
            return true
        }
        val spoke = tryTts(event, force)
        // TTS melepas focus lewat onSpeechDone(); timer ini hanya pengaman.
        scheduleFocusRelease(if (spoke) TTS_FOCUS_HOLD_MS else 0L)
        return spoke
    }

    /** Dipanggil [KikoVoiceHelper] saat utterance TTS selesai → lepas focus segera. */
    fun onSpeechDone() {
        mainHandler.removeCallbacks(releaseFocusRunnable)
        mainHandler.post(releaseFocusRunnable)
    }

    private fun shouldSpeak(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastSpokenAtMs != 0L && now - lastSpokenAtMs < MIN_INTERVAL_MS) return false
        lastSpokenAtMs = now
        return true
    }

    /** Mode senyap/getar, DND aktif, atau volume media 0 → Kiko diam. */
    fun isSilencedBySystem(): Boolean {
        val am = audioManager ?: return false
        return runCatching {
            val nm = appContext.getSystemService(NotificationManager::class.java)
            val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            shouldStaySilent(am.ringerMode, filter, am.getStreamVolume(AudioManager.STREAM_MUSIC))
        }.getOrDefault(false)
    }

    private fun tryPlayClip(event: KikoVoiceEvent): Boolean {
        val pool = soundPool ?: return false
        val available =
            (1..MAX_VARIATIONS)
                .map { n -> KikoVoiceEvent.resourceName(event, n) }
                .filter { soundIds.containsKey(it) }
        if (available.isEmpty()) return false

        val lastIndex = lastIndices[event] ?: -1
        val count = available.size
        val idx = KikoVoiceEvent.nextClipIndex(lastIndex, count, random)
        lastIndices[event] = idx
        val name = available[idx]
        val soundId = soundIds[name] ?: return false
        return try {
            val stream = pool.play(soundId, 1f, 1f, 1, 0, 1f)
            stream != 0
        } catch (e: Exception) {
            Log.w(TAG, "Gagal play klip $name: ${e.message}")
            false
        }
    }

    private fun tryTts(
        event: KikoVoiceEvent,
        force: Boolean,
    ): Boolean {
        val fallback = tts ?: return false
        return try {
            fallback.speak(appContext.getString(KikoVoiceEvent.fallbackSpeakTextRes(event)), force)
            true
        } catch (e: Exception) {
            Log.w(TAG, "TTS fallback gagal: ${e.message}")
            false
        }
    }

    /** Minta focus duck; `false` bila ditolak sistem (mis. sedang telepon) → jangan bunyi. */
    private fun acquireFocus(): Boolean {
        val am = audioManager ?: return true
        val result =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: return true
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
                )
            }
        return result != AudioManager.AUDIOFOCUS_REQUEST_FAILED
    }

    private fun scheduleFocusRelease(delayMs: Long) {
        mainHandler.removeCallbacks(releaseFocusRunnable)
        mainHandler.postDelayed(releaseFocusRunnable, delayMs)
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(null)
        }
    }

    fun stop() {
        soundPool?.autoPause()
        mainHandler.removeCallbacks(releaseFocusRunnable)
        abandonFocus()
    }

    /** Lepas SoundPool & focus — panggil saat service berhenti (anti-leak). */
    fun release() {
        if (released) return
        released = true
        mainHandler.removeCallbacks(releaseFocusRunnable)
        soundPool?.release()
        soundPool = null
        soundIds.clear()
        lastIndices.clear()
        abandonFocus()
        loaded = false
    }

    /** Jumlah klip yang berhasil dimuat (diagnostic). */
    fun loadedClipCount(): Int = soundIds.size

    companion object {
        private const val TAG = "KikoVoicePlayer"
        private const val MAX_VARIATIONS = 3
        private const val MIN_INTERVAL_MS = 1_000L

        /** Klip ≤ 4 dtk (tools/generate_kiko_voice.py) + jeda kecil sebelum focus dilepas. */
        private const val CLIP_FOCUS_HOLD_MS = 4_500L

        /** Pengaman bila callback selesai TTS tidak pernah datang. */
        private const val TTS_FOCUS_HOLD_MS = 8_000L

        /**
         * Atribut audio Kiko: stream MEDIA (ikut volume media, poin #6),
         * konten ucapan. Dipakai SoundPool, AudioFocusRequest, dan TTS cadangan.
         */
        fun kikoAudioAttributes(): AudioAttributes =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

        /**
         * Murni (unit test): Kiko diam bila HP mode senyap/getar
         * ([AudioManager.RINGER_MODE_NORMAL] tidak aktif), Jangan Ganggu aktif
         * (filter interupsi selain ALL/UNKNOWN), atau volume media 0.
         */
        fun shouldStaySilent(
            ringerMode: Int,
            interruptionFilter: Int,
            mediaVolume: Int,
        ): Boolean {
            val silentOrVibrate = ringerMode != AudioManager.RINGER_MODE_NORMAL
            val dndActive =
                interruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                    interruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            val muted = mediaVolume <= 0
            return silentOrVibrate || dndActive || muted
        }

        /**
         * Murni (unit test): pilih suara TTS cadangan yang paling mendekati Kiko
         * — bahasa Indonesia, sudah terpasang, utamakan offline, utamakan suara
         * berpenanda perempuan ("female" di nama/fitur), lalu kualitas tertinggi.
         * `null` = tidak ada suara id-ID → biarkan suara default engine.
         */
        fun pickFallbackVoiceName(candidates: List<TtsVoiceCandidate>): String? {
            val order =
                compareByDescending<TtsVoiceCandidate> { !it.needsNetwork }
                    .thenByDescending { it.looksFemale() }
                    .thenByDescending { it.quality }
            val usable = candidates.filter { it.isIndonesian && it.installed }
            return usable.sortedWith(order).firstOrNull()?.name
        }

        /** Nama resource (unit test tanpa Android). */
        fun resourceName(
            event: KikoVoiceEvent,
            variation1Based: Int,
        ): String = KikoVoiceEvent.resourceName(event, variation1Based)

        /** Mode pemutaran dari resource id (murni, unit test). */
        fun playbackMode(resourceId: Int): PlaybackMode = KikoVoiceEvent.playbackMode(resourceId)

        /**
         * Indeks variasi tanpa repeat dua kali berturut (murni, unit test).
         * Alias [KikoVoiceEvent.nextClipIndex].
         */
        fun nextClipIndex(
            lastIndex: Int,
            count: Int,
            random: Random = Random.Default,
        ): Int = KikoVoiceEvent.nextClipIndex(lastIndex, count, random)
    }
}

/** Ringkasan `android.speech.tts.Voice` untuk [KikoVoicePlayer.pickFallbackVoiceName] (murni). */
data class TtsVoiceCandidate(
    val name: String,
    val isIndonesian: Boolean,
    val installed: Boolean,
    val needsNetwork: Boolean,
    val quality: Int,
    val features: Set<String> = emptySet(),
) {
    fun looksFemale(): Boolean =
        name.contains("female", ignoreCase = true) ||
            features.any { it.contains("female", ignoreCase = true) }
}
