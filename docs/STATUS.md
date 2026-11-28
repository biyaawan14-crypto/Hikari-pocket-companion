# Status Progres

Pembaruan: 2026-11-28 (batch Moko-inspired)

## Selesai

- Fondasi proyek Android native Kotlin (minSdk 31, targetSdk 34).
- UI utama: izin overlay, izin notifikasi (Android 13+), start/stop companion.
- Overlay mengambang: karakter `hikaripocket.png`, drag/geser, simpan posisi, close, minimize/expand.
- **Animasi:** auto-walk bolak-balik di layar, lompat dengan efek pseudo-3D (rotationX/Y, squash/stretch), bobbing jalan.
- Aset `kawaii_avatar.glb` (CC-BY Miaru3d) tersimpan di `app/src/main/assets/` untuk integrasi 3D berikutnya.
- **Status karakter (inspirasi companion virtual):** Hunger, Fun, Energy, Mood, Affection; decay berkala; tersimpan di SharedPreferences.
- **Interaksi:** Feed, Play, Rest, Chat, Jump, Walk toggle, tap karakter, komentar spontan berdasarkan status.
- **AI lokal state-aware:** `CompanionBrain` + `RuleBasedBrain` merespons berdasarkan status/riwayat; mudah diganti ke LLM.
- Notifikasi foreground service dengan aksi hentikan.
- GitHub Actions workflow untuk build APK.

## Catatan

- Build APK dilakukan lewat GitHub Actions (Termux AGP build terkendala SDK/Build Tools).
- Aset karakter masih vector placeholder; bisa diganti PNG transparan/animasi lebih bagus.
- AI masih rule-based lokal; belum ada kamera/food recognition seperti Moko asli.
- Fitur ini terinspirasi dari konsep companion virtual, bukan salinan aset/kode Moko AI.

## Langkah berikutnya (opsional)

- Ganti aset karakter dengan sprite/PNG ekspresif.
- Animasi lebih halus (blink, bounce, transisi).
- Riwayat chat dan quick reply.
- Pengaturan ukuran/transparansi/interval.
- Integrasi AI API/LLM opsional.