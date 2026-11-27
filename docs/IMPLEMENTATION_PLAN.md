# Rencana Implementasi - Hikari Pocket Companion

Dokumen ini menjelaskan hasil pemeriksaan lingkungan, arsitektur yang diusulkan, struktur proyek, dan rencana kerja bertahap.

## 1. Hasil Pemeriksaan Lingkungan

### Perangkat & OS
- **Model**: itel S665L
- **Android**: 12 (API/SDK 31)
- **Kernel/Arsitektur**: Linux aarch64 (Android)
- **RAM**: 7.6 GB total, ~3.5 GB tersedia saat pemeriksaan
- **Storage**: ~145 GB tersedia pada partisi data

### Lingkungan Pengembangan (Termux)
- **Ada**: `git` (2.56.1), `bash`, `curl`, Python/tool umum Termux, `bun`.
- **Belum ada**: Java/JDK, `javac`, Kotlin compiler, Gradle, Android SDK/command-line tools, `adb` (di PATH), `apksigner`, `d8`.
- **Paket Termux yang terlihat tersedia**: `openjdk-17`, `gradle`, `aapt`, `aapt2`.
- **Folder proyek**: `hikari-pocket-companion` sudah ada dan awalnya kosong; struktur awal telah dibuat di dalam folder ini.

### Kesimpulan Lingkungan
- Perangkat cukup untuk pengembangan ringan, tetapi **lingkungan build Android native belum lengkap**.
- Membangun APK Android native langsung di Termux *mungkin*, tetapi biasanya butuh penyiapan tambahan (JDK, Gradle, Android SDK platform, build-tools, `android.jar`, signing). Ini perlu verifikasi sebelum memasang dependensi.
- Pendekatan aman: siapkan kode/proyek dulu, lalu tentukan strategi build (Termux lokal, PC, atau CI) setelah kebutuhan dipastikan.

## 2. Tujuan Produk (Tahap Awal)

Hikari Pocket Companion adalah companion AI dengan karakter anime chibi 2D yang:
- Menampilkan karakter mengambang di atas aplikasi lain (overlay).
- Bisa berinteraksi sederhana (sapaan, animasi idle, respon teks).
- Ringan dan kompatibel dengan Android 12.

## 3. Arsitektur yang Diusulkan

### Pendekatan
- **Native Android + Kotlin**.
- **Min SDK 31 (Android 12)** sesuai prioritas.
- **Target SDK 34** untuk kompatibilitas perilaku modern.
- **UI berbasis View/XML** untuk overlay agar ringan dan mudah dikontrol di `WindowManager`.
- Activity utama memakai XML/ViewBinding; hindari Jetpack Compose pada tahap awal untuk mengurangi beban build/runtime.

### Modul/Layer Sederhana (dalam satu modul `:app` dulu)

```text
app/
  ui/        -> Activity, layar pengaturan, kontrol izin
  overlay/   -> View overlay karakter, touch/drag, animasi
  service/   -> Foreground service untuk overlay
  data/      -> Penyimpanan preferensi sederhana (DataStore/SharedPreferences)
  model/     -> Model data (state karakter, pesan, konfigurasi)
  util/      -> Helper izin, notifikasi, logging
```

### Komponen Utama

1. **MainActivity (`ui`)**
   - Layar pengaturan sederhana.
   - Cek dan minta izin `SYSTEM_ALERT_WINDOW`.
   - Tombol mulai/hentikan companion.
   - Menampilkan status izin/service.

2. **OverlayService (`service`)**
   - `ForegroundService` dengan notifikasi persisten.
   - Mengelola lifecycle overlay (tampilkan/hapus).
   - Menangani aksi notifikasi: buka app / hentikan companion.

3. **OverlayController / CharacterOverlayView (`overlay`)**
   - Menambahkan View ke `WindowManager` dengan `TYPE_APPLICATION_OVERLAY`.
   - Mendukung drag, snap ke tepi, dan tap untuk interaksi.
   - Menampilkan karakter chibi 2D (drawable/sprite sederhana).

4. **CharacterState / AI Layer (`model` + `data`)**
   - Tahap awal: respon lokal sederhana/rule-based (ringan).
   - Tahap lanjut: adapter ke API AI (opsional, butuh internet dan kunci API).
   - Simpan preferensi: ukuran karakter, posisi, on/off, persona.

5. **Permission & Notification Helper (`util`)**
   - Cek `Settings.canDrawOverlays`.
   - Cek izin notifikasi Android 13+.
   - Membuat notification channel.

## 4. Pertimbangan Android 12 / Ringan

- **Overlay**: gunakan `SYSTEM_ALERT_WINDOW` + `TYPE_APPLICATION_OVERLAY`.
- **Foreground Service**: Android 12+ sensitif terhadap background start; mulai service dari aksi user yang jelas. Target SDK 34 memerlukan `foregroundServiceType` yang sesuai.
- **Notifikasi**: wajib untuk foreground service; di Android 13+ perlu izin `POST_NOTIFICATIONS`.
- **Performa**: animasi sederhana (drawable frame/vector/Lottie ringan) - hindari engine game berat.
- **Dependensi**: mulai minimal (AndroidX core/appcompat/material/lifecycle). Tambah dependensi hanya jika benar-benar dibutuhkan.
- **AI**: tahap awal gunakan respon lokal agar bisa jalan offline dan ringan; integrasi LLM online dibuat sebagai modul opsional.

## 5. Struktur Proyek yang Dibuat

```text
hikari-pocket-companion/
  .gitignore
  README.md
  build.gradle.kts
  settings.gradle.kts
  gradle.properties
  docs/
    IMPLEMENTATION_PLAN.md
  app/
    build.gradle.kts
    proguard-rules.pro
    src/main/
      AndroidManifest.xml
      kotlin/com/hikari/pocketcompanion/
        HikariApp.kt
        ui/
          MainActivity.kt
        overlay/        # placeholder tahap berikutnya
        service/
          OverlayService.kt
        data/           # placeholder
        model/          # placeholder
        util/           # placeholder
      res/
        drawable/
        layout/
          activity_main.xml
        mipmap-anydpi-v26/
        raw/
        values/
          colors.xml
          strings.xml
          themes.xml
      assets/
  gradle/wrapper/       # placeholder, belum ada wrapper jar/properties
```

## 6. Rencana Implementasi Bertahap

### Tahap 0 - Persiapan Lingkungan (belum dijalankan)
- Pastikan strategi build: Termux lokal / PC / CI.
- Jika build di Termux: periksa kebutuhan paket (`openjdk-17`, `gradle`, `aapt2`, Android SDK platform/build-tools). **Jangan instal sebelum disetujui.**
- Siapkan `android.jar` SDK 34 dan build-tools yang cocok untuk aarch64/Termux, atau gunakan workflow build eksternal.

### Tahap 1 - Fondasi Aplikasi
- Lengkapi Gradle wrapper/properti build yang valid.
- Pastikan proyek bisa compile (`assembleDebug`).
- Perbaiki resource launcher/icon minimal.

### Tahap 2 - Izin & Kontrol Utama
- Implementasi cek izin overlay.
- Arahkan user ke Settings `ACTION_MANAGE_OVERLAY_PERMISSION`.
- Tambah izin notifikasi untuk Android 13+.
- UI status: izin OK/belum, service aktif/tidak.

### Tahap 3 - Overlay Mengambang
- Implementasi `OverlayService` sebagai foreground service.
- Buat notification channel + notifikasi persisten.
- Tambah `WindowManager.LayoutParams` dengan `TYPE_APPLICATION_OVERLAY`.
- Tampilkan karakter chibi placeholder (drawable sederhana).
- Implementasi drag/tap/dismiss.

### Tahap 4 - Karakter & Animasi Ringan
- Tambah state karakter: idle, happy, thinking, talking.
- Animasi sederhana (frame animation/vector animator).
- Simpan preferensi ukuran/posisi.

### Tahap 5 - AI Companion Sederhana
- Mulai dengan rule-based/local response (offline, ringan).
- Desain interface `CompanionBrain` agar bisa diganti ke LLM/API nanti.
- Tambah bubble chat kecil di overlay.

### Tahap 6 - Pengujian & Optimasi
- Uji di Android 12 (target utama).
- Cek konsumsi RAM/CPU, kebocoran WindowManager view.
- Cek perilaku saat permission dicabut, app ditutup, reboot.

## 7. Risiko & Catatan

- **Build di Termux**: toolchain Android lengkap bisa rumit di aarch64; perlu keputusan strategi build.
- **Izin overlay**: pengguna harus memberi izin manual; UX harus jelas.
- **Foreground service**: kebijakan Android makin ketat; tipe service dan notifikasi harus benar.
- **Ketergantungan AI online**: menambah latency, biaya, privasi, dan kebutuhan internet; sebaiknya opsional.
- **Aset karakter**: pastikan aset chibi memiliki lisensi yang jelas.

## 8. Keputusan yang Perlu Persetujuan Sebelum Lanjut

1. Strategi build: ingin build di Termux, atau siapkan proyek di Termux lalu build di PC/CI?
2. Mode AI tahap awal: lokal/rule-based dulu, atau langsung integrasi API?
3. Gaya karakter: aset gambar statis dulu, animasi frame, atau Lottie?
4. Apakah boleh memasang paket Termux yang dibutuhkan build (`openjdk-17`, `gradle`, dll.) setelah daftar kebutuhan final?
