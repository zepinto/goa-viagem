#!/usr/bin/env python3
"""Gera a musica de fundo do audioguia com a ElevenLabs Music (instrumental).

Uso:
    python make_music.py              # gera o que faltar em musica/
    python make_music.py --force tema # refaz uma faixa
    python make_music.py --list       # mostra as faixas e os prompts

Faixas: tema (introducao), velha-goa (pontos de Velha Goa), fontainhas (Pangim).
A chave vem de ELEVENLABS_API_KEY ou de ~/.config/elevenlabs/api_key.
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
OUT = HERE / "musica"

COMMON = ("Instrumental background music to sit quietly under a spoken audio guide, no vocals, "
          "no big drops or sudden changes, steady and warm, gentle dynamics, ends softly. ")
TRACKS = {
    "tema": (180, COMMON + "Goan Indo-Portuguese theme in the style of a mandó: nylon-string acoustic guitar "
             "and violin playing a nostalgic, graceful waltz-like melody in 3/4, light ghumot clay-drum and "
             "soft shaker, a hint of Portuguese fado guitar colour, sunny and welcoming, 92 bpm."),
    "velha-goa": (120, COMMON + "Contemplative and spacious, for old Portuguese churches and ruins in Goa: soft "
                  "harmonium drone, slow fingerpicked nylon guitar, a solo violin with long notes, faint "
                  "temple-bell shimmer, baroque Indo-Portuguese feeling, reverent but not sad, 70 bpm."),
    "fontainhas": (120, COMMON + "Easygoing stroll through the colourful Latin quarter of Panjim: Goan dulpod "
                   "and mandó flavours, bright nylon guitar strumming, playful violin and mandolin, light "
                   "ghumot and tambourine, cheerful and relaxed, 100 bpm."),
}


def api_key():
    key = os.environ.get("ELEVENLABS_API_KEY", "").strip()
    shared = Path.home() / ".config/elevenlabs/api_key"
    if not key and shared.exists():
        key = shared.read_text(encoding="utf-8").strip()
    if not key:
        sys.exit("Falta ELEVENLABS_API_KEY (ou ~/.config/elevenlabs/api_key).")
    return key


def music(key, prompt, seconds):
    body = {"prompt": prompt, "music_length_ms": int(seconds * 1000), "force_instrumental": True}
    req = urllib.request.Request(f"{API}/music?output_format=mp3_44100_128", data=json.dumps(body).encode(),
                                 headers={"xi-api-key": key, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=600) as r:
            return r.read()
    except urllib.error.HTTPError as e:
        sys.exit(f"Erro HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:400]}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--force", nargs="*", help="refazer estas faixas (sem nomes: todas)")
    ap.add_argument("--list", action="store_true")
    a = ap.parse_args()
    if a.list:
        for k, (s, p) in TRACKS.items():
            print(f"{k} ({s} s): {p}\n")
        return
    OUT.mkdir(exist_ok=True)
    force = set(TRACKS) if a.force == [] else set(a.force or [])
    key = api_key()
    for name, (secs, prompt) in TRACKS.items():
        target = OUT / f"{name}.mp3"
        if target.exists() and name not in force:
            continue
        data = music(key, prompt, secs)
        target.write_bytes(data)
        print(f"  {target.name}  {len(data) // 1024} kB", flush=True)
    print("Feito.")


if __name__ == "__main__":
    main()
