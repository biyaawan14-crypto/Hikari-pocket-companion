#!/data/data/com.termux/files/usr/bin/bash
# Server LLM lokal untuk Hikari Pocket Companion.
# Endpoint yang dipakai app: http://127.0.0.1:8080/v1/chat/completions
set -euo pipefail

MODEL=$(find "$HOME/.cache/huggingface/hub" \
  -path '*models--ggml-org--Qwen3-1.7B-GGUF/snapshots/*' \
  -name 'Qwen3-1.7B-Q4_K_M.gguf' 2>/dev/null | head -n 1)

if [ -z "$MODEL" ]; then
  echo "Model Qwen3-1.7B-Q4_K_M.gguf tidak ditemukan di cache HuggingFace." >&2
  exit 1
fi

if curl -sf http://127.0.0.1:8080/health >/dev/null 2>&1; then
  echo "Server Qwen sudah berjalan di http://127.0.0.1:8080"
  exit 0
fi

# Cegah Termux di-suspend saat server dijalankan di background.
termux-wake-lock 2>/dev/null || true

echo "Model : $MODEL"
echo "Server: http://127.0.0.1:8080  (Ctrl+C untuk berhenti)"
exec llama-server \
  -m "$MODEL" \
  --alias qwen3 \
  --host 127.0.0.1 \
  --port 8080 \
  -c 1024 \
  -t 6 \
  -fa on \
  --reasoning off \
  --no-ui
