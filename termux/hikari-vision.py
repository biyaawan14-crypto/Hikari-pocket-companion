"""Hikari Live vision: baca JSON dari stdin, kirim ke model vision OpenAI-compatible.

Memakai API key yang SUDAH ada untuk AI Agent (tidak membuat setup key baru):
  - variabel lingkungan GROQ_API_KEY, atau
  - baris GROQ_API_KEY=... di ~/ai-agent/.env atau ~/ai-agent/hikari.env
Key tidak pernah dicetak.

Opsional (env atau file .env yang sama):
  HIKARI_VISION_URL     default https://api.groq.com/openai/v1/chat/completions
  HIKARI_VISION_MODEL   default meta-llama/llama-4-scout-17b-16e-instruct
  HIKARI_VISION_KEY_VAR nama variabel key lain, mis. OPENROUTER_API_KEY
"""
import json
import os
import sys
import urllib.error
import urllib.request

AGENT_DIR = os.path.expanduser("~/ai-agent")


def load_env():
    values = {}
    for name in (".env", "hikari.env"):
        path = os.path.join(AGENT_DIR, name)
        try:
            with open(path, encoding="utf-8") as fh:
                for line in fh:
                    line = line.strip()
                    if not line or line.startswith("#") or "=" not in line:
                        continue
                    key, _, value = line.partition("=")
                    key = key.strip().removeprefix("export ").strip()
                    values[key] = value.strip().strip('"').strip("'")
        except OSError:
            pass
    return values


def setting(env_file, name, default=""):
    return os.environ.get(name) or env_file.get(name) or default


def main():
    try:
        payload = json.load(sys.stdin)
    except Exception:
        print("Input JSON tidak valid", file=sys.stderr)
        return 2
    prompt = str(payload.get("prompt", "")).strip()
    image = str(payload.get("image_b64", "")).strip()
    if not prompt or not image:
        print("prompt / gambar kosong", file=sys.stderr)
        return 2

    env_file = load_env()
    key_var = setting(env_file, "HIKARI_VISION_KEY_VAR", "GROQ_API_KEY")
    api_key = setting(env_file, key_var)
    if not api_key:
        print(f"{key_var} tidak ditemukan di env atau ~/ai-agent/.env", file=sys.stderr)
        return 3
    url = setting(env_file, "HIKARI_VISION_URL", "https://api.groq.com/openai/v1/chat/completions")
    model = setting(env_file, "HIKARI_VISION_MODEL", "meta-llama/llama-4-scout-17b-16e-instruct")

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
    try:
        with urllib.request.urlopen(request, timeout=40) as response:
            data = json.load(response)
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:300]
        print(f"HTTP {e.code}: {detail}", file=sys.stderr)
        return 4
    except Exception as e:  # jaringan, timeout
        print(f"Gagal menghubungi model vision: {e}", file=sys.stderr)
        return 4

    try:
        answer = data["choices"][0]["message"]["content"].strip()
    except Exception:
        print("Format jawaban tidak dikenal", file=sys.stderr)
        return 4
    if not answer:
        print("Jawaban kosong", file=sys.stderr)
        return 4
    print(answer)
    return 0


if __name__ == "__main__":
    sys.exit(main())
