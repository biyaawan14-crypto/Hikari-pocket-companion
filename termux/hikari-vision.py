"""Hikari Live vision: baca JSON dari stdin, kirim ke model vision lewat provider AI Agent.

Memakai konfigurasi AI Agent yang SUDAH ada (tidak membuat setup key baru):
  1. File konfigurasi yang dirujuk hikari-agent-chat.sh / ai-agent-chat.sh
     (baris PROVIDER=..., <PROVIDER>_API_KEY=..., *_URL=...).
  2. Cadangan: variabel lingkungan, ~/ai-agent/.env, file di ~/.config dan file tersembunyi di ~.
Key tidak pernah dicetak.

Opsional (env atau baris di ~/ai-agent/.env):
  HIKARI_VISION_PROVIDER  paksa provider (groq, gemini, openrouter, openai, custom)
  HIKARI_VISION_MODEL     model vision yang dipakai
  HIKARI_VISION_URL       endpoint chat/completions OpenAI-compatible

Uji di Termux:  python ~/ai-agent/hikari-vision.py --cek
"""
import glob
import json
import os
import re
import sys
import urllib.error
import urllib.request

HOME = os.path.expanduser("~")
AGENT_DIR = os.path.join(HOME, "ai-agent")
AGENT_SCRIPTS = ("hikari-agent-chat.sh", "ai-agent-chat.sh", "ai-agent-bubble.sh", "ai-agent")

# Endpoint OpenAI-compatible + model vision per provider.
PROVIDERS = {
    "groq": ("https://api.groq.com/openai/v1/chat/completions",
             ["meta-llama/llama-4-scout-17b-16e-instruct", "meta-llama/llama-4-maverick-17b-128e-instruct"]),
    "gemini": ("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
               ["gemini-2.5-flash", "gemini-2.0-flash", "gemini-flash-latest"]),
    "openrouter": ("https://openrouter.ai/api/v1/chat/completions",
                   ["google/gemini-2.5-flash", "google/gemini-2.0-flash-001", "meta-llama/llama-4-scout"]),
    "openai": ("https://api.openai.com/v1/chat/completions", ["gpt-4o-mini", "gpt-4.1-mini"]),
}
KEY_PREFIX = {"gsk_": "groq", "AIza": "gemini", "sk-or-": "openrouter"}

LINE = re.compile(r"^\s*(?:export\s+|declare\s+-x\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$")
PATH_REF = re.compile(r"""(?:\$HOME|\$\{HOME\}|~)(/[A-Za-z0-9._/-]+)""")


def clean_value(value):
    value = value.strip()
    if value[:1] in ("'", '"'):
        q = value[0]
        end = value.find(q, 1)
        value = value[1:end] if end > 0 else value[1:]
    else:
        value = value.split(" #")[0].strip()
    return value


def parse_file(path, values, source):
    try:
        if os.path.getsize(path) > 500_000:
            return
        with open(path, encoding="utf-8", errors="ignore") as fh:
            for line in fh:
                m = LINE.match(line)
                if not m:
                    continue
                key, value = m.group(1), clean_value(m.group(2))
                if not value or value.startswith("$") or value.startswith("("):
                    continue
                if key not in values:
                    values[key] = value
                    source[key] = path
    except OSError:
        pass


def agent_config_files():
    """File yang dirujuk script AI Agent (misal $HOME/.config/ai-agent/config)."""
    files = []
    for name in AGENT_SCRIPTS:
        script = os.path.join(AGENT_DIR, name)
        try:
            with open(script, encoding="utf-8", errors="ignore") as fh:
                text = fh.read()
        except OSError:
            continue
        for rel in PATH_REF.findall(text):
            path = HOME + rel.rstrip("/.")
            if os.path.isfile(path) and not path.endswith((".sh", ".py", ".md", ".log", ".json")):
                files.append(path)
            elif os.path.isdir(path) and path != HOME:
                files += [f for f in glob.glob(os.path.join(path, "*")) if os.path.isfile(f)]
    return list(dict.fromkeys(files))


def fallback_files():
    files = [os.path.join(AGENT_DIR, ".env"), os.path.join(AGENT_DIR, "hikari.env")]
    files += sorted(glob.glob(os.path.join(AGENT_DIR, "*.env")))
    for root in (os.path.join(HOME, ".config"), os.path.join(HOME, ".local", "share")):
        for dirpath, dirnames, filenames in os.walk(root):
            if dirpath[len(root):].count(os.sep) >= 2:
                dirnames[:] = []
            files += [os.path.join(dirpath, f) for f in filenames]
    files += glob.glob(os.path.join(HOME, ".*"))
    return [f for f in dict.fromkeys(files) if os.path.isfile(f)]


def load_config():
    values, source = {}, {}
    for key in os.environ:
        if key.endswith("_API_KEY") or key.startswith("HIKARI_VISION_") or key == "PROVIDER":
            values[key] = os.environ[key]
            source[key] = "env"
    for path in agent_config_files():
        parse_file(path, values, source)
    if not any(k.endswith("_API_KEY") for k in values):
        for path in fallback_files():
            parse_file(path, values, source)
    return values, source


def provider_from_key(key):
    for prefix, provider in KEY_PREFIX.items():
        if key.startswith(prefix):
            return provider
    return None


def candidates(values):
    """Daftar (provider, url, [model], key, nama_var) yang akan dicoba, urut prioritas."""
    keys = {k: v for k, v in values.items() if k.endswith("_API_KEY") and len(v) >= 16}
    chosen = (values.get("HIKARI_VISION_PROVIDER") or values.get("PROVIDER") or "").lower()
    out = []

    def add(provider, var):
        key = keys.get(var)
        if not key:
            return
        provider = provider or provider_from_key(key) or ""
        if provider in PROVIDERS:
            url, models = PROVIDERS[provider]
        elif provider == "custom" or values.get("CUSTOM_URL"):
            url = values.get("CUSTOM_URL", "")
            if url and not url.rstrip("/").endswith("chat/completions"):
                url = url.rstrip("/") + "/chat/completions"
            models = [m for m in (values.get("CUSTOM_MODEL"), values.get("MODEL")) if m]
            provider = "custom"
        else:
            return
        url = values.get("HIKARI_VISION_URL") or url
        first = values.get("HIKARI_VISION_MODEL")
        if first:
            models = [first] + [m for m in models if m != first]
        if url and models and all(c[4] != var for c in out):
            out.append((provider, url, models, key, var))

    if chosen:
        add(chosen, chosen.upper() + "_API_KEY")
    for var in sorted(keys):
        base = var[: -len("_API_KEY")].lower()
        add(base if base in PROVIDERS or base == "custom" else None, var)
    return out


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
    return (data["choices"][0]["message"]["content"] or "").strip()


def short(path):
    return path.replace(HOME, "~") if path != "env" else "variabel lingkungan"


def main():
    values, source = load_config()
    options = candidates(values)

    if "--cek" in sys.argv:
        if not options:
            print("key AI Agent TIDAK ditemukan.")
            print("file konfigurasi yang dicek:", ", ".join(short(p) for p in agent_config_files()) or "(tidak ada)")
            print("provider di konfigurasi:", values.get("PROVIDER", "(tidak terbaca)"))
            return 3
        for provider, url, models, _key, var in options:
            print(f"siap: {provider} ({var} dari {short(source.get(var, '?'))})")
            print(f"      model: {', '.join(models)}")
        return 0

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
    if not options:
        print("Key AI Agent tidak ditemukan (cek: python ~/ai-agent/hikari-vision.py --cek)", file=sys.stderr)
        return 3

    last_error = "tidak ada model vision yang bisa dipakai"
    for provider, url, models, key, _var in options:
        for model in models:
            try:
                answer = call(url, key, model, prompt, image)
                if answer:
                    print(answer)
                    return 0
                last_error = f"{provider}/{model}: jawaban kosong"
            except urllib.error.HTTPError as e:
                detail = e.read().decode("utf-8", "replace")[:200]
                last_error = f"HTTP {e.code} {provider}/{model}: {detail}"
                if e.code in (401, 403):
                    break  # key ditolak provider ini: coba provider lain
            except Exception as e:
                last_error = f"{provider}: gagal terhubung ({e})"
                break
    print(last_error, file=sys.stderr)
    return 4


if __name__ == "__main__":
    sys.exit(main())
