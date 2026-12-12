# Status Perbaikan 11 Poin — JagaMata (11 Des 2026)

Acuan: `PROMPT_PERBAIKAN_JAGAMATA(Paling Baru) (1).md`

## Hasil gate CI terakhir

`./gradlew testDebugUnitTest ktlintCheck detekt assembleDebug` → **BUILD SUCCESSFUL**

- Unit test: **334 lulus, 0 gagal** (sebelumnya 282)
- ktlint: bersih
- detekt: bersih
- assembleDebug: sukses

JDK yang dipakai: `C:\Program Files\Android\Android Studio\jbr` (Java 8 bawaan sistem tidak bisa dipakai).

---

## Status per poin

| # | Poin | Status | Ringkasan perbaikan sesi ini |
|---|---|---|---|
| 1 | Banner kuning salah teks / menutupi judul | ✅ Selesai | Penyebab asli: zona kuning state machine (ambang+20) beda dengan Pantau (ambang+15). Tambah `CAUTION_ZONE_MARGIN_CM = 15f` + `bannerReason()` di `RiskReason.kt`. Overlay sistem diberi offset tinggi status bar; banner in-app pakai `windowInsetsPadding(statusBars)`. Notifikasi per-siklus yang bisa muncul lagi setelah SAFE dihapus. |
| 2 | Sesi PIN tetap terbuka | ✅ Selesai | `AppNav.kt` pakai `addOnDestinationChangedListener` asli. Relock saat keluar ke rute non-ortu (termasuk PERINGATAN, ISTIRAHAT). PIN untuk aksi "Lanjutkan" juga relock. Waktu relock pakai `appClock()`. |
| 3 | Jeda hanya untuk orang tua | ✅ Selesai | `PauseSessionManager` pakai `appClock()`. Notifikasi info jeda dapat ID sendiri (`NOTIF_ID_PAUSE_INFO = 1007`) supaya tidak ikut ter-cancel. |
| 4 | Centang dobel | ✅ Selesai | Chip "Waktu main" di Beranda sekarang punya status sendiri (80% batas = waspada). Chip `DailyStatsScreen` ikonnya ikut status. |
| 5 | Mode gelap | ✅ Selesai | Warna dark disesuaikan WCAG AA (primary dark `#6BA3F5`). Peran M3 `surfaceContainer*` diisi. Overlay punya `values-night/themes.xml` + warna alert lolos kontras. Kiko diberi halo terang di mode gelap. Test baru `DarkThemeContrastTest`. |
| 6 | Suara Kiko | ⚠️ Kode selesai, audio BELUM | Pemutar pakai stream media, cek senyap/DND/volume 0, audio focus dilepas setelah klip. TTS cadangan pilih suara perempuan id-ID, pitch 1.3, rate 0.9. Script generator: normalisasi ffmpeg (mono, 48 kHz, -16 LUFS, Opus), cek durasi ≤ 4 dtk. CSV: semua kalimat ≤ 50 karakter. README: checklist lisensi. |
| 7 | Peringatan 1x/menit, 5 detik | ✅ Selesai | Konstanta tunggal `ALERT_INTERVAL_MS` / `BANNER_DISPLAY_MS`. Throttle lama 60 dtk + 180 dtk dihapus. Notifikasi status bar hanya fallback tanpa izin overlay. Suara ikut jadwal banner. |
| 8 | Ekspresi Kiko tertukar | ✅ Selesai | `kikoExpressionFor()` juga dipakai di overlay BLOCKED (sebelumnya ikon launcher). Gauge Pantau pakai `CAUTION_ZONE_MARGIN_CM`. |
| 9 | Uji streak + AppClock | ✅ Selesai | `StatsRepository`, `DashboardViewModel`, `DailyRollupWorker`, `TimeTravelPanel` pakai `appClock()`. Test "jam dimanipulasi" diperbaiki (streak TIDAK naik). `docs/UJI_STREAK.md` diperbarui 6 skenario. |
| 10 | Waktu tepercaya anti-manipulasi | ✅ Selesai | Database naik ke **v3** (`MIGRATION_2_3`): tiap siklus simpan `elapsedRealtimeMs` + `bootCount`. Hari offline dikonfirmasi per-baris (boot sama + selisih jam ≤ 5 mnt), selain itu ditolak. `TimeSyncWorker` sekarang mencatat TIME_TAMPER + kunci sesi. Kalimat privasi persis ada di README + PrivacyScreen. |
| 11 | Mood Kiko di Beranda | ✅ Selesai | Rotasi 6–8 dtk, jam dibaca ulang tiap rotasi, berhenti saat layar tidak terlihat, animasi mati bila "Kurangi animasi" aktif. Kalimat kontekstual (streak, jarak aman, malam). |
| — | Teks hardcode → strings.xml | ✅ Hampir semua | 185+ teks dipindah ke `strings_hardcode_moved.xml`, ditambah `strings_alerts_extra.xml`, `strings_time_extra.xml`, `strings_ui_extra.xml`. |

---

## Yang BELUM / perlu dikerjakan manual

1. **Generate audio Kiko (#6)** — tugas developer. Pilih ElevenLabs atau Google, isi API key di `.env`, lalu:
   ```
   python tools/generate_kiko_voice.py            # dry-run (cek jumlah karakter)
   python tools/generate_kiko_voice.py --execute  # generate ke app/src/main/res/raw/
   ```
   Butuh `ffmpeg` + `ffprobe` terpasang. Total ±27 kalimat / ±1.208 karakter.
2. **Commit per poin** — folder ini **bukan repo git**, jadi belum ada commit `fix(#N)` / `feat(#N)`. Salin ke repo asli lalu commit.
3. **Uji manual di HP fisik** — semua skenario di `docs/UJI_STREAK.md` + verifikasi manual tiap poin belum dicoba.
4. **Verifikasi independen akhir** — agent verifikator (cek ulang 11 poin baris-per-baris) dihentikan sebelum selesai karena token habis. Disarankan dijalankan ulang.
5. **Install ulang APK** — `JagaMata-debug.apk` di folder atas adalah build LAMA. APK baru ada di `app/build/outputs/apk/debug/app-debug.apk`. Karena DB naik ke v3, pastikan migrasi jalan mulus di HP yang sudah terpasang versi lama.

## Penyimpangan dari spesifikasi (disengaja)

- `AppClock.zone()` mengembalikan `TimeZone`, bukan `ZoneId` — minSdk 24 tanpa desugaring, `ZoneId` crash di API 24–25.
- Google Play Services TrustedTime API tidak dipakai (dependensi tidak ada); hanya SNTP ke `time.google.com`.
- Kalimat `KikoMood` disimpan sebagai string ID terpisah, bukan `string-array` (spec membolehkan keduanya).
- STATISTIK tetap dikunci PIN walau dibuka dari Beranda (lebih ketat dari spec).

## Sisa kecil (kosmetik, di luar scope)

- `PrivacyScreen` masih pakai glyph teks "✓".
- Mode **terang**: teks putih di tombol Primary (kontras 3.58) dan teks Mint/Coral di RewardsScreen di bawah AA.
- `contentDescription` "−" / "+" di Dashboard kurang jelas untuk pembaca layar (usul: "Kurangi/Tambah jarak").
- String lama tidak terpakai: `notif_title`, `notif_body`, `notif_body_dark`, `notif_body_posture` di `strings.xml`.
- Warning compiler: ikon deprecated (`KeyboardArrowLeft/Right`, `VolumeUp` → versi AutoMirrored), `quadraticBezierTo` → `quadraticTo`, parameter tidak terpakai (`riskLevel` di PantauLive, `onBack` di DailyStats).

## File baru sesi ini

- `app/src/main/res/values/strings_hardcode_moved.xml`
- `app/src/main/res/values/strings_alerts_extra.xml`
- `app/src/main/res/values/strings_time_extra.xml`
- `app/src/main/res/values/strings_ui_extra.xml`
- `app/src/main/res/values-night/themes.xml`
- `app/src/main/java/com/jagamata/app/ui/theme/AppThemeContext.kt`
- `app/src/test/java/com/jagamata/app/ui/theme/DarkThemeContrastTest.kt`
- `app/src/test/java/com/jagamata/app/service/KikoVoicePlayerTest.kt`


---

## Pembaruan 12 Des 2026 — iterasi 2

Gate: `testDebugUnitTest ktlintCheck detekt assembleDebug` → **BUILD SUCCESSFUL, 343 test lulus, 0 gagal**.

### Insiden
6 file `.kt` sempat jadi **0 byte** (11 Des 21:02, skrip PowerShell sesi Antigravity): `AlarmBlocked.kt`, `Decorations.kt`,
`ChildProfileScreen.kt`, `RewardsScreen.kt`, `SettingsScreen.kt`, `WeeklyReportScreen.kt`. Sudah dipulihkan dari log Antigravity
(baris 801–818 `ChildProfileScreen.kt` dari `JAGA_MATA-master (3).zip`), lalu lolos build + test. **Jangan jalankan dua AI di folder yang sama bersamaan.**

### Gap baru ditemukan + diperbaiki
| # | Gap | File |
|---|---|---|
| 2 | `onStop` mengunci sesi juga saat activity dibuat ulang (ganti tema sistem/rotasi) → PIN diminta lagi | `MainActivity.kt`, `ParentGate.kt` |
| 3 | Setelah reboot saat jeda, notifikasi "dijeda sampai HH:mm" + "Lanjutkan" hilang | `BootReceiver.kt`, `PauseSessionManager.kt` |
| 10 | Belum ada test migrasi untuk HP yang sudah di DB v2 | `Migration12Test.kt` (+2 test) |

### Sisa kecil — SELESAI
- PrivacyScreen ✓ → ikon; Dashboard "Kurangi/Tambah jarak"; string `notif_*` tak terpakai dihapus.
- Ikon AutoMirrored, `quadraticTo`, safe call berlebih, parameter tak terpakai, `LocalLifecycleOwner` baru.

### Kontras mode terang — SELESAI
- `primary` terang → `#2D70B7`: teks putih di tombol 3.58 → **5.11**.
- 9 tombol yang pakai konstanta `Primary` langsung → `colorScheme.primary`.
- Chip RewardsScreen: Mint 1.47 → **5.20**, Coral 1.98 → **5.18** (token `MintText`/`CoralText`).
- Test baru `LightThemeContrastTest`.
- Belum: teks abu `InkSoft` di Background terang = 4.02 (sedikit di bawah AA 4.5).

### Masih manual (tugas developer)
1. Generate audio Kiko (`tools/generate_kiko_voice.py --execute`).
2. Commit git per poin (folder ini bukan repo git).
3. Uji di HP fisik (`docs/UJI_STREAK.md`) + install APK baru `app/build/outputs/apk/debug/app-debug.apk`.
