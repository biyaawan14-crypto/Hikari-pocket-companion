# Hikari Pocket Companion

Aplikasi AI companion Android native dengan karakter anime chibi 2D yang dapat tampil mengambang (overlay) di atas aplikasi lain.

## Status

Fondasi proyek dan skeleton fitur awal sudah dibuat. Build APK penuh di Termux masih terhalang validasi Android SDK/Build Tools AGP; proyek disiapkan agar bisa dibuild di Android Studio/PC/CI.

Lihat:
- `docs/STATUS.md` - progres terbaru, blocker, dan langkah berikutnya.
- `docs/IMPLEMENTATION_PLAN.md` - arsitektur dan rencana implementasi.
- `docs/BUILD_NOTES.md` - catatan build Termux/SDK.

## Target

- Platform: Android native (Kotlin)
- Minimum SDK: 31 (Android 12)
- Target SDK: 34
- Fokus: ringan, sederhana, kompatibel Android 12

## Fitur awal yang sudah disiapkan

- Skeleton Activity + izin overlay.
- Skeleton foreground service overlay.
- Overlay karakter sederhana dengan drag/tap.
- AI lokal rule-based (`CompanionBrain` + `RuleBasedBrain`) + AI Agent Termux untuk obrolan bebas (setup: `termux/README.md`).
- Workflow CI Android (`.github/workflows/android.yml`).
