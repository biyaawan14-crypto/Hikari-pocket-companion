# Setup AI Agent Termux untuk Hikari

Alur: Hikari → `RUN_COMMAND` → `~/ai-agent/hikari-bridge.sh` → `~/ai-agent/hikari-agent-chat.sh`
→ provider AI (Groq/dll, konfigurasi di Termux) → stdout → Hikari.

## Langkah di HP

1. Termux (dari F-Droid/GitHub, bukan Play Store) sudah terpasang.
2. Izinkan aplikasi lain menjalankan perintah:
   ```bash
   mkdir -p ~/.termux
   grep -q '^allow-external-apps' ~/.termux/termux.properties 2>/dev/null \
     || echo 'allow-external-apps=true' >> ~/.termux/termux.properties
   termux-reload-settings
   ```
3. Pasang script:
   ```bash
   mkdir -p ~/ai-agent
   cp hikari-bridge.sh ~/ai-agent/ && chmod +x ~/ai-agent/hikari-bridge.sh
   # hikari-agent-chat.sh: baca prompt dari stdin, cetak jawaban ke stdout.
   chmod +x ~/ai-agent/hikari-agent-chat.sh
   ```
4. Uji langsung di Termux:
   ```bash
   echo "Balas satu kalimat: halo" | ~/ai-agent/hikari-bridge.sh
   ```
5. Di aplikasi Hikari: tekan **Izinkan AI Termux** di layar utama (atau setujui dialog
   saat pertama kali chat), lalu ⚙ → **🔌 Tes koneksi AI**.

Kalau ditolak permanen: Info Aplikasi Hikari → Izin → "Jalankan perintah di Termux" → Izinkan.

## Catatan

- `hikari-bridge.sh` di folder ini adalah **template**. Kalau script di HP berbeda dan sudah
  jalan, salin versi HP ke sini (`cp ~/ai-agent/*.sh <repo>/termux/`) supaya tidak hilang
  saat HP direset. Jangan commit API key — simpan key di file terpisah di Termux.
- `start-qwen-server.sh` (root repo) adalah cara lama (llama-server lokal), tidak dipakai
  aplikasi lagi; boleh dipakai sendiri oleh `hikari-agent-chat.sh` kalau mau offline.
