# Status Progres

Pembaruan: 2026-11-28 (batch update)

## Selesai

- Fondasi proyek Android native Kotlin (minSdk 31, targetSdk 34).
- UI utama: izin overlay, izin notifikasi (Android 13+), start/stop companion.
- Overlay mengambang: karakter chibi vector, drag/geser, simpan posisi, tombol close, tombol chat, tombol animasi.
- Chat interaktif: `ChatInputActivity` (dialog) -> kirim pesan ke `OverlayService` -> balasan `RuleBasedBrain`.
- AI lokal rule-based: `CompanionBrain` interface + `RuleBasedBrain` (respons Indonesia sederhana, offline).
- Notifikasi foreground service dengan aksi hentikan.
- GitHub Actions workflow untuk build APK.

## Catatan

- Build di Termux penuh dengan AGP terkendala SDK/Build Tools; build APK dilakukan lewat GitHub Actions.
- Aset karakter saat ini vector placeholder buatan kode; bisa diganti PNG/SVG/animasi yang lebih bagus nanti.
- AI masih rule-based lokal; bisa di-upgrade ke API LLM dengan implementasi `CompanionBrain` baru.

## Langkah berikutnya (opsional)

- Ganti aset karakter dengan gambar chibi berkualitas tinggi.
- Tambah animasi idle/ekspresi lebih kaya.
- Tambah riwayat chat dan UI chat lebih lengkap.
- Tambah pengaturan ukuran/transparansi karakter.
- Integrasi AI API opsional.
