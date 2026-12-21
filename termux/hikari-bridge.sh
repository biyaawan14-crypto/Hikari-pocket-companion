#!/data/data/com.termux/files/usr/bin/bash
# TEMPLATE jembatan Hikari -> AI Agent Termux.
# Salin ke ~/ai-agent/hikari-bridge.sh (kalau versi di HP sudah jalan, salin
# versi HP ke folder ini supaya tersimpan di repo).
#
# Kontrak dengan aplikasi Hikari (TermuxAgentBridge.kt):
#  - Prompt lengkap (persona + status + riwayat) datang lewat STDIN.
#  - Jawaban final ditulis ke STDOUT (teks saja, tanpa log).
#  - Log/error ke STDERR; exit code != 0 berarti gagal -> Hikari pakai otak lokal.
#  - Hikari menunggu maksimal ~45 detik.
set -euo pipefail

AGENT="$HOME/ai-agent/hikari-agent-chat.sh"

prompt="$(cat)"
if [ -z "${prompt//[[:space:]]/}" ]; then
  echo "Prompt kosong" >&2
  exit 2
fi
if [ ! -x "$AGENT" ]; then
  echo "Tidak ditemukan / tidak executable: $AGENT" >&2
  exit 3
fi

# timeout 40 detik supaya selesai sebelum Hikari berhenti menunggu.
printf '%s' "$prompt" | timeout 40 "$AGENT"
