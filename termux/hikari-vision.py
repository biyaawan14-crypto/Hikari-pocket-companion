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

Uji di Termux:  python ~/ai-agent/hikari-vision.py --cek   (key terbaca?)
                python ~/ai-agent/hikari-vision.py --tes   (kirim gambar contoh ke AI)
"""
import glob
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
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


VISION_HINT = re.compile(r"(?i)(vision|vl\b|-vl|4o|gpt-4\.1|gpt-5|gemini|llama-4|scout|maverick|claude|pixtral|"
                         r"qwen.*vl|glm-4\.?5?v|omni|multimodal|gemma-3|llava|kimi.*vl|image)")
NOT_CHAT = re.compile(r"(?i)(whisper|tts|guard|embed|audio|transcri|moderation|playai|orpheus|compound|safeguard)")
CACHE_FILE = os.path.join(HOME, ".cache", "hikari-vision-model")


def cached_model():
    try:
        with open(CACHE_FILE, encoding="utf-8") as fh:
            return fh.read().strip()
    except OSError:
        return ""


def remember_model(model):
    try:
        os.makedirs(os.path.dirname(CACHE_FILE), exist_ok=True)
        with open(CACHE_FILE, "w", encoding="utf-8") as fh:
            fh.write(model)
    except OSError:
        pass


def forget_model():
    try:
        os.remove(CACHE_FILE)
    except OSError:
        pass


def rank_models(ids):
    """Model yang kemungkinan bisa melihat gambar duluan; model non-chat dibuang."""
    ids = [m for m in ids if not NOT_CHAT.search(m)]
    return [m for m in ids if VISION_HINT.search(m)] + [m for m in ids if not VISION_HINT.search(m)]


def active_provider(values):
    """Provider yang sedang dipakai AI Agent (AI_PROVIDER di konfigurasinya)."""
    return (values.get("HIKARI_VISION_PROVIDER") or values.get("AI_PROVIDER")
            or values.get("PROVIDER") or "").lower()


MODEL_LIST_INFO = {}


def list_models(url, api_key):
    """Ambil daftar model dari endpoint /models (OpenAI-compatible); kosong bila gagal."""
    base = url.rstrip("/")
    if base.endswith("/chat/completions"):
        base = base[: -len("/chat/completions")]
    try:
        data = call_curl(base + "/models", api_key, None)
        ids = [str(m.get("id")) for m in data.get("data", []) if m.get("id")]
        MODEL_LIST_INFO[base] = f"{len(ids)} model di akun"
        return ids
    except urllib.error.HTTPError as e:
        MODEL_LIST_INFO[base] = f"daftar model gagal: HTTP {e.code}"
    except Exception as e:
        MODEL_LIST_INFO[base] = f"daftar model gagal: {e}"
    return []


def candidates(values, discover=True):
    """Daftar (provider, url, [model], key, nama_var) yang akan dicoba, urut prioritas.
    Provider aktif AI Agent selalu dicoba duluan."""
    keys = {k: v for k, v in values.items() if k.endswith("_API_KEY") and len(v) >= 8}
    chosen = active_provider(values)
    base_url = values.get("CUSTOM_URL") or values.get("AI_BASE_URL") or ""
    out = []

    def add(provider, var):
        key = keys.get(var)
        if not key:
            return
        provider = provider or provider_from_key(key) or ""
        own_model = values.get(provider.upper() + "_MODEL") or (
            values.get("AI_MODEL") or values.get("MODEL") if provider == chosen else None)
        if provider in PROVIDERS:
            url, models = PROVIDERS[provider]
            models = list(models)
            if discover:
                # Model berubah-ubah di provider: pakai daftar model akun ini bila bisa diambil.
                live = rank_models(list_models(url, key))
                if live:
                    models = [m for m in live if m in models] + [m for m in live if m not in models]
                    models = models[:8]
        elif provider == "deepseek":
            return  # DeepSeek belum bisa membaca gambar
        elif provider == "custom" or (provider == chosen and base_url):
            url = base_url
            if not url:
                return
            if not url.rstrip("/").endswith("chat/completions"):
                url = url.rstrip("/") + "/chat/completions"
            models = []
            if discover:
                ids = list_models(url, key)
                models = rank_models(ids)[:8]
            provider = provider or "custom"
        else:
            return
        if own_model and VISION_HINT.search(own_model):
            models = [own_model] + [m for m in models if m != own_model]
        url = values.get("HIKARI_VISION_URL") or url
        remembered = cached_model()
        if remembered in models:
            models = [remembered] + [m for m in models if m != remembered]
        first = values.get("HIKARI_VISION_MODEL")
        if first:
            models = [first] + [m for m in models if m != first]
        if url and models and all(c[4] != var for c in out):
            out.append((provider, url, models, key, var))

    if chosen:
        add(chosen, chosen.upper() + "_API_KEY")
        if chosen == "custom" and not out:
            for var in keys:
                if var not in ("GROQ_API_KEY", "GEMINI_API_KEY", "OPENROUTER_API_KEY", "OPENAI_API_KEY",
                               "DEEPSEEK_API_KEY", "CLAUDE_API_KEY", "ELEVENLABS_API_KEY"):
                    add("custom", var)
    for var in sorted(keys):
        base = var[: -len("_API_KEY")].lower()
        add(base if base in PROVIDERS or base == "custom" else None, var)
    return out


def call_curl(url, api_key, payload):
    """POST JSON lewat curl. Key ditulis ke file sementara (izin 600), bukan argumen perintah."""
    fd, header_file = tempfile.mkstemp(prefix="hikari-vision-", suffix=".h")
    try:
        with os.fdopen(fd, "w") as fh:
            fh.write("Authorization: Bearer " + api_key + "\n")
            fh.write("Content-Type: application/json\n")
        os.chmod(header_file, 0o600)
        cmd = ["curl", "-sS", "--max-time", "35", url, "-H", "@" + header_file, "-w", "\n%{http_code}"]
        if payload is not None:
            cmd += ["-X", "POST", "--data-binary", "@-"]
        proc = subprocess.run(cmd, input=payload or b"", capture_output=True, timeout=40)
    finally:
        try:
            os.remove(header_file)
        except OSError:
            pass
    out = proc.stdout.decode("utf-8", "replace")
    if proc.returncode != 0:
        raise RuntimeError("curl gagal: " + proc.stderr.decode("utf-8", "replace").strip()[:160])
    body_text, _, code_text = out.rpartition("\n")
    code = int(code_text) if code_text.strip().isdigit() else 0
    if code >= 400 or code == 0:
        raise urllib.error.HTTPError(url, code, "HTTP error", None, io.BytesIO(body_text.encode("utf-8")))
    return json.loads(body_text)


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
    payload = json.dumps(body).encode("utf-8")
    # Cloudflare di Groq dkk menolak koneksi Python (error 1010), tapi menerima curl —
    # sama seperti AI Agent. Jadi kirim lewat curl; urllib hanya cadangan bila curl tidak ada.
    if shutil.which("curl"):
        data = call_curl(url, api_key, payload)
    else:
        request = urllib.request.Request(
            url,
            data=payload,
            headers={
                "Content-Type": "application/json",
                "Authorization": "Bearer " + api_key,
                "User-Agent": "curl/8.11.1",
            },
            method="POST",
        )
        with urllib.request.urlopen(request, timeout=35) as response:
            data = json.load(response)
    text = data["choices"][0]["message"].get("content") or ""
    # Model "berpikir" (Qwen dkk) bisa menyertakan <think>...</think>: jangan ikut dibacakan.
    text = re.sub(r"(?s)<think>.*?</think>", "", text)
    text = re.sub(r"(?s)^.*</think>", "", text)
    return text.strip()


# Gambar contoh 96x96: lingkaran merah di latar putih.
TEST_IMAGE = "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAoHBwgHBgoICAgLCgoLDhgQDg0NDh0VFhEYIx8lJCIfIiEmKzcvJik0KSEiMEExNDk7Pj4+JS5ESUM8SDc9Pjv/2wBDAQoLCw4NDhwQEBw7KCIoOzs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozs7Ozv/wAARCABgAGADASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwD2aiiigAooooAKKKKACiiigAooooAKKKKACiiigApskiRRtJI6oiAszMcBQOpJokkSKNpJHVEQFmZjgKB1JNeWeMPGD63IbKyZk09DyehnI7n29B+J5wBlUqKmrs7cFgqmKqcsdurOj1n4i2Nm0sGnQtdzISokJAi6dQRy2D9M84Ncxc/EHxBPIHjuIrYAY2RQqQff5sn9a5miuCVacup9dRyzC0lblu/PU6SDx94ihmWR7uOdR1jkhUKfrtAP610OlfEu3kVY9WtWickDzYBuTknkqTkYGOmc8/SvOqKI1px6jq5bhaqs4Jemh73BcQ3UKzW80c0TfdeNgyntwRUlePeF/FFx4eutrbpbKU/vYc9P9pff+fT0I9btLu3v7WO6tZVlhlGUde/+fSu+lVVReZ8njsBPCT11i9n/AF1JqKKK1PPCiiigDjfiLrJs9Mi06CdkmujmQIR/qgCCD3GTj64YV5lXTfEG5efxXNG4UC3jSNMdwRu5/Fj+lczXl1pc02fd5ZRVLCxtu9fvCiiisT0QooooAK734bayRJPpE87EEeZbIxGBjO8DvzkHA9GPrngq1vC1y9p4o06SMKS06xnd6P8AKf0Y1rSlyzTOPH0VWw04vtdeqPaaKKK9U/PwooooA8k8fQSw+Lbl5FwsyRvGcjldoXP5qfyrm69F+JelCS1t9WjVi8R8mXAJ+Q5IJ7DByOnO4e1edV5daPLNn3mW1VVwsGuit9wUUUViegFFFFABWp4ZglufE2nJEu5hcI5GQPlU7ifyBrLrtvhtpQn1CfVJFbFqNkRwcF2Byc+y8Y/2h7VpTjzTSOTG1VRw85vt+L0R6TRRRXrH58FFFFAEdxBFdW0tvMu6KVCjrkjKkYI4ryLxR4XuPD11uXdLZSn91MR0/wBlvf8An19QPYahu7S3v7WS1uollhlGHRu/+fWsqtJVF5noYDHTwk77xe6/rqeDUV3us/DZw0s+kXKkElktpRjAx0D5554Gce57nmLnwtr1pII5NKuWJGcxJ5g/Ncj8K8+VKcd0fYUcfhqyvGa9HozJorUg8M65czLEmk3YZuhkiKL+LNgD866LSvhteTqsmqXK2oyMxRgO5GTkE5wOMY69fwpRpzlsh1cbh6KvOa/N/cjndA0C78QX4t7cbI1wZpiMrGv9T6Dv9Mkew6bp1vpOnw2NqGEUIwNxyTk5JP1JJo07TbPSbUWtjAsMQJbaCTknuSeT+PtVqvQpUlTXmfI5hmEsXKy0itl+rCiiitjzAooooAKKKKACiiigAooooAKKKKACiiigD//Z"


def short(path):
    return path.replace(HOME, "~") if path != "env" else "variabel lingkungan"


def main():
    values, source = load_config()
    live_request = "--cek" not in sys.argv and "--tes" not in sys.argv
    # Saat Live: kalau model yang berhasil sudah diingat, langsung pakai (tanpa ambil daftar model dulu).
    remembered = cached_model() if live_request else ""
    options = candidates(values, discover=not remembered)
    if remembered and options:
        provider, url, models, key, var = options[0]
        options[0] = (provider, url, [remembered] + [m for m in models if m != remembered], key, var)

    if "--cek" in sys.argv:
        if not options:
            print("key AI Agent TIDAK ditemukan.")
            print("file konfigurasi yang dicek:", ", ".join(short(p) for p in agent_config_files()) or "(tidak ada)")
            print("provider aktif AI Agent:", active_provider(values) or "(tidak terbaca)")
            print("nama key di konfigurasi:", ", ".join(k for k in values if k.endswith("_API_KEY")) or "-")
            return 3
        print("versi script: 2026-12-21c")
        for base, info in MODEL_LIST_INFO.items():
            print(f"{base}: {info}")
        host = re.sub(r"^https?://([^/]+).*$", r"\1", values.get("AI_BASE_URL", "")) or "-"
        print(f"provider aktif AI Agent: {active_provider(values) or '(tidak terbaca)'} (alamat custom: {host})")
        for provider, url, models, _key, var in options:
            print(f"siap: {provider} ({var} dari {short(source.get(var, '?'))})")
            print(f"      model: {', '.join(models)}")
        return 0

    if "--tes" in sys.argv:
        if not options:
            print("key AI Agent TIDAK ditemukan (jalankan --cek)")
            return 3
        ok = False
        for provider, url, models, key, _var in options:
            for model in models:
                try:
                    answer = call(url, key, model, "Gambar ini isinya apa? Jawab singkat.", TEST_IMAGE)
                    print(f"BERHASIL {provider}/{model}: {answer[:120]}")
                    remember_model(model)
                    ok = True
                    break
                except urllib.error.HTTPError as e:
                    print(f"GAGAL {provider}/{model}: HTTP {e.code} {e.read().decode('utf-8', 'replace')[:160]}")
                except Exception as e:
                    print(f"GAGAL {provider}/{model}: {e}")
            if ok:
                break
        return 0 if ok else 4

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

    answer, last_error, stale = try_options(options, prompt, image)
    if answer is None and remembered and stale:
        # Model yang diingat sudah tidak ada: lupakan, cari ulang dari daftar model akun.
        forget_model()
        answer, last_error, _ = try_options(candidates(values, discover=True), prompt, image)
    if answer:
        print(answer)
        return 0
    print(last_error, file=sys.stderr)
    return 4


def try_options(options, prompt, image):
    """Coba tiap provider/model. Mengembalikan (jawaban|None, pesan_error, model_hilang)."""
    last_error = "tidak ada model vision yang bisa dipakai"
    stale = False
    deadline = time.time() + 42  # Hikari menunggu maks 50 dtk
    for provider, url, models, key, _var in options:
        for index, model in enumerate(models):
            for attempt in range(2):
                if time.time() > deadline:
                    return None, "waktu habis menunggu AI", stale
                try:
                    answer = call(url, key, model, prompt, image)
                    if answer:
                        remember_model(model)
                        return answer, "", stale
                    last_error = f"{provider}/{model}: jawaban kosong"
                    break
                except urllib.error.HTTPError as e:
                    detail = e.read().decode("utf-8", "replace")[:200]
                    last_error = f"HTTP {e.code} {provider}/{model}: {detail}"
                    if e.code in (429, 500, 502, 503, 504) and attempt == 0:
                        # Batas pemakaian / server sibuk: tunggu sebentar lalu ulangi sekali.
                        wait = 4 if e.code == 429 else 2
                        retry_after = e.headers.get("retry-after") if e.headers else None
                        if retry_after and retry_after.replace(".", "").isdigit():
                            wait = min(float(retry_after), 8)
                        time.sleep(wait)
                        continue
                    if e.code in (404, 400) and index == 0:
                        stale = True
                    if e.code in (401, 403):
                        return None, last_error, stale
                    break
                except Exception as e:
                    last_error = f"{provider}: gagal terhubung ({e})"
                    if attempt == 0:
                        time.sleep(1.5)
                        continue
                    break
            else:
                continue
            if last_error.startswith("HTTP 401") or last_error.startswith("HTTP 403"):
                break
    return None, last_error, stale


if __name__ == "__main__":
    sys.exit(main())
