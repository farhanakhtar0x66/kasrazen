"""Removes Gemma 4 E2B's audio encoder (the ~305M USM Conformer and its projector) for a photo-only build.

    .venv/bin/python -I gemma/strip_audio.py --src work/gemma/base --inspect      # see what would go
    .venv/bin/python -I gemma/strip_audio.py --src work/gemma/base --dst work/gemma/noaudio

Only tensors matching `strip_audio.drop` are removed and only the config keys in `strip_audio.config_keys` are
nulled; the decoder, PLE tables and vision tower are untouched. Saves ~150–300 MB on disk. (On the phone, LiteRT-LM
never loads the audio tower without an audio backend anyway, so idle RAM is unaffected either way.)
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from kz import ckpt, config  # noqa: E402


def matcher(patterns: list[str]):
    rx = [re.compile(p) for p in patterns]
    return lambda name: any(r.search(name) for r in rx)


def strip(src: Path, dst: Path, cfg: dict) -> dict:
    drop = matcher(cfg["drop"])
    stats = ckpt.rewrite(src, dst, lambda n, t: None if drop(n) else t)
    conf = ckpt.load_json(dst / "config.json")
    for k in cfg.get("config_keys", []):
        if k in conf:
            conf[k] = None
    ckpt.save_json(dst / "config.json", conf)
    # Anything still mentioning audio is worth a look (token embeddings for audio markers are expected to stay).
    left = [n for n, f in ckpt.shards(dst).items() if "audio" in n.lower()]
    stats["audio_named_left"] = left
    return stats


def main():
    ap = config.parser(__doc__, "gemma_food.yaml")
    ap.add_argument("--src", required=True)
    ap.add_argument("--dst")
    ap.add_argument("--inspect", action="store_true", help="list matching tensors and sizes, change nothing")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)["strip_audio"]
    src = config.path(a.src)
    if a.inspect or not a.dst:
        drop = matcher(cfg["drop"])
        rows = ckpt.inspect(src)
        hit = [(n, s, d) for n, s, d in rows if drop(n)]
        def size(s):
            n = 1
            for x in s:
                n *= x
            return n
        print(f"{len(hit)} of {len(rows)} tensors match, {sum(size(s) for _, s, _ in hit) / 1e6:.1f}M params")
        for n, s, d in hit[:40]:
            print(f"  {n}  {list(s)}  {d}")
        others = [n for n, _, _ in rows if "audio" in n.lower() and not drop(n)]
        if others:
            print("not matched but named audio (check the patterns):", *others[:20], sep="\n  ")
        return
    st = strip(src, config.path(a.dst), cfg)
    print(f"dropped {st['dropped']} tensors ({st['dropped_bytes'] / 1e6:.0f} MB); kept {st['kept']}")
    if st["audio_named_left"]:
        print("still named audio:", *st["audio_named_left"][:20], sep="\n  ")


if __name__ == "__main__":
    main()
