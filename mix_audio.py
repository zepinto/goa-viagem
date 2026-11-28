#!/usr/bin/env python3
"""Junta a musica de fundo a cada narracao: voz/<id>.mp3 + musica/<faixa>.mp3 -> audio/<id>.mp3.

A musica entra sozinha durante LEAD segundos, baixa para um fundo discreto enquanto a voz fala,
sobe no fim e desaparece. A introducao usa a faixa "tema"; os pontos usam a faixa da sua zona
(Velha Goa -> velha-goa, Pangim -> fontainhas), ou a do campo "music" do ponto, se existir.

Uso:
    python mix_audio.py                # mistura tudo
    python mix_audio.py --only 01-bom-jesus
    python mix_audio.py --bed-db -24   # fundo mais baixo
    python mix_audio.py --no-music     # copia so a voz (sem musica)
Precisa do ffmpeg.
"""
import argparse
import json
import shutil
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
AREA_TRACK = {"Velha Goa": "velha-goa", "Pangim": "fontainhas"}
TARGET = -16.0   # LUFS da voz no ficheiro final (a musica e medida contra o mesmo alvo)
LEAD = 3.0       # musica antes da voz
TAIL = 4.0       # musica depois da voz
SKIP = {"velha-goa": 8.0}   # a faixa demora a crescer: entrar ja com som


def duration(path):
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(path)],
                         capture_output=True, text=True, check=True).stdout
    return float(out.strip())


def loudness(path):
    """Loudness integrada (LUFS) medida pelo ebur128 do ffmpeg."""
    r = subprocess.run(["ffmpeg", "-hide_banner", "-nostats", "-i", str(path), "-af", "ebur128", "-f", "null", "-"],
                       capture_output=True, text=True)
    lines = [l for l in r.stderr.splitlines() if l.strip().startswith("I:")]
    return float(lines[-1].split()[1])


def db(x):
    return 10 ** (x / 20)


def mix(voice, track, target, lead_db, bed_db, music_lufs, offset):
    d = duration(voice)
    vgain = db(TARGET - loudness(voice))
    mgain = db(TARGET - music_lufs)
    hi, lo = mgain * db(lead_db), mgain * db(bed_db)
    start, end = LEAD, LEAD + d
    total = end + TAIL
    # Envelope da musica: alta na entrada, desce 1,2 s antes da voz, fundo, sobe no fim, desvanece.
    env = (f"if(lt(t,{start - 1.2}),{hi},"
           f"if(lt(t,{start}),{hi}+({lo}-{hi})*(t-{start - 1.2})/1.2,"
           f"if(lt(t,{end}),{lo},"
           f"if(lt(t,{end + 1}),{lo}+({hi}-{lo})*(t-{end}),"
           f"{hi}*max(0,({total}-t)/{TAIL - 1})))))")
    ms = int(LEAD * 1000)
    graph = (f"[0:a]aresample=44100,aformat=channel_layouts=stereo,volume={vgain:.4f},"
             f"adelay={ms}|{ms},apad=whole_dur={total}[v];"
             f"[1:a]aresample=44100,aformat=channel_layouts=stereo,"
             f"silenceremove=start_periods=1:start_threshold=-45dB,asetpts=N/SR/TB,"
             f"atrim={offset:.2f}:{offset + total:.2f},asetpts=N/SR/TB,"
             f"afade=t=in:d=1.5,volume='{env}':eval=frame[m];"
             f"[v][m]amix=inputs=2:normalize=0:duration=first,alimiter=limit=0.89:level=disabled[out]")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(voice), "-stream_loop", "-1", "-i", str(track),
                    "-filter_complex", graph, "-map", "[out]", "-c:a", "libmp3lame", "-b:a", "128k", str(target)],
                   check=True)
    return total


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--only")
    ap.add_argument("--lead-db", type=float, default=-6.0, help="musica na entrada e no fim, em dB abaixo da voz")
    ap.add_argument("--bed-db", type=float, default=-17.0, help="musica debaixo da voz, em dB abaixo da voz")
    ap.add_argument("--no-music", action="store_true")
    a = ap.parse_args()

    data = json.loads((HERE / "waypoints.json").read_text(encoding="utf-8"))
    items = ([(data["intro"], "tema")] if data.get("intro") else []) + \
            [(p, p.get("music") or AREA_TRACK.get(p.get("area"), "velha-goa")) for p in data["points"]]
    # Extras: Velha Goa e ilhas -> velha-goa; o resto (Pangim, Ponda, praias, mercados) -> fontainhas.
    items += [(p, p.get("music") or ("velha-goa" if p.get("area") in ("Velha Goa", "Ilhas do Mandovi") else "fontainhas"))
              for p in data.get("extras", [])]
    food_audio = (data.get("food") or {}).get("audio")
    if food_audio:
        items.append((food_audio, food_audio.get("music") or "fontainhas"))
    culture_audio = (data.get("culture") or {}).get("audio")
    if culture_audio:
        items.append((culture_audio, culture_audio.get("music") or "tema"))
    if a.only:
        items = [(p, t) for p, t in items if p["id"] == a.only]
    out = HERE / "audio"
    out.mkdir(exist_ok=True)
    measured = {}
    for idx, (p, track) in enumerate(items):
        voice = HERE / "voz" / f"{p['id']}.mp3"
        target = out / f"{p['id']}.mp3"
        if not voice.exists():
            print(f"  sem voz: {voice.name} (corre generate_audio.py)")
            continue
        music = HERE / "musica" / f"{track}.mp3"
        if a.no_music or not music.exists():
            if not a.no_music:
                print(f"  sem musica {music.name}: copio so a voz")
            shutil.copyfile(voice, target)
            continue
        if track not in measured:
            measured[track] = (loudness(music), duration(music))
        lufs, length = measured[track]
        # Cada ponto entra num sitio diferente da faixa, para nao comecarem todos iguais.
        need = duration(voice) + LEAD + TAIL
        skip = SKIP.get(track, 0.0)
        room = max(0.0, length - 8.0 - skip - need)   # as faixas acabam com ~5 s de silencio
        n = int(p["id"][:2]) if p["id"][:2].isdigit() else idx   # 13-onde-comer -> 13; extras: a ordem
        offset = skip + ((n * 23.0) % room if room > 1 else 0.0)
        total = mix(voice, music, target, a.lead_db, a.bed_db, lufs, offset)
        print(f"  {target.name}  {track} desde {offset:.0f} s  {total:.0f} s", flush=True)
    print("Feito.")


if __name__ == "__main__":
    sys.exit(main())
