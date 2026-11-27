# Catatan Build (Termux)

## Hasil percobaan otomatis

Toolchain yang berhasil dipasang di Termux:
- `openjdk-21` (runtime Java terpasang)
- `gradle 9.9.2`
- `aapt2`
- `apksigner`
- `d8`
- `android-tools` (adb)

Yang disiapkan secara manual untuk percobaan build:
- `~/android-sdk/platforms/android-34/android.jar` (diunduh sebagai percobaan; di luar folder proyek)
- `~/android-sdk/build-tools/34.0.0/` dengan symlink/placeholder ke tool Termux
- `local.properties` di proyek (gitignored) berisi `sdk.dir=/data/data/com.termux/files/home/android-sdk`

## Hasil build

Perintah yang dicoba:

```bash
cd ~/hikari-pocket-companion
export ANDROID_HOME=~/android-sdk
export ANDROID_SDK_ROOT=~/android-sdk
gradle :app:assembleDebug --no-daemon --stacktrace
```

Hasil: **gagal**. Error terakhir:

```text
Installed Build Tools revision 34.0.0 is corrupted. Remove and install again using the SDK Manager.
```

## Kesimpulan

- Toolchain dasar Java/Gradle/Android CLI tools bisa dipasang di Termux.
- Build APK Android native dengan AGP masih terhalang karena Android SDK/Build Tools resmi yang kompatibel dengan Termux/aarch64 tidak lengkap.
- Proyek kode sudah disiapkan agar dapat dibuild di lingkungan Android SDK standar.

## Cara build yang disarankan

### Android Studio / PC
1. Buka folder `hikari-pocket-companion`.
2. Pastikan Android SDK Platform 34 dan Build Tools 34.0.0 terpasang.
3. Jalankan build debug.

### GitHub Actions
Gunakan workflow: `.github/workflows/android.yml`.

### Verifikasi tool di Termux

```bash
java -version
gradle -v
aapt2 version
apksigner --version
d8 --version
adb version
```
