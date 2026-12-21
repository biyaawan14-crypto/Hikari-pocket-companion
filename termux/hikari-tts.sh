#!/data/data/com.termux/files/usr/bin/bash
# Suara Hikari: Edge TTS (id-ID-GadisNeural) -> MP3 base64 di STDOUT.
# Salin ke ~/ai-agent/hikari-tts.sh lalu chmod +x.
#
# Kontrak dengan aplikasi (EdgeTtsClient.kt):
#   argumen : VOICE PITCH RATE   contoh: id-ID-GadisNeural +35Hz +8%
#   STDIN   : teks yang dibacakan (Hikari memotongnya maks ~120 huruf)
#   STDOUT  : MP3 dalam base64 satu baris, tanpa log
#   exit 3  : edge-tts belum terpasang  (pip install edge-tts)
# Butuh internet (layanan suara Microsoft Edge). Tidak memakai API key.
set -euo pipefail

VOICE="${1:-id-ID-GadisNeural}"
PITCH="${2:-+0Hz}"
RATE="${3:-+0%}"

[[ "$VOICE" =~ ^[a-zA-Z]{2,3}-[a-zA-Z]{2}-[A-Za-z]+Neural$ ]] || { echo "voice tidak valid" >&2; exit 2; }
[[ "$PITCH" =~ ^[+-][0-9]{1,3}Hz$ ]] || { echo "pitch tidak valid" >&2; exit 2; }
[[ "$RATE" =~ ^[+-][0-9]{1,3}%$ ]] || { echo "rate tidak valid" >&2; exit 2; }

if ! command -v edge-tts >/dev/null 2>&1; then
  echo "edge-tts belum terpasang: pip install edge-tts" >&2
  exit 3
fi

tmp="$(mktemp -d "${TMPDIR:-/data/data/com.termux/files/usr/tmp}/hikari-tts.XXXXXX")"
trap 'rm -rf "$tmp"' EXIT

head -c 2000 > "$tmp/in.txt"
if [ ! -s "$tmp/in.txt" ]; then
  echo "teks kosong" >&2
  exit 2
fi

timeout 20 edge-tts --voice "$VOICE" --pitch="$PITCH" --rate="$RATE" \
  --file "$tmp/in.txt" --write-media "$tmp/out.mp3" >/dev/null 2>"$tmp/err.txt" || {
  cat "$tmp/err.txt" >&2
  exit 4
}
base64 -w0 "$tmp/out.mp3"
