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

## Suara Gadis (Edge TTS)

Hikari membacakan balasan dengan suara `id-ID-GadisNeural` lewat Termux (butuh internet,
tanpa API key). Kalau gagal, otomatis pakai suara bawaan HP.

```bash
pkg install python
pip install edge-tts
cp hikari-tts.sh ~/ai-agent/ && chmod +x ~/ai-agent/hikari-tts.sh
# uji: harus mencetak teks base64 panjang
echo "Halo, aku Hikari" | ~/ai-agent/hikari-tts.sh id-ID-GadisNeural +35Hz +8% | head -c 80; echo
```

Di aplikasi: **Pengaturan → Suara Hikari → Coba suara**. Gaya (Imut/Ceria/Lembut/Normal) dan
nada tambahan diatur di sana.

## Bagikan Layar Live (vision)

Saat Live aktif, pertanyaan + gambar layar dikirim ke `~/ai-agent/hikari-vision.sh`, yang
memakai API key yang **sudah ada** untuk AI Agent (`GROQ_API_KEY` di env atau
`~/ai-agent/.env`). Key tidak pernah dicetak dan tidak disimpan di aplikasi Hikari.

```bash
cp hikari-vision.sh hikari-vision.py ~/ai-agent/ && chmod +x ~/ai-agent/hikari-vision.sh
```

Cek apakah key & model terbaca (key tidak ditampilkan):

```bash
python ~/ai-agent/hikari-vision.py --cek
```

Opsional di `~/ai-agent/.env`: `HIKARI_VISION_MODEL=...` (model vision lain),
`HIKARI_VISION_URL=...` dan `HIKARI_VISION_KEY_VAR=...` untuk provider OpenAI-compatible lain.

Aplikasi sensitif (bank, dompet, password, chat pribadi) tidak pernah ditangkap; Live mati
sendiri saat layar mati atau 10 menit tidak dipakai.

## Mode Asisten (tugas di HP)

Pesan berupa tugas (mis. "cek sisa penyimpanan", "buat file catatan.txt di Download",
"tugas: rapikan folder Download") dikirim ke AI Agent ASLI (`ai-agent-chat.sh`, punya `run_bash`).
Obrolan biasa tetap lewat `hikari-agent-chat.sh` (tanpa alat).

```bash
cp hikari-task.sh ~/ai-agent/ && chmod +x ~/ai-agent/hikari-task.sh
```

- Hanya jalan bila konfirmasi perintah berisiko AI Agent MENYALA: buka `ai-agent-chat.sh`,
  ketik `/confirm on`. Kalau mati, Hikari menolak mengerjakan tugas.
- Perintah berisiko butuh jawaban y/N di terminal, jadi tidak pernah jalan dari bubble. Hikari
  menawarkan "buka di Termux"; jawab sendiri di sana. (Termux perlu izin "tampil di atas
  aplikasi lain" untuk membuka layarnya dari Hikari.)
- `hikari-task.sh` tidak membaca API key; dari config hanya baris `BASH_CONFIRM`.

## Catatan

- `hikari-bridge.sh` di folder ini adalah **template**. Kalau script di HP berbeda dan sudah
  jalan, salin versi HP ke sini (`cp ~/ai-agent/*.sh <repo>/termux/`) supaya tidak hilang
  saat HP direset. Jangan commit API key — simpan key di file terpisah di Termux.
- `start-qwen-server.sh` (root repo) adalah cara lama (llama-server lokal), tidak dipakai
  aplikasi lagi; boleh dipakai sendiri oleh `hikari-agent-chat.sh` kalau mau offline.
