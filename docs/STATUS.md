# Status Progres

Pembaruan: 2026-11-28 (batch Moko-inspired)

## Selesai

- Fondasi proyek Android native Kotlin (minSdk 31, targetSdk 34).
- UI utama: izin overlay, izin notifikasi (Android 13+), start/stop companion.
- Overlay mengambang: karakter 3D via **WebView + model-viewer** (`assets/hikari.glb`, model Kay/Arknights Endfield CC BY 4.0 oleh Abcxyz51), drag/geser, simpan posisi, close, minimize/expand.
- **Animasi:** auto-walk bolak-balik di layar, lompat dengan efek pseudo-3D (rotationX/Y, squash/stretch), bobbing jalan; model 3D auto-rotate.
- **Status karakter (inspirasi companion virtual):** Hunger, Fun, Energy, Mood, Affection; decay berkala; tersimpan di SharedPreferences.
- **Interaksi:** Feed, Play, Rest, Chat, Jump, Walk toggle, tap karakter, komentar spontan berdasarkan status.
- **AI lokal state-aware:** `CompanionBrain` + `RuleBasedBrain` merespons berdasarkan status/riwayat; mudah diganti ke LLM.
- Notifikasi foreground service dengan aksi hentikan.
- GitHub Actions workflow untuk build APK.

## Catatan

- Build APK dilakukan lewat GitHub Actions (Termux AGP build terkendala SDK/Build Tools).
- Karakter 3D sekarang memakai GLB `Kay_Mobile` (57 animasi); aksi overlay dipetakan ke clip animasi model-viewer.
- AI masih rule-based lokal; belum ada kamera/food recognition seperti Moko asli.
- Fitur ini terinspirasi dari konsep companion virtual, bukan salinan aset/kode Moko AI.
- Perbaikan stabilitas 3D di HP: aset `hikari.glb` dioptimalkan 37,6 MB → 18,1 MB (WebP 512px, tanpa meshopt, 57 animasi tetap utuh), hardware acceleration diexplicitkan di manifest, `setLayerType(HARDWARE)` pada WebView dihapus, ada pengecekan WebGL lebih awal + retry sekali saat `webglcontextlost`, timeout loading diperpanjang ke 45 detik.
- **Penyebab fallback 2D setelah optimasi pertama:** GLB memakai `EXT_meshopt_compression`, tetapi decoder meshopt tidak diaktifkan secara default di model-viewer 3.5 → model gagal load dan memicu `on3DError`. Kompresi meshopt sudah dihapus (penghematannya hanya ~0,3 MB); model sekarang memakai `EXT_texture_webp` + `KHR_mesh_quantization` yang didukung native.
- WebView sekarang memakai `WebViewAssetLoader` dan memuat `https://appassets.androidplatform.net/assets/hikari3d.html`, sehingga `import('./model-viewer.min.js')` tidak lagi diblokir CORS `file://` dan tidak bergantung pada CDN.
- Perbaikan orientasi: node root `Sketchfab_model` di GLB punya rotasi `-90° X`; viewer asli Kay menambahkan `model.rotation.x = +90°` agar tegak. model-viewer tidak melakukan itu, jadi karakter tampak meringkuk/menghadap atas. Rotasi root kini dibuat identity sehingga model berdiri tegak menghadap kamera (`camera-orbit 0deg 75deg`).

## Langkah berikutnya (opsional)

- Ganti aset karakter dengan sprite/PNG ekspresif.
- Animasi lebih halus (blink, bounce, transisi).
- Riwayat chat dan quick reply.
- Pengaturan ukuran/transparansi/interval.
- Integrasi AI API/LLM opsional.