package com.jagamata.app.ui.child

import com.jagamata.app.R
import com.jagamata.app.ui.components.KikoExpression
import kotlin.random.Random

/** Interval rotasi otomatis mood Kiko di Beranda (#11): 6–8 detik. */
const val KIKO_ROTATION_MIN_MS = 6_000L
const val KIKO_ROTATION_MAX_MS = 8_000L

/** Jeda acak berikutnya dalam rentang [KIKO_ROTATION_MIN_MS]..[KIKO_ROTATION_MAX_MS] (inklusif). */
fun nextRotationDelayMs(random: Random): Long = random.nextLong(KIKO_ROTATION_MIN_MS, KIKO_ROTATION_MAX_MS + 1)

/**
 * Setelan sistem "Hapus animasi" (Aksesibilitas / Opsi pengembang) membuat
 * `ANIMATOR_DURATION_SCALE` = 0 → mood tetap berganti, tanpa animasi gerak.
 */
fun motionEnabledFor(animatorDurationScale: Float): Boolean = animatorDurationScale > 0f

/** Malam (≥ 21:00 s.d. 04:59) — NGANTUK lebih sering & kalimat "sudah malam". */
fun isNightHour(hour: Int): Boolean = hour >= NIGHT_START_HOUR || hour < MORNING_START_HOUR

/** Pagi (05:00–10:59) — SENANG lebih sering. */
fun isMorningHour(hour: Int): Boolean = hour in MORNING_START_HOUR until NOON_START_HOUR

private const val MORNING_START_HOUR = 5
private const val NOON_START_HOUR = 11
private const val NIGHT_START_HOUR = 21

/** Durasi crossfade ekspresi/gelembung saat mood berganti (ms). */
const val CROSSFADE_MS = 350

/**
 * Status rata-rata jarak hari ini untuk pemilihan mood Kiko (#11).
 * Dipetakan dari [StatStatus] di Beranda tanpa dependensi Compose.
 */
enum class AvgStatus {
    SAFE,
    WARNING,
    DANGER,
    NONE,
}

/**
 * Konteks kontekstual pemilihan mood — data nyata dari Beranda yang sudah ada.
 * Murni (tanpa Android) supaya [moodWeights]/[pickMood] bisa diuji di JVM.
 */
data class MoodContext(
    /** Jam lokal 0–23 dari [com.jagamata.app.data.AppClock]. */
    val hour: Int,
    val avgStatus: AvgStatus,
    /** Waktu main mendekati batas harian (mis. ≥80% limit). */
    val playTimeNearLimit: Boolean,
    /** Streak hari aktif sedang berjalan / naik. */
    val streakUp: Boolean,
)

/**
 * Pasangan ekspresi + daftar kalimat + bobot dasar kemunculan (#11).
 *
 * Kalimat disimpan sebagai referensi string resource individual di
 * `strings_screen02_06.xml` / `strings_ui_extra.xml` (≥2 per mood) agar unit
 * test JVM murni bisa menghitung jumlahnya tanpa Android Resources.
 *
 * Format argumen saat resolve:
 * - [KikoExpression.SENANG_KACAMATA] → `%1$d` = ambang jarak aktif (cm)
 * - [KikoExpression.BANGGA] pada kalimat streak → `%1$d` = streak hari
 * - [KikoExpression.SENANG] → indeks 0–3 = pagi/siang/sore/malam
 */
enum class KikoMood(
    val expression: KikoExpression,
    val sentenceResIds: List<Int>,
    val baseWeight: Int,
) {
    NETRAL(
        expression = KikoExpression.NETRAL,
        sentenceResIds = listOf(R.string.s02_kiko_netral_0, R.string.s02_kiko_netral_1),
        baseWeight = Weight.NETRAL,
    ),
    SENANG(
        expression = KikoExpression.SENANG,
        sentenceResIds =
            listOf(
                R.string.s02_kiko_senang_0,
                R.string.s02_kiko_senang_1,
                R.string.s02_kiko_senang_2,
                R.string.s02_kiko_senang_3,
            ),
        baseWeight = Weight.SENANG,
    ),
    FOKUS(
        expression = KikoExpression.FOKUS,
        sentenceResIds = listOf(R.string.s02_kiko_fokus_0, R.string.s02_kiko_fokus_1),
        baseWeight = Weight.FOKUS,
    ),
    KAGET(
        expression = KikoExpression.KAGET,
        sentenceResIds = listOf(R.string.s02_kiko_kaget_0, R.string.s02_kiko_kaget_1),
        baseWeight = Weight.KAGET,
    ),
    BANGGA(
        expression = KikoExpression.BANGGA,
        sentenceResIds =
            listOf(
                R.string.s02_kiko_bangga_0,
                R.string.s02_kiko_bangga_1,
                R.string.s02_kiko_bangga_2,
            ),
        baseWeight = Weight.BANGGA,
    ),
    NGANTUK(
        expression = KikoExpression.NGANTUK,
        sentenceResIds =
            listOf(
                R.string.s02_kiko_ngantuk_0,
                R.string.s02_kiko_ngantuk_1,
                R.string.ux_kiko_ngantuk_2020,
            ),
        baseWeight = Weight.NGANTUK,
    ),
    SENANG_KACAMATA(
        expression = KikoExpression.SENANG_KACAMATA,
        sentenceResIds = listOf(R.string.s02_kiko_kacamata_0, R.string.s02_kiko_kacamata_1),
        baseWeight = Weight.SENANG_KACAMATA,
    ),
    FOKUS_PENGARIS(
        expression = KikoExpression.FOKUS_PENGARIS,
        sentenceResIds = listOf(R.string.s02_kiko_penggaris_0, R.string.s02_kiko_penggaris_1),
        baseWeight = Weight.FOKUS_PENGARIS,
    ),
    ;

    companion object {
        val ALL: List<KikoMood> = values().toList()

        /** Indeks kalimat [BANGGA]: pujian jarak aman · streak (`%1$d`) · pujian umum. */
        const val BANGGA_SAFE_INDEX = 0
        const val BANGGA_STREAK_INDEX = 1
        const val BANGGA_GENERIC_INDEX = 2

        /** Indeks kalimat [NGANTUK] khusus malam ("sudah malam"). */
        const val NGANTUK_NIGHT_INDEX = 0

        /**
         * Indeks kalimat [SENANG] sesuai jam (0 pagi · 1 siang · 2 sore · 3 malam).
         * dipakai resolve gelembung supaya sapaan selalu cocok dengan waktu.
         */
        fun senangIndexForHour(hour: Int): Int =
            when (hour) {
                in 5..10 -> 0
                in 11..17 -> 1
                in 18..20 -> 2
                else -> 3
            }
    }
}

/** Bobot dasar + boost kontekstual (konstanta deterministik untuk uji). */
object Weight {
    const val NETRAL = 10
    const val SENANG = 10
    const val FOKUS = 8
    const val KAGET = 6
    const val BANGGA = 8
    const val NGANTUK = 6
    const val SENANG_KACAMATA = 8
    const val FOKUS_PENGARIS = 8

    /** Pagi (05–10) → SENANG lebih sering. */
    const val BOOST_PAGI_SENANG = 8

    /** Malam (≥21) → NGANTUK lebih sering. */
    const val BOOST_MALAM_NGANTUK = 12

    /** Jarak rata-rata aman → BANGGA dominan. */
    const val BOOST_SAFE_BANGGA = 14

    /** Waspada → FOKUS_PENGARIS lebih sering. */
    const val BOOST_WARNING_FOKUS_PENGARIS = 10

    /** Bahaya → FOKUS_PENGARIS dominan. */
    const val BOOST_DANGER_FOKUS_PENGARIS = 16

    /** Waktu main mendekati batas → NGANTUK/istirahat. */
    const val BOOST_NEAR_LIMIT_NGANTUK = 8

    /** Streak naik/aktif → BANGGA. */
    const val BOOST_STREAK_BANGGA = 10

    /** Bahaya → BANGGA jarang (pujian tidak cocok dengan data), tetap > 0. */
    const val PENALTY_DANGER_BANGGA = 4
}

/**
 * Bobot per mood untuk [ctx] — murni, deterministik, bisa diuji.
 * Boost bersifat aditif di atas [KikoMood.baseWeight].
 */
fun moodWeights(ctx: MoodContext): Map<KikoMood, Int> {
    val weights = KikoMood.ALL.associateWith { it.baseWeight }.toMutableMap()

    fun boost(
        mood: KikoMood,
        amount: Int,
    ) {
        weights[mood] = weights.getValue(mood) + amount
    }

    if (isMorningHour(ctx.hour)) boost(KikoMood.SENANG, Weight.BOOST_PAGI_SENANG)
    if (isNightHour(ctx.hour)) boost(KikoMood.NGANTUK, Weight.BOOST_MALAM_NGANTUK)

    when (ctx.avgStatus) {
        AvgStatus.SAFE -> boost(KikoMood.BANGGA, Weight.BOOST_SAFE_BANGGA)
        AvgStatus.WARNING -> boost(KikoMood.FOKUS_PENGARIS, Weight.BOOST_WARNING_FOKUS_PENGARIS)
        AvgStatus.DANGER -> {
            boost(KikoMood.FOKUS_PENGARIS, Weight.BOOST_DANGER_FOKUS_PENGARIS)
            boost(KikoMood.BANGGA, -Weight.PENALTY_DANGER_BANGGA)
        }
        AvgStatus.NONE -> Unit
    }

    if (ctx.playTimeNearLimit) {
        boost(KikoMood.NGANTUK, Weight.BOOST_NEAR_LIMIT_NGANTUK)
    }
    if (ctx.streakUp) {
        boost(KikoMood.BANGGA, Weight.BOOST_STREAK_BANGGA)
    }

    return weights
}

/**
 * Pilih mood berbobot; [previous] dikecualikan agar tidak terulang dua kali
 * berturut-turut. [random] diinjeksi → deterministik untuk uji.
 */
fun pickMood(
    ctx: MoodContext,
    previous: KikoMood?,
    random: Random,
): KikoMood {
    val weights = moodWeights(ctx).toMutableMap()
    if (previous != null) {
        weights[previous] = 0
    }

    val candidates = weights.filterValues { it > 0 }
    if (candidates.isEmpty()) {
        // Fallback: semua mood lain punya bobot 0 (tidak terjadi dengan baseWeight > 0).
        val fallback = KikoMood.ALL.filter { it != previous }
        return fallback[random.nextInt(fallback.size)]
    }

    val total = candidates.values.sum()
    var roll = random.nextInt(total)
    for ((mood, weight) in candidates) {
        roll -= weight
        if (roll < 0) return mood
    }
    return candidates.keys.last()
}

/**
 * Pemilih mood kontekstual awal (tanpa previous) — dipakai saat komposisi pertama.
 */
fun selectKikoMood(ctx: MoodContext): KikoMood = pickMood(ctx, previous = null, random = Random.Default)

/**
 * Pilih indeks kalimat yang tepat untuk mood + konteks (ekspresi & kalimat
 * selalu satu pasang, dan kalimat harus cocok dengan data nyata):
 * - SENANG → sapaan sesuai jam (pagi/siang/sore/malam).
 * - BANGGA → streak naik: kalimat streak; jarak aman: pujian jarak; selain itu pujian umum.
 * - NGANTUK → malam: "sudah malam"; siang (mis. waktu main hampir habis): kalimat istirahat lain.
 * - Mood lain → acak dari daftar (deterministik via [random]).
 */
fun pickSentenceIndex(
    mood: KikoMood,
    ctx: MoodContext,
    random: Random = Random.Default,
): Int {
    val ids = mood.sentenceResIds
    if (ids.isEmpty()) return 0
    val index =
        when (mood) {
            KikoMood.SENANG -> KikoMood.senangIndexForHour(ctx.hour)
            KikoMood.BANGGA ->
                when {
                    ctx.streakUp -> KikoMood.BANGGA_STREAK_INDEX
                    ctx.avgStatus == AvgStatus.SAFE -> KikoMood.BANGGA_SAFE_INDEX
                    else -> KikoMood.BANGGA_GENERIC_INDEX
                }
            KikoMood.NGANTUK ->
                if (isNightHour(ctx.hour)) {
                    KikoMood.NGANTUK_NIGHT_INDEX
                } else {
                    val dayLines = ids.indices.filter { it != KikoMood.NGANTUK_NIGHT_INDEX }
                    dayLines[random.nextInt(dayLines.size)]
                }
            else -> random.nextInt(ids.size)
        }
    return index.coerceIn(0, ids.lastIndex)
}
