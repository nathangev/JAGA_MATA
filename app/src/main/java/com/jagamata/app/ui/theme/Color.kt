package com.jagamata.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Design tokens — JagaMata (foundations: variabel koleksi "Warna", mode Light)
// Token statis (brand/aksen) dipakai apa adanya di light & dark; token semantik
// (Background/Surface/Ink/dst.) di-resolve via MaterialTheme — lihat Theme.kt.

// Brand
val Primary = Color(0xFF4A86E8)
val PrimaryDark = Color(0xFF2D70B7)
val Mint = Color(0xFF5FD4A7)
val Sunny = Color(0xFFFFD166)
val Coral = Color(0xFFFF7B6B)

// Text/Ink Soft — ikon & teks sekunder (≥18)
val InkSoft = Color(0xFF6B7B90)

// Support/Decoration — garis, border, pemisah
val Divider = Color(0xFFE3E8EE)

// Support/Nav Active — isian biru muda (nav aktif, chip, surfaceVariant)
val SurfaceAlt = Color(0xFFE1EFFF)

// Accent
val Lavender = Color(0xFFB8A7F5)
val Blush = Color(0xFFFFB4C2)

// Mascot/Iris — pupil mata Kiko
val Iris = Color(0xFF1B3B6F)

// Hero Stage gradient (dekorasi, maksimal 2–4 per layar)
// Keputusan mode gelap: gradien hero DIPERTAHANKAN di dark — tetap kontras
// dengan teks Ink di atasnya dan menjaga identitas visual hero/Kiko.
val BlueTint = Color(0xFFD6E6FF)
val BlueTintDeep = Color(0xFFB7D2FF)

// Token dasar (dipakai oleh LightColors/DarkColors di Theme.kt)
val Ink = Color(0xFF12263A)
val Cream = Color(0xFFFFF6E9)
val Background = Color(0xFFF2F7FF)
val Surface = Color(0xFFFFFFFF)

// Mode gelap (tokens.md: Mode Dark/Background & Surface + turunan kontras AA)
// Rasio kontras dihitung dengan rumus WCAG 2.x (luminans relatif sRGB):
//   onBackground #F2F7FF / bg #0F1B2D = 16.1 · / surface #1A2A42 = 13.4
//   onSurfaceVariant #A3B4C6 / surface = 6.8 · / surfaceVariant #243B58 = 5.4
//   onPrimary #0F1B2D / primary #6BA3F5 = 6.7 · primary sbg teks di surface = 5.6
//   onSecondary #0F1B2D / Mint = 9.4 · onTertiary Ink / Sunny = 10.7 · onError #0F1B2D / Coral = 6.8
//   onTertiaryContainer #F2F7FF / #2A3140 = 12.1 · onPrimaryContainer / #243B58 = 10.6
// Brand Primary #4A86E8 sendiri hanya 3.6:1 dgn putih & 4.0:1 di surface gelap
// (gagal AA teks normal) → di mode gelap primary dicerahkan ke [DarkPrimary].
val DarkBackground = Color(0xFF0F1B2D)
val DarkSurface = Color(0xFF1A2A42)
val DarkSurfaceHigh = Color(0xFF213350) // dialog/menu: satu tingkat di atas surface
val DarkPrimary = Color(0xFF6BA3F5) // Primary #4A86E8 dicerahkan agar lulus AA di navy
val DarkOnSurface = Color(0xFFF2F7FF) // kontras ~14:1 di atas #0F1B2D / #1A2A42
val DarkSurfaceAlt = Color(0xFF243B58) // turunan gelap SurfaceAlt #E1EFFF
val DarkOnSurfaceVariant = Color(0xFFA3B4C6) // InkSoft dicerahkan agar lulus AA di surface gelap
val DarkOutline = Color(0xFF3A4F6A) // turunan Divider untuk mode gelap
val DarkCream = Color(0xFF2A3140) // Cream diredupkan agar kartu tetap terbaca di navy
val DarkPrimaryDeep = Color(0xFF6BA3F5) // PrimaryDeep dicerahkan; #2D70B7 gagal AA di bg gelap

// Mode terang: `primary` skema = [PrimaryDark] #2D70B7 (putih di atasnya 5.1:1,
// sebagai teks di Background 4.8:1) — brand #4A86E8 hanya 3.6:1 dgn putih.
// Teks aksen status (chip Hadiah): Mint/Coral asli hanya 1.8/2.5:1 di surface
// terang → varian gelap; di mode gelap varian cerah (Mint/Coral asli < 4.5 di chip).
val MintText = Color(0xFF156B4C) // 5.1 di chip Mint 20% / dialog terang
val CoralText = Color(0xFFA93226) // 5.1 di chip Coral 15% / dialog terang
val DarkMintText = Color(0xFF7FE0BC) // 5.0 di chip Mint 20% / dialog gelap
val DarkCoralText = Color(0xFFFFA89D) // 5.3 di chip Coral 15% / dialog gelap

// Zona jarak §2.23
val ZoneSafe = Mint
val ZoneWarn = Sunny
val ZoneDanger = Coral

/**
 * Warna teks/ikon yang terbaca di atas [container] berwarna tetap (aksen zona,
 * gradien hero, dsb.) — tidak ikut `onBackground` yang berubah putih di mode
 * gelap. Ambang luminans 0.18 ≈ titik kontras sama antara hitam & putih:
 * - terang (> 0.30): [Ink] (Mint 8.4 · Sunny 10.7 · Coral 6.1 · BlueTint 12.2)
 * - menengah (0.18–0.30, mis. Primary #4A86E8): [DarkBackground] (4.8; Ink hanya 4.3)
 * - gelap: [Background] terang (mis. surfaceVariant gelap #243B58 → 10.6)
 */
fun readableContentOn(container: Color): Color {
    val lum = container.luminance()
    return when {
        lum > LIGHT_CONTAINER_LUMINANCE -> Ink
        lum > READABLE_LUMINANCE_SPLIT -> DarkBackground
        else -> Background
    }
}

private const val READABLE_LUMINANCE_SPLIT = 0.18f
private const val LIGHT_CONTAINER_LUMINANCE = 0.30f
