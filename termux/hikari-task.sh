#!/data/data/com.termux/files/usr/bin/bash
# Mode Asisten Hikari: tugas dari bar chat -> AI Agent ASLI (ai-agent-chat.sh, dengan run_bash).
# Salin ke ~/ai-agent/hikari-task.sh lalu chmod +x.
#
# Kontrak dengan aplikasi (AssistantTask.kt):
#   STDIN  : teks tugas dari User.
#   STDOUT : transkrip AI Agent (baris "$ perintah", keluaran, lalu jawaban "🤖 ...").
#   Baris penanda (exit 0):
#     HIKARI_CONFIRM_OFF  -> konfirmasi perintah berisiko AI Agent sedang mati; tugas TIDAK dijalankan.
#     HIKARI_NEEDS_TERMUX -> AI Agent minta persetujuan (y/N) yang hanya bisa dijawab di terminal.
#   exit 3 : ai-agent-chat.sh tidak ditemukan.
#
# Keamanan:
#   - Script ini TIDAK membaca API key; dari config hanya baris BASH_CONFIRM yang dibaca.
#   - Tidak mengubah konfigurasi AI Agent. Konfirmasi tetap urusan ai-agent-chat.sh.
#   - Dijalankan tanpa terminal: pertanyaan "[y/N]" AI Agent tidak bisa dijawab, jadi perintah
#     berisiko tidak jalan; aplikasi lalu menawarkan membuka tugas di Termux.
set -uo pipefail

AGENT="$HOME/ai-agent/ai-agent-chat.sh"
CONFIG="$HOME/.config/ai-agent/config"
# Catatan diagnosa (tanpa key): ~/.cache/hikari-task.log, 200 baris terakhir.
LOG="$HOME/.cache/hikari-task.log"
mkdir -p "$HOME/.cache"
log() { printf '%s %s\n' "$(date +%H:%M:%S)" "$*" >> "$LOG"; tail -n 200 "$LOG" > "$LOG.tmp" 2>/dev/null && mv "$LOG.tmp" "$LOG"; }
log "mulai (pid $$, tty: $(tty -s 2>/dev/null && tty || echo tidak ada))"

task="$(cat)"
log "tugas diterima: ${#task} huruf"
if [ -z "${task//[[:space:]]/}" ]; then
  echo "Tugas kosong" >&2
  exit 2
fi
if [ ! -f "$AGENT" ]; then
  echo "Tidak ditemukan: $AGENT" >&2
  exit 3
fi

confirm="$(grep -E '^BASH_CONFIRM=' "$CONFIG" 2>/dev/null | tail -n 1 | cut -d= -f2- | tr -d "\"' \r")"
log "BASH_CONFIRM=${confirm:-kosong}"
if [ "$confirm" != "1" ]; then
  log "berhenti: konfirmasi mati"
  echo "HIKARI_CONFIRM_OFF"
  exit 0
fi

log "menjalankan AI Agent..."
out="$(timeout 110 bash "$AGENT" --no-menu "$task" </dev/null 2>&1)"
code=$?
log "AI Agent selesai: exit $code, ${#out} huruf keluaran"
# Buang kode warna terminal bila ada.
out="$(printf '%s' "$out" | sed -E 's/\x1B\[[0-9;]*[A-Za-z]//g')"

if printf '%s' "$out" | grep -qE '/dev/tty|risky command|unbound variable'; then
  echo "HIKARI_NEEDS_TERMUX"
fi
printf '%s\n' "$out"
if [ "$code" = 124 ]; then
  echo "(AI Agent berhenti: lebih dari 110 detik)"
fi
log "selesai, hasil dikirim ke Hikari"
exit 0
