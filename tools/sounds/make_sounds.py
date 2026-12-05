"""Synthesize Kasrazen's UI sounds (stdlib only) into app/src/main/res/raw.

Usage: python3 -I tools/sounds/make_sounds.py <out dir>
Short, soft, woody sounds: nothing beepy. 22.05 kHz mono 16-bit WAV.
"""
import math
import os
import random
import struct
import sys
import wave

RATE = 22050


def tone(freq, dur, decay, vol=0.5, drop=0.0, noise=0.0, attack=0.002):
    out = []
    n = int(dur * RATE)
    phase = 0.0
    rnd = random.Random(7)
    for i in range(n):
        t = i / RATE
        f = freq * (1 - drop * min(1.0, t / dur))
        phase += 2 * math.pi * f / RATE
        env = min(1.0, t / attack) * math.exp(-t * decay)
        s = math.sin(phase) + 0.25 * math.sin(2 * phase) + noise * (rnd.random() * 2 - 1)
        out.append(vol * env * s)
    return out


def mix(*parts):
    n = max(off + len(p) for off, p in parts)
    buf = [0.0] * n
    for off, p in parts:
        for i, v in enumerate(p):
            buf[off + i] += v
    return buf


def at(sec):
    return int(sec * RATE)


def write(path, samples):
    peak = max(1e-9, max(abs(s) for s in samples))
    k = min(1.0, 0.9 / peak)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s * k)) * 32767)) for s in samples))


def main(out):
    os.makedirs(out, exist_ok=True)
    sounds = {
        # keycap press: a short woody click
        "kz_tick": tone(1800, 0.035, 120, vol=0.35, noise=0.6, drop=0.3),
        "kz_press": tone(420, 0.07, 60, vol=0.6, noise=0.25, drop=0.4),
        # hold complete: low thud with a soft body
        "kz_confirm": mix((0, tone(140, 0.25, 18, vol=0.9, drop=0.5)), (0, tone(660, 0.12, 30, vol=0.25, noise=0.15))),
        # level up: three rising soft mallet notes
        "kz_levelup": mix(*[(at(i * 0.09), tone(f, 0.35, 9, vol=0.45)) for i, f in enumerate((523.25, 659.25, 783.99))]),
        # rest over: two gentle knocks
        # timer go: a firm low knock under a bright mallet
        "kz_go": mix((0, tone(196, 0.22, 16, vol=0.8, drop=0.3)), (at(0.02), tone(988, 0.22, 14, vol=0.35, noise=0.05))),
        "kz_rest_done": mix((0, tone(880, 0.12, 25, vol=0.5, noise=0.1)), (at(0.16), tone(1175, 0.18, 20, vol=0.5, noise=0.1))),
    }
    for name, s in sounds.items():
        write(os.path.join(out, name + ".wav"), s)
        print(name, len(s) / RATE, "s")


if __name__ == "__main__":
    main(sys.argv[1])
