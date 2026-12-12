# Peran
Kamu senior Android engineer (Kotlin, Jetpack Compose, Room, DataStore, Foreground Service).
Lanjutkan perbaikan repo JagaMata di folder ini. Package: com.jagamata.app — path: app/src/main/java/com/jagamata/app/

# Konteks
- Spesifikasi lengkap: `PROMPT_PERBAIKAN_JAGAMATA(Paling Baru) (1).md` (11 poin). Baca dulu.
- Status terakhir: `STATUS_PERBAIKAN_11_POIN.md`. Baca dulu.
- Kondisi sekarang: `./gradlew testDebugUnitTest ktlintCheck detekt assembleDebug` HIJAU (334 test lulus).
- Pakai JDK 17: set `JAVA_HOME=C:\Program Files\Android\Android Studio\jbr` (Java 8 sistem tidak bisa dipakai).
- Folder ini BUKAN repo git.

# Aturan
- Jangan merusak yang sudah hijau. Setelah tiap tugas, jalankan:
  `./gradlew testDebugUnitTest ktlintCheck detekt assembleDebug`. Kalau ktlint gagal, jalankan `./gradlew ktlintFormat` dulu.
- Semua teks UI Bahasa Indonesia, taruh di strings.xml (jangan hardcode).
- Deteksi kamera tetap 100% on-device. Internet HANYA untuk SNTP (time.google.com).
- JANGAN generate audio, JANGAN panggil API berbayar (ElevenLabs/Google TTS), JANGAN tulis API key di kode.
- Logic yang bisa diuji → wajib ada unit test JVM.

# Tugas

## 1. Verifikasi independen 11 poin (PRIORITAS UTAMA)
Cek SETIAP bullet requirement di spesifikasi terhadap kode asli (buka filenya, jangan percaya komentar/laporan).
Perbaiki semua gap yang ditemukan. Penyimpangan berikut SUDAH DISETUJUI, jangan diubah:
- `AppClock.zone()` mengembalikan `TimeZone` (bukan `ZoneId`) karena minSdk 24 tanpa desugaring.
- Play Services TrustedTime API tidak dipakai; hanya SNTP.
- Kalimat `KikoMood` berupa string ID terpisah, bukan string-array.
- STATISTIK tetap dikunci PIN walau dibuka dari Beranda.
Fokus khusus:
- Poin #10: database baru naik ke v3 (`MIGRATION_2_3` di `data/AppDatabase.kt`). Pastikan migrasi aman dari v1 dan v2, idempoten, dan test `Migration12Test` mencakupnya.
- Poin #1/#7: banner WARNING maks 1x/menit tampil 5 dtk; hilang + `NOTIF_ID_ALERT` di-cancel saat SAFE; tidak menutupi judul halaman.
- Poin #2: unlock → pindah ke rute anak → buka Dashboard harus minta PIN lagi; pindah antar-halaman orang tua TIDAK minta PIN.
- Poin #3: selama jeda tidak ada banner, notifikasi alert, maupun suara Kiko; jeda bertahan setelah reboot.

## 2. Bersihkan sisa kecil
- `ui/parent/PrivacyScreen.kt`: ganti glyph teks "✓" dengan `Icon(Icons.Filled.Check)`.
- `ui/parent/DashboardScreen.kt`: `contentDescription` "−" / "+" → string resource "Kurangi jarak" / "Tambah jarak".
- Hapus string tidak terpakai di `res/values/strings.xml`: `notif_title`, `notif_body`, `notif_body_dark`, `notif_body_posture` (cek dulu dengan grep bahwa memang tidak dipakai).
- Ganti ikon deprecated ke versi AutoMirrored: `KeyboardArrowLeft`, `KeyboardArrowRight`, `VolumeUp`
  (AlarmBlocked.kt, ChildProfileScreen.kt, SettingsScreen.kt, WeeklyReportScreen.kt).
- `RewardsScreen.kt`: `quadraticBezierTo` → `quadraticTo`; hapus safe call `?.` yang tidak perlu (sekitar baris 112).
- Hapus/pakai parameter tidak terpakai: `riskLevel` di `PantauLiveScreen.kt` (baris ~229 dan ~372), `onBack` di `DailyStatsScreen.kt`.
- `PermissionWizardScreen.kt`: `LocalLifecycleOwner` deprecated → pakai dari `androidx.lifecycle.compose`.

## 3. Kontras mode TERANG (opsional, WCAG AA)
- Teks putih di tombol warna Primary `#4A86E8` kontrasnya 3.58 (< 4.5). Usulkan/terapkan warna Primary lebih gelap untuk tombol atau teks gelap.
- Teks Mint/Coral di atas surface terang di `RewardsScreen.kt` di bawah AA — perbaiki.
- Tambahkan kasus light mode ke `DarkThemeContrastTest` (atau test baru).

## 4. Laporan akhir
- Perbarui `STATUS_PERBAIKAN_11_POIN.md`: tandai yang sudah selesai, jumlah test terbaru, gap baru yang ditemukan + diperbaiki.
- Tambahkan ringkasan ke bagian akhir `LAPORAN_UPDATE_PROYEK.md`: tabel poin → penyebab → file diubah → cara verifikasi manual.

# Di luar tugasmu (JANGAN dikerjakan, cukup sebutkan di laporan)
- Generate audio Kiko (`tools/generate_kiko_voice.py --execute`) — developer yang menjalankan.
- Commit git per poin — developer yang menyalin ke repo asli.
- Uji manual di HP fisik (`docs/UJI_STREAK.md`).
