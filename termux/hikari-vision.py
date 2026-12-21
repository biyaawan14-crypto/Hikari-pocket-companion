"""Hikari Live vision: baca JSON dari stdin, kirim ke model vision OpenAI-compatible.

Memakai API key yang SUDAH ada untuk AI Agent (tidak membuat setup key baru). Dicari di:
  - variabel lingkungan, lalu
  - ~/ai-agent/.env, ~/ai-agent/hikari.env, file *.env / *.sh lain di ~/ai-agent,
    ~/.bashrc, ~/.profile (baris NAMA=... atau export NAMA=...)
Key tidak pernah dicetak.

Opsional (env atau ~/ai-agent/.env):
  HIKARI_VISION_URL     default https://api.groq.com/openai/v1/chat/completions
  HIKARI_VISION_MODEL   model utama; bila ditolak, dicoba model cadangan
  HIKARI_VISION_KEY_VAR nama variabel key, default GROQ_API_KEY

Uji di Termux:  python ~/ai-agent/hikari-vision.py --cek
"""
import glob
import json
import os
import re
import sys
import urllib.error
import urllib.request

AGENT_DIR = os.path.expanduser("~/ai-agent")
DEFAULT_MODELS = [
    "meta-llama/llama-4-scout-17b-16e-instruct",
    "meta-llama/llama-4-maverick-17b-128e-instruct",
]
LINE = re.compile(r"^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$")


def candidate_files():
    files = [os.path.join(AGENT_DIR, ".env"), os.path.join(AGENT_DIR, "hikari.env")]
    files += sorted(glob.glob(os.path.join(AGENT_DIR, "*.env")))
    files += sorted(glob.glob(os.path.join(AGENT_DIR, "*.sh")))
    files += [os.path.expanduser(p) for p in ("~/.bashrc", "~/.profile", "~/.bash_profile")]
    seen, out = set(), []
    for f in files:
        if f not in seen and os.path.isfile(f):
            seen.add(f)
            out.append(f)
    return out


def load_env():
    values = {}
    for path in candidate_files():
        try:
            with open(path, encoding="utf-8", errors="ignore") as fh:
                for line in fh:
                    m = LINE.match(line)
                    if not m:
                        continue
                    key, value = m.group(1), m.group(2).strip()
                    value = value.split(" #")[0].strip().strip('"').strip("'")
                    # Abaikan referensi seperti $VAR / $(...) — bukan nilai asli.
                    if not value or value.startswith("$"):
                        continue
                    values.setdefault(key, value)
        except OSError:
            pass
    return values


# Key Groq selalu diawali "gsk_"; juga kenali pola api_key di file .json/.py/.yaml.
GSK = re.compile(r"gsk_[A-Za-z0-9]{20,}")
ASSIGN = re.compile(
    r"""(?i)(?:groq[_-]?api[_-]?key|api[_-]?key)["']?\s*[:=]\s*["']([^"'\s,}]{16,})["']?"""
)
TEXT_EXT = (".env", ".sh", ".py", ".json", ".yaml", ".yml", ".toml", ".conf", ".cfg", ".ini", ".txt", "")


def scan_for_key():
    """Cari key di folder AI Agent (dan ~/.config). Mengembalikan (key, nama_file) — key tidak dicetak."""
    roots = [AGENT_DIR, os.path.expanduser("~/.config")]
    files = []
    for root in roots:
        if not os.path.isdir(root):
            continue
        for dirpath, dirnames, filenames in os.walk(root):
            depth = dirpath[len(root):].count(os.sep)
            dirnames[:] = [d for d in dirnames if d not in ("node_modules", ".git", "__pycache__", "venv", ".venv")]
            if depth >= 3:
                dirnames[:] = []
            for name in filenames:
                if os.path.splitext(name)[1].lower() in TEXT_EXT:
                    files.append(os.path.join(dirpath, name))
    files += [os.path.expanduser(p) for p in ("~/.bashrc", "~/.profile", "~/.bash_profile")]
    fallback = None
    for path in files:
        try:
            if os.path.getsize(path) > 1_000_000:
                continue
            with open(path, encoding="utf-8", errors="ignore") as fh:
                text = fh.read()
        except OSError:
            continue
        m = GSK.search(text)
        if m:
            return m.group(0), path
        if fallback is None:
            m = ASSIGN.search(text)
            if m and not m.group(1).startswith("$"):
                fallback = (m.group(1), path)
    return fallback or ("", "")


def setting(env_file, name, default=""):
    return os.environ.get(name) or env_file.get(name) or default


def call(url, api_key, model, prompt, image):
    body = {
        "model": model,
        "temperature": 0.7,
        "max_tokens": 220,
        "messages": [{
            "role": "user",
            "content": [
                {"type": "text", "text": prompt},
                {"type": "image_url", "image_url": {"url": "data:image/jpeg;base64," + image}},
            ],
        }],
    }
    request = urllib.request.Request(
        url,
        data=json.dumps(body).encode("utf-8"),
        headers={"Content-Type": "application/json", "Authorization": "Bearer " + api_key},
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=35) as response:
        data = json.load(response)
    return data["choices"][0]["message"]["content"].strip()


def main():
    env_file = load_env()
    key_var = setting(env_file, "HIKARI_VISION_KEY_VAR", "GROQ_API_KEY")
    api_key = setting(env_file, key_var)
    key_source = "env / .env" if api_key else ""
    if not api_key:
        api_key, key_source = scan_for_key()
    url = setting(env_file, "HIKARI_VISION_URL", "https://api.groq.com/openai/v1/chat/completions")
    first = setting(env_file, "HIKARI_VISION_MODEL")
    models = ([first] if first else []) + [m for m in DEFAULT_MODELS if m != first]

    if "--cek" in sys.argv:
        if api_key:
            print("key ditemukan di:", key_source.replace(os.path.expanduser("~"), "~"))
        else:
            print("key TIDAK ditemukan di ~/ai-agent, ~/.config, ~/.bashrc")
        print("url", url)
        print("model", ", ".join(models))
        return 0 if api_key else 3

    try:
        payload = json.load(sys.stdin)
    except Exception:
        print("Input JSON tidak valid (gambar terpotong?)", file=sys.stderr)
        return 2
    prompt = str(payload.get("prompt", "")).strip()
    image = str(payload.get("image_b64", "")).strip()
    if not prompt or not image:
        print("prompt / gambar kosong", file=sys.stderr)
        return 2
    if not api_key:
        print(f"{key_var} tidak ditemukan (cek: python ~/ai-agent/hikari-vision.py --cek)", file=sys.stderr)
        return 3

    last_error = "tidak ada model yang bisa dipakai"
    for model in models:
        try:
            answer = call(url, api_key, model, prompt, image)
            if answer:
                print(answer)
                return 0
            last_error = f"{model}: jawaban kosong"
        except urllib.error.HTTPError as e:
            detail = e.read().decode("utf-8", "replace")[:200]
            last_error = f"HTTP {e.code} ({model}): {detail}"
            # Model ditolak / tidak ada -> coba cadangan; error lain (key, limit) -> berhenti.
            if e.code not in (400, 404, 422) and "model" not in detail.lower():
                break
        except Exception as e:
            last_error = f"Gagal menghubungi model vision: {e}"
            break
    print(last_error, file=sys.stderr)
    return 4


if __name__ == "__main__":
    sys.exit(main())
