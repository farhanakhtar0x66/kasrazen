"""Reading and rewriting Hugging Face safetensors checkpoints one shard at a time (bf16-safe, via torch)."""
from __future__ import annotations

import json
import re
import shutil
from pathlib import Path
from typing import Callable


def shards(src: Path) -> dict[str, str]:
    """tensor name → shard file name."""
    idx = src / "model.safetensors.index.json"
    if idx.exists():
        return json.loads(idx.read_text())["weight_map"]
    from safetensors import safe_open

    single = src / "model.safetensors"
    with safe_open(str(single), "pt") as f:
        return {k: single.name for k in f.keys()}


def inspect(src: Path, pattern: str | None = None) -> list[tuple[str, tuple, str]]:
    """(name, shape, dtype) for every tensor, optionally filtered by a regex. Reads headers only."""
    from safetensors import safe_open

    out, by_file = [], {}
    for name, fn in shards(src).items():
        by_file.setdefault(fn, []).append(name)
    rx = re.compile(pattern) if pattern else None
    for fn, names in sorted(by_file.items()):
        with safe_open(str(src / fn), "pt") as f:
            for n in sorted(names):
                if rx is None or rx.search(n):
                    sl = f.get_slice(n)
                    out.append((n, tuple(sl.get_shape()), sl.get_dtype()))
    return out


def rewrite(src: Path, dst: Path, fn: Callable[[str, "object"], "object | None"], keep_files: bool = True) -> dict:
    """Copies a checkpoint, passing each tensor through fn(name, tensor) → tensor, or None to drop it.
    Non-weight files (configs, tokenizer) are copied as-is; callers overwrite what they change. Returns stats."""
    import torch
    from safetensors import safe_open
    from safetensors.torch import save_file

    dst.mkdir(parents=True, exist_ok=True)
    if keep_files:
        for p in src.iterdir():
            if p.is_file() and not p.name.endswith(".safetensors") and p.name != "model.safetensors.index.json":
                shutil.copy2(p, dst / p.name)
    weight_map, total, stats = {}, 0, {"dropped": 0, "dropped_bytes": 0, "changed": 0, "kept": 0}
    by_file: dict[str, list[str]] = {}
    for name, f in shards(src).items():
        by_file.setdefault(f, []).append(name)
    for fname, names in sorted(by_file.items()):
        out = {}
        with safe_open(str(src / fname), "pt") as f:
            for n in names:
                t = f.get_tensor(n)
                r = fn(n, t)
                if r is None:
                    stats["dropped"] += 1
                    stats["dropped_bytes"] += t.numel() * t.element_size()
                    continue
                if r is not t:
                    stats["changed"] += 1
                stats["kept"] += 1
                out[n] = r.contiguous()
                total += r.numel() * r.element_size()
        if out:
            save_file(out, str(dst / fname), metadata={"format": "pt"})
            weight_map.update({n: fname for n in out})
        del out
        torch.cuda.empty_cache() if torch.cuda.is_available() else None
    if (src / "model.safetensors.index.json").exists() or len(by_file) > 1:
        (dst / "model.safetensors.index.json").write_text(json.dumps({"metadata": {"total_size": total}, "weight_map": weight_map}, indent=2))
    stats["total_bytes"] = total
    return stats


def load_json(p: Path) -> dict:
    return json.loads(p.read_text()) if p.exists() else {}


def save_json(p: Path, d: dict):
    p.write_text(json.dumps(d, indent=2, ensure_ascii=False) + "\n")
