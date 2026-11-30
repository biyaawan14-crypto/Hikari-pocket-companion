# Status Progres

Pembaruan: 2026-12-01 (batch screen awareness system)

## Selesai

- Fondasi proyek Android native Kotlin (minSdk 31, targetSdk 34).
- UI utama: izin overlay, izin notifikasi (Android 13+), start/stop companion.
- Overlay mengambang: karakter 3D via **WebView + model-viewer** (`assets/hikari.glb`, model Kay/Arknights Endfield CC BY 4.0 oleh Abcxyz51), drag/geser, simpan posisi, close, minimize/expand.
- **Animasi:** auto-walk bolak-balik di layar; efek pseudo-3D (rotationX/Y, squash/stretch) sekarang hanya dipakai fallback 2D. Model 3D memakai clip aslinya (57 animasi) tanpa transform container WebGL.
- **Status karakter (inspirasi companion virtual):** Hunger, Fun, Energy, Mood, Affection; decay berkala; tersimpan di SharedPreferences.
- **Interaksi:** Feed, Play, Rest, Drink, Dance, Chat, Jump, Walk toggle, random activity, tap/double-tap/long-press/swipe pada karakter, komentar spontan berdasarkan status.
- **Gestur sentuh:** tap = senang + haptic + suara halus + hati, double-tap = cheer, long-press = peluk, swipe = kaget; koordinat sentuh dikirim ke model-viewer supaya kamera sedikit menoleh ke arah jari.
- **Pinch zoom:** resize karakter 0,6x–2,0x dengan dua jari; ukuran disimpan di SharedPreferences; tombol `↺ Reset ukuran` di HUD.
- **Inertia:** karakter meluncur halus setelah drag dilepas, lalu berhenti di tepi layar.
- **Debug panel:** long-press HUD untuk menampilkan build tag, status WebGL/model, aksi terakhir, ukuran, dan aktivitas saat ini.
- **AI lokal state-aware:** `CompanionBrain` + `RuleBasedBrain` merespons berdasarkan status/riwayat; mudah diganti ke LLM.
- Notifikasi foreground service dengan aksi hentikan.
- GitHub Actions workflow untuk build APK.
- **Food Recognition & Feeding:** tombol `🍽️ Feed Hikari` di MainActivity dan HUD; ambil foto via kamera (FileProvider) atau pilih dari galeri; analisis dengan ML Kit Image Labeling lokal (bundled) atau AI eksternal opsional yang **hanya dikirim setelah konfirmasi**; marker kategori (donat, pizza, sayur, buah, nasi, roti, daging, dessert, minuman, makanan umum); respons + ekspresi 3D per makanan; animasi `eat` lalu ekspresi reaksi; `NeedsSystem.feed()` menambah Hunger/Fun/Mood/Affection; riwayat dan koleksi favorit tersimpan di SharedPreferences; integrasi penuh dengan `EmotionEngine` + `NeedsSystem`.
- **Autonomous Daily Life System + Behavior Scheduler:** `BehaviorScheduler` memilih aktivitas mandiri dari kebutuhan (Hunger/Fun/Energy), jadwal waktu, dan suasana hati. Aktivitas baru: bangun tidur, mengantuk, tidur, bermain, duduk santai, melihat sekeliling, menari, bernyanyi, melamun, membaca, menunggu pengguna, menyapa pengguna. Tiap keputusan punya `cause` (penyebab), `durationMs` (durasi), `transition` (aksi 3D), `result` (efek kebutuhan), dan flag `speak`; semuanya terlihat di debug panel (long-press HUD). Anti-pengulangan memakai riwayat 4 aktivitas terakhir + cooldown per aktivitas. Jadwal tidur 22.00–04.59; "bangun tidur" dipicu sekali sehari saat fase pagi. Perubahan fase waktu (pagi/siang/sore/malam) memicu reaksi otomatis. Aktivitas mandiri berhenti saat pengguna mengajak bicara. Gerbang `shouldSpeak()` mencegah Hikari terus-menerus mengganggu (jeda minimum 25 detik, diam saat malam, dan sebagian aktivitas memang tanpa bubble).
- **Voice Companion System:** TTS bawaan Android (`VoiceEngine`) dengan suara perempuan (diutamakan Indonesia), pitch ceria ~1.08, tanpa unduhan model; STT memakai `SpeechRecognizer` sistem (`SpeechInputEngine`, diutamakan offline, Bahasa Indonesia) — tidak ada audio yang disimpan/dikirim aplikasi. Tombol `🎤 Mulai / ⏹ Berhenti`, indikator mikrofon aktif + transisi "memahami" + "Hikari berbicara", transkrip dua arah, dan balasan suara dari `RuleBasedBrain`. `EmotionEngine.toneForSpeech()` memetakan emosi kalimat ke pitch/rate + ekspresi 3D (senang, sedih, ngantuk, lapar, penasaran). Pengaturan: auto-TTS on/off, volume, kecepatan 0,5x–1,5x, dan tombol coba suara. Izin `RECORD_AUDIO` diminta **hanya** saat tombol mulai ditekan; mikrofon otomatis mati setelah satu kalimat, saat tombol berhenti, atau saat Activity di-pause. Kegagalan STT (izin ditolak/gagal, tanpa suara, tak ada kecocokan, sibuk, jaringan, bahasa belum tersedia) ditampilkan dengan pesan ramah Indonesia. VoiceActivity bisa dibuka dari MainActivity atau tombol `🎤 Voice Chat` di HUD; balasan juga muncul sebagai bubble + ekspresi di overlay.
- **Screen Awareness System:** deteksi aplikasi depan via `UsageStatsManager` (`Usage Access` diberikan pengguna lewat Pengaturan), kategori konteks (video/game/baca/chat/musik/web/belanja/navigasi/kerja), komentar hanya untuk packageName yang masuk daftar izin, dan sikap diam saat malam / saat pengguna bicara. `ScreenCommentEngine` mengubah kategori menjadi kalimat + aktivitas 3D yang sudah ada (`sit`, `play`, `read`, `sing`, `lookaround`, `think`, `idle`) dengan `cause`/`result` yang jelas.
- **MediaProjection opsional:** analisis visual hanya mulai setelah dialog persetujuan Android; `ScreenCaptureService` adalah foreground service bertipe `mediaProjection`, mengambil satu frame per 8 detik hanya saat layar menyala, mengecilkan ke maks 720px, dan memakai ML Kit Image Labeling bundled. Label generik yang dikenali (buku, TV/game, gitar, peta, dll.) memicu komentar kontekstual; label yang gagal/ambig/sensitif diabaikan tanpa mengarang. Frame tidak ditulis ke file, tidak dikirim keluar, dan langsung didaur ulang dari memori.
- **Privacy Screen Awareness:** tombol `Jeda` menghentikan VirtualDisplay tanpa mematikan izin, tombol `Hentikan` memanggil `MediaProjection.stop()`; aplikasi pesan, email, bank, dan password manager tidak pernah dianalisis visual. Tidak ada OCR, tidak ada pembacaan isi pesan/password, tidak ada screenshot diam-diam. Tombol `👀 Screen Awareness` tersedia di MainActivity dan HUD overlay.

## Catatan

- Build APK dilakukan lewat GitHub Actions (Termux AGP build terkendala SDK/Build Tools).
- Karakter 3D sekarang memakai GLB `Kay_Mobile` (57 animasi); aksi overlay dipetakan ke clip animasi model-viewer.
- AI chat masih rule-based lokal; pengenalan makanan memakai ML Kit lokal, dengan jalur AI eksternal opsional. Foto **tidak pernah** dikirim otomatis tanpa konfirmasi, dan Hunger hanya naik jika AI benar-benar mengenali makanan (`RecognitionStatus.SUCCESS`).
- Fitur ini terinspirasi dari konsep companion virtual, bukan salinan aset/kode Moko AI.
- Perbaikan stabilitas 3D di HP: aset `hikari.glb` dioptimalkan 37,6 MB → 18,1 MB (WebP 512px, tanpa meshopt, 57 animasi tetap utuh), hardware acceleration diexplicitkan di manifest, `setLayerType(HARDWARE)` pada WebView dihapus, ada pengecekan WebGL lebih awal + retry sekali saat `webglcontextlost`, timeout loading diperpanjang ke 45 detik.
- **Penyebab fallback 2D setelah optimasi pertama:** GLB memakai `EXT_meshopt_compression`, tetapi decoder meshopt tidak diaktifkan secara default di model-viewer 3.5 → model gagal load dan memicu `on3DError`. Kompresi meshopt sudah dihapus (penghematannya hanya ~0,3 MB); model sekarang memakai `EXT_texture_webp` + `KHR_mesh_quantization` yang didukung native.
- WebView sekarang memakai `WebViewAssetLoader` dan memuat `https://appassets.androidplatform.net/assets/hikari3d.html`, sehingga `import('./model-viewer.min.js')` tidak lagi diblokir CORS `file://` dan tidak bergantung pada CDN.
- Perbaikan orientasi: node root `Sketchfab_model` di GLB punya rotasi `-90° X`; viewer asli Kay menambahkan `model.rotation.x = +90°` agar tegak. model-viewer tidak melakukan itu, jadi karakter tampak meringkuk/menghadap atas. Rotasi root kini dibuat identity sehingga model berdiri tegak menghadap kamera (`camera-orbit 0deg 75deg`).
- **Perbaikan glit saat disentuh:** penyebab utamanya adalah `cameraDistance` + `rotationX/Y` + `scaleY` yang diterapkan pada View yang memuat canvas WebGL, ditambah `restoreExpression()` yang dipanggil auto-walk tiap 45 ms. Sekarang container WebView tidak pernah di-transform/di-animasikan saat 3D aktif; ekspresi punya `expressionLockUntil` supaya tidak ditimpa loop.
- Idle micro-motion tidak lagi menimpa clip 3D; `setExpression()` dipanggil lewat `restoreExpression()` yang menghormati lock. Haptic memakai `VibratorManager` (API 31+), suara memakai `ToneGenerator` pendek.

## Langkah berikutnya (opsional)

- Riwayat chat dan quick reply.
- Pengaturan transparansi/interval decay.
- Integrasi AI API/LLM opsional.
- Integrasi voice ke LLM/AI eksternal opsional (sekarang memakai `RuleBasedBrain` lokal).