# Uji Streak dengan Manipulasi Waktu (Poin #9 + #10)

Dokumen uji manual untuk skenario streak & jam HP.  
Unit test JVM: `app/src/test/java/com/jagamata/app/data/StreakFakeClockTest.kt` (FakeClock) dan
`app/src/test/java/com/jagamata/app/data/TrustedTimeProviderTest.kt` (waktu jaringan + elapsedRealtime palsu)  
Menu debug: **Debug Gallery → Time Travel** (hanya build `debug`; tidak ada di release).

## Prasyarat

| # | Persiapan |
|---|-----------|
| P1 | Build & install **debug** APK di HP fisik / emulator |
| P2 | Selesaikan onboarding + PIN orang tua |
| P3 | Setelan → Tanggal & waktu → **matikan "Tanggal & waktu otomatis"** (agar jam bisa diubah manual) |
| P4 | Catat zona waktu (mis. Asia/Jakarta / WIB) |
| P5 | Bersihkan data aplikasi sebelum skenario agar streak mulai dari 0 (opsional tapi disarankan) |

**Cara kerja (poin #9 + #10):**
- “Hari ini” = `AppClock` = **waktu tepercaya** `TrustedTimeProvider` (SNTP `time.google.com` + `elapsedRealtime`), bukan jam HP.
- Tiap siklus dicatat dengan cap waktu tepercaya + `elapsedRealtime` + `bootCount`.
  - Online & jam HP jujur → siklus **terverifikasi** (dihitung ke streak/hadiah).
  - Jam HP menyimpang > 5 menit / status “Jam HP diubah” → siklus **ditolak** (tidak pernah dihitung).
  - Offline (belum ada anchor / setelah reboot) → siklus **belum terverifikasi**; saat online lagi **tanpa reboot di antaranya**, tanggalnya dikonfirmasi lewat `elapsedRealtime`. Bila tidak bisa dikonfirmasi (reboot / jam dimanipulasi) → ditolak.
- Ubah jam/zona (ACTION_TIME_CHANGED / TIMEZONE_CHANGED) dengan selisih > 5 menit → `ViolationLog` TIME_TAMPER, sesi orang tua dikunci, chip **“Jam HP diubah”** di Dashboard orang tua.
- Dashboard orang tua menampilkan “N hari menunggu verifikasi” untuk hari offline yang belum dikonfirmasi.
- Time Travel (debug) hanya menggeser `AppClock` untuk uji tampilan; tidak ada di build release.

**Time Travel (debug):** buka rute Debug Gallery (biasanya lewat capture/adb `debug_gallery`), ketuk **Time Travel**, geser offset (−7/−1/0/+1/+7 hari), opsional **Isi snapshot dummy**, lalu **Tutup**.  
Keluar dan buka lagi layar Beranda / Hadiah / Statistik agar `LaunchedEffect` memuat ulang dengan clock baru.

---

## Skenario 1 — Pakai normal 3 hari berturut-turut

| Field | Isi |
|-------|-----|
| **Langkah** | 1. Buka JagaMata, pastikan offset Time Travel = 0.<br>2. Hari 1: jalankan pemantauan minimal 1 siklus (Pantau) → tutup app.<br>3. Hari 2 (esok): ulangi langkah 2.<br>4. Hari 3: ulangi langkah 2.<br>5. Buka **Beranda** anak dan **Hadiah**. |
| **Hasil diharapkan** | Streak = **3 hari** di Beranda dan Hadiah. Lencana konsistensi (3 hari) terbuka. |
| **Hasil aktual** | ☐ Lulus ☐ Gagal |

---

## Skenario 2 — Lewati 1 hari (streak putus)

| Field | Isi |
|-------|-----|
| **Langkah** | 1. Dari Skenario 1 (streak = 3), **jangan** buka pemantauan sama sekali selama 1 hari penuh.<br>2. Hari berikutnya: jalankan pemantauan ≥1 siklus.<br>3. Buka Beranda / Hadiah. |
| **Hasil diharapkan** | Streak kembali ke **1** (bukan 4, bukan 0). Hari bolong memutus rangkaian. |
| **Hasil aktual** | ☐ Lulus ☐ Gagal |

---

## Skenario 3 — Majukan jam HP +1 hari

| Field | Isi |
|-------|-----|
| **Langkah** | 1. Pastikan HP online dan app sudah pernah dibuka (jam tersinkron). Catat streak saat ini (mis. 1).<br>2. Setelan → Tanggal & waktu → matikan otomatis → majukan jam **+1 hari**.<br>3. Kembali ke JagaMata, jalankan Pantau ≥ 2 menit.<br>4. Buka Beranda / Hadiah.<br>5. Buka tab Orang Tua. |
| **Hasil diharapkan** | Streak & lencana **tidak bertambah** (siklus saat jam dimanipulasi ditolak). Sesi orang tua **terkunci** (wajib PIN). Dashboard menampilkan chip **“Jam HP diubah”**. Unit test: `jamHPMaju2Hari_siklusBaruDitolak_streakTidakBertambah`, `jamHPDimanipulasiMaju2Hari_streakTidakBertambah`. |
| **Hasil aktual** | ☐ Lulus ☐ Gagal |

---

## Skenario 4 — Mundurkan jam HP

| Field | Isi |
|-------|-----|
| **Langkah** | 1. Catat streak saat ini (HP online).<br>2. Mundurkan jam HP **−1 hari** (atau ke masa lalu).<br>3. Jalankan Pantau ≥ 2 menit, lalu buka Beranda / Hadiah.<br>4. Kembalikan jam ke otomatis; buka lagi. |
| **Hasil diharapkan** | Streak/hadiah **tidak berubah** (hari ini tetap mengikuti waktu tepercaya; siklus saat jam mundur ditolak; riwayat tidak terhapus). Chip “Jam HP diubah” muncul selama jam salah dan hilang setelah jam benar. Unit test: `jamHPMundur_trustedTetapMaju_streakTidakIkutJamSistem`, `offlineJamDimundurkanMenambalHariBolong_ditolakSetelahSync`. |
| **Hasil aktual** | ☐ Lulus ☐ Gagal |

---

## Skenario 5 — Offline (mode pesawat) seharian

| Field | Isi |
|-------|-----|
| **Langkah** | 1. Restart HP lalu aktifkan mode pesawat **sebelum** membuka JagaMata (agar belum ada sinkron jam).<br>2. Jalankan Pantau ≥ 2 menit; buka Dashboard orang tua.<br>3. **Tanpa restart HP**, matikan mode pesawat dan buka JagaMata lagi (tunggu ±10 detik).<br>4. Buka Dashboard, Beranda, Hadiah. |
| **Hasil diharapkan** | Langkah 2: Dashboard menampilkan **“1 hari menunggu verifikasi”**; hari itu belum menambah streak.<br>Langkah 4: caption hilang, hari itu **ikut dihitung** ke streak (tanggal dikonfirmasi waktu tepercaya). Bila HP di-restart sebelum online lagi, hari itu **tidak** dihitung. Unit test: `offlineLaluSyncTanpaReboot_siklusJujurDikonfirmasi`, `offlineRebootLaluSync_tidakBisaDikonfirmasi`. |
| **Hasil aktual** | ☐ Lulus ☐ Gagal |

---

## Skenario 6 — Restart HP di tengah hari

| Field | Isi |
|-------|-----|
| **Langkah** | 1. Di tengah hari, setelah minimal 1 siklus tercatat, **restart HP**.<br>2. Buka kembali JagaMata (streak harus terhitung dari DB lokal).<br>3. Bandingkan angka streak sebelum & sesudah restart. |
| **Hasil diharapkan** | Streak **sama** sebelum dan sesudah restart (tidak reset ke 0, tidak dobel). Setelah restart & online, jam tersinkron ulang otomatis (anchor lama tidak berlaku setelah reboot). Unit test: `rebootBootCountBeda_anchorInvalid_sampaiSyncUlang`. |
| **Hasil aktual** | ☐ Lulus ☐ Gagal |

---

## Skenario bonus — Time Travel debug (hanya APK debug)

| Field | Isi |
|-------|-----|
| **Langkah** | 1. Debug Gallery → **Time Travel**.<br>2. Tekan **Isi snapshot dummy** (5 hari terakhir).<br>3. Geser **+7 hari** → Tutup → buka Beranda/Hadiah.<br>4. Kembalikan **Reset (0)** → buka lagi. |
| **Hasil diharapkan** | Dummy terisi (status jumlah baris). Offset memengaruhi “hari ini” di UI debug. Reset mengembalikan jam ke normal. **Tidak muncul di build release.** |
| **Hasil aktual** | ☐ Lulus ☐ Gagal |

---

## Ringkasan status fitur

| Fitur | Status |
|-------|--------|
| `AppClock` + injeksi Stats/Worker/ViewModel/Screen | Selesai (#9) |
| Unit test FakeClock (0/1/5/bolong/hari ini kosong/malam/zona/retensi/jam dimanipulasi) | Selesai (#9) |
| Menu Time Travel debug + snapshot dummy (hanya DEBUG) | Selesai (#9) |
| Waktu tepercaya SNTP + anchor (utc, elapsedRealtime, bootCount) di DataStore | Selesai (#10) |
| Peringatan “Jam HP diubah” di Dashboard + kunci sesi + ViolationLog TIME_TAMPER | Selesai (#10) |
| Hari offline “belum terverifikasi” + konfirmasi setelah online tanpa reboot | Selesai (#10) |
| Streak/hadiah tidak naik saat jam dimanipulasi | Selesai (#10) |

## Penguji

| Nama | Tanggal | Versi APK | Catatan |
|------|---------|-----------|---------|
|  |  |  |  |
