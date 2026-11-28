#!/usr/bin/env python3
"""Gera os MP3 do audioguia com a API da ElevenLabs.

Uso:
    export ELEVENLABS_API_KEY=...            (Windows: set ELEVENLABS_API_KEY=...)
    python generate_audio.py --list-voices   # ver vozes e IDs da tua conta
    python generate_audio.py --voice VOICE_ID
    python generate_audio.py --dry-run       # so conta caracteres, nao chama a API

Le waypoints.json e escreve voz/<id>.mp3 (so a voz; mix_audio.py junta a musica de
fundo e escreve audio/<id>.mp3, que e o que a pagina e a app tocam). Ficheiros ja existentes nao sao
regerados (usa --force). So usa a biblioteca padrao do Python.
"""
import argparse
import json
import os
import sys
import urllib.error
import urllib.request
from pathlib import Path

API = "https://api.elevenlabs.io/v1"
HERE = Path(__file__).resolve().parent


def api_key():
    key = os.environ.get("ELEVENLABS_API_KEY", "").strip()
    shared = Path.home() / ".config/elevenlabs/api_key"
    if not key and shared.exists():
        key = shared.read_text(encoding="utf-8").strip()
    if not key:
        sys.exit("Falta a variavel de ambiente ELEVENLABS_API_KEY (ou ~/.config/elevenlabs/api_key).")
    return key


def request(url, key, body=None):
    headers = {"xi-api-key": key}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=180) as resp:
            return resp.read()
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")[:500]
        sys.exit(f"Erro HTTP {e.code} em {url}\n{detail}")
    except urllib.error.URLError as e:
        sys.exit(f"Sem ligacao a ElevenLabs: {e.reason}")


def list_voices():
    data = json.loads(request(f"{API}/voices", api_key()))
    for v in data.get("voices", []):
        labels = v.get("labels") or {}
        extra = ", ".join(str(x) for x in (labels.get("language"), labels.get("accent")) if x)
        print(f"{v['voice_id']}  {v.get('name', '')}  {extra}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--voice", default=os.environ.get("ELEVENLABS_VOICE_ID"), help="ID da voz")
    ap.add_argument("--model", default="eleven_v4", help="modelo (por omissao eleven_v4)")
    ap.add_argument("--language", default="pt", help="language_code para os modelos v3/v4 (por omissao pt)")
    ap.add_argument("--format", default="mp3_44100_128", help="formato de saida")
    ap.add_argument("--only", help="gerar so o ponto com este id")
    ap.add_argument("--force", action="store_true", help="regerar ficheiros existentes")
    ap.add_argument("--dry-run", action="store_true", help="so contar caracteres")
    ap.add_argument("--list-voices", action="store_true", help="listar as vozes da conta")
    args = ap.parse_args()

    if args.list_voices:
        list_voices()
        return

    data = json.loads((HERE / "waypoints.json").read_text(encoding="utf-8"))
    food_audio = (data.get("food") or {}).get("audio")
    culture_audio = (data.get("culture") or {}).get("audio")
    points = ([data["intro"]] if data.get("intro") else []) + data["points"] + data.get("extras", []) + \
        [a for a in (food_audio, culture_audio) if a]
    if args.only:
        points = [p for p in points if p["id"] == args.only]
        if not points:
            sys.exit(f"Nao existe nenhum ponto com id {args.only}")

    out = HERE / "voz"   # so a voz; mix_audio.py junta a musica e escreve audio/
    out.mkdir(exist_ok=True)
    todo = [p for p in points if args.force or not (out / f"{p['id']}.mp3").exists()]
    chars = sum(len(p["text"]) for p in todo)
    print(f"{len(todo)} de {len(points)} pontos por gerar, {chars} caracteres.")

    if args.dry_run or not todo:
        return
    if not args.voice:
        sys.exit("Indica a voz com --voice (ve os IDs com --list-voices).")

    key = api_key()
    for p in todo:
        url = f"{API}/text-to-speech/{args.voice}?output_format={args.format}"
        body = {"text": p["text"], "model_id": args.model,
                "voice_settings": {"stability": 0.5, "similarity_boost": 0.75, "use_speaker_boost": True}}
        if args.model != "eleven_multilingual_v2" and args.language:
            body["language_code"] = args.language
        audio = request(url, key, body)
        target = out / f"{p['id']}.mp3"
        target.write_bytes(audio)
        print(f"  {target.name}  {len(audio) // 1024} kB")
    print("Feito.")


if __name__ == "__main__":
    main()
