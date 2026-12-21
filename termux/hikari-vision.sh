#!/data/data/com.termux/files/usr/bin/bash
# Bagikan Layar Live: pertanyaan + gambar layar -> model vision -> jawaban teks.
# Salin hikari-vision.sh dan hikari-vision.py ke ~/ai-agent/ lalu chmod +x hikari-vision.sh.
#
# Kontrak dengan aplikasi (HybridBrain.askAboutScreen):
#   STDIN  : JSON {"prompt": "...", "image_b64": "<jpeg base64>"}
#   STDOUT : jawaban Hikari (teks saja)
#   exit 3 : python / script python tidak ditemukan
set -euo pipefail

PY="$HOME/ai-agent/hikari-vision.py"
command -v python >/dev/null 2>&1 || { echo "python belum terpasang: pkg install python" >&2; exit 3; }
[ -f "$PY" ] || { echo "Tidak ditemukan: $PY" >&2; exit 3; }

timeout 45 python "$PY"
