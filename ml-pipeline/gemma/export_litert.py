"""Merges the LoRA adapter into the full-precision checkpoint and packages it for the phone.

    .venv/bin/python -I gemma/export_litert.py --merge-only             # work/export/merged (HF safetensors)
    python gemma/export_litert.py                                      # merge + .litertlm (run where litert-torch is installed)
    python gemma/export_litert.py --set export.gguf.enabled=true       # also GGUF + mmproj via llama.cpp

Merging happens in torch on CPU into the bf16 checkpoint the adapter was trained against (`train.base_dir`), shard by
shard, so it fits in 16 GB. QLoRA trains against a 4-bit base but merges into the full-precision one, which is the
usual practice; the .litertlm quantisation recipe then decides the on-phone precision.

The `.litertlm` conversion uses Google's litert-torch (`uv tool install litert-torch-nightly`). It needs Linux/macOS
on CPU and ~32 GB RAM for E2B: run it on a Colab CPU/High-RAM runtime if the Mac runs out. Flags are read from the
tool's --help so a renamed flag fails loudly instead of being ignored.

Afterwards: copy `work/export/*.litertlm` to the phone, or host it and point ModelStore's URL at it, then run
eval/eval_food.py against it before shipping.
"""
from __future__ import annotations

import json
import re
import shutil
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from kz import ckpt, config  # noqa: E402

LAYER = re.compile(r"layers\.(\d+)\.(.+)$")


def _tail(name: str) -> tuple[str, str]:
    """(component, 'layers.N.<module path>') for matching adapter keys to checkpoint keys across naming schemes."""
    comp = "vision" if "vision" in name else "audio" if "audio" in name else "text"
    m = LAYER.search(name)
    if m:
        return comp, f"layers.{m.group(1)}.{m.group(2)}"
    return comp, ".".join(name.split(".")[-2:])     # projector and other un-layered modules


def load_adapter(adir: Path) -> tuple[dict[str, tuple], float]:
    """module tail → (A, B) with the update ΔW = scale · B @ A (shape out × in), from either backend's files."""
    from safetensors.torch import load_file
    meta = json.loads((adir / "kz_train.json").read_text()) if (adir / "kz_train.json").exists() else {}
    pairs: dict[tuple, dict] = {}
    if (adir / "peft" / "adapter_model.safetensors").exists():
        w = load_file(str(adir / "peft" / "adapter_model.safetensors"))
        conf = json.loads((adir / "peft" / "adapter_config.json").read_text())
        scale = conf["lora_alpha"] / conf["r"]
        for k, v in w.items():   # …q_proj.lora_A.weight (r × in), …lora_B.weight (out × r)
            m = re.match(r"(.+)\.lora_([AB])\.weight$", k)
            if m and (t := _tail(m.group(1))):
                pairs.setdefault(t, {})[m.group(2)] = v
        return {t: (p["A"], p["B"]) for t, p in pairs.items() if len(p) == 2}, scale
    f = adir / "adapters.safetensors"
    if not f.exists():
        raise SystemExit(f"no adapter in {adir} (expected peft/adapter_model.safetensors or adapters.safetensors)")
    w = load_file(str(f))
    conf = json.loads((adir / "adapter_config.json").read_text()) if (adir / "adapter_config.json").exists() else {}
    rank = conf.get("rank", meta.get("rank", 16))
    alpha = conf.get("alpha", meta.get("alpha", 32))
    scale = alpha / rank
    for k, v in w.items():       # mlx: …q_proj.lora_a (in × r), …lora_b (r × out)
        m = re.match(r"(.+)\.lora_([ab])$", k)
        if m and (t := _tail(m.group(1))):
            pairs.setdefault(t, {})[m.group(2)] = v.T  # → A (r × in), B (out × r)
    return {t: (p["a"], p["b"]) for t, p in pairs.items() if len(p) == 2}, scale


def merge(base: Path, adir: Path, dst: Path, scale_override: float | None = None) -> dict:
    import torch
    lora, scale = load_adapter(adir)
    scale = scale_override or scale
    hit = set()

    def fn(name, t):
        if not name.endswith(".weight"):
            return t
        tail = _tail(name[: -len(".weight")])
        if tail in lora:
            if tail in hit:
                raise SystemExit(f"two weights match adapter module {tail}; the merge would be ambiguous")
            a, b = lora[tail]
            hit.add(tail)
            return (t.float() + scale * (b.float() @ a.float())).to(t.dtype)
        return t

    stats = ckpt.rewrite(base, dst, fn)
    missed = sorted(set(lora) - hit)
    if missed:
        raise SystemExit(f"{len(missed)} adapter modules found no weight to merge into, e.g. {missed[:3]}; check the naming")
    stats.update(merged_modules=len(hit), scale=scale)
    return stats


def _flags(cmd: list[str]) -> set[str]:
    h = subprocess.run(cmd + ["--help"], capture_output=True, text=True)
    return set(re.findall(r"(--[a-z][a-z0-9_-]*)", h.stdout + h.stderr)) if h.returncode == 0 else set()


def to_litert(merged: Path, out: Path, e: dict):
    tool = shutil.which("litert-torch")
    if not tool:
        raise SystemExit("litert-torch not found. Install it with:  uv tool install " + e.get("package", "litert-torch-nightly"))
    sub = e.get("command", "export_hf")
    have = _flags([tool, sub]) or _flags([tool, sub.replace("_", "-")])
    if not have:
        raise SystemExit(f"`litert-torch {sub} --help` failed; check the subcommand name (export_hf / export-hf)")
    if not _flags([tool, sub]):
        sub = sub.replace("_", "-")
    def flag(*names):
        return next((n for n in names if n in have), None)
    cmd = [tool, sub, f"{flag('--model', '--model_path', '--checkpoint')}={merged}", f"{flag('--output_dir', '--output-dir', '--output_path')}={out}"]
    if e.get("externalize_embedder") and (f := flag("--externalize_embedder", "--externalize-embedder")):
        cmd.append(f)
    if e.get("chat_template_override") and (f := flag("--jinja_chat_template_override", "--chat_template_override")):
        cmd.append(f"{f}={e['chat_template_override']}")
    if e.get("quant_recipe"):
        f = flag("--quantize", "--quantization_recipe", "--quant_recipe")
        if not f:
            raise SystemExit("export.litert.quant_recipe is set but this litert-torch has no quantisation flag")
        cmd.append(f"{f}={e['quant_recipe']}")
    print("+", " ".join(cmd))
    subprocess.run(cmd, check=True)


def to_gguf(merged: Path, out: Path, g: dict):
    lc = config.path(g["llama_cpp"])
    conv = lc / "convert_hf_to_gguf.py"
    if not conv.exists():
        raise SystemExit(f"{conv} not found (set export.gguf.llama_cpp)")
    f16 = out / "kasrazen-food-f16.gguf"
    subprocess.run([sys.executable, str(conv), str(merged), "--outfile", str(f16), "--outtype", "f16"], check=True)
    subprocess.run([sys.executable, str(conv), str(merged), "--mmproj", "--outfile", str(out / "kasrazen-food-mmproj.gguf")], check=True)
    q = shutil.which("llama-quantize") or str(lc / "build" / "bin" / "llama-quantize")
    subprocess.run([q, str(f16), str(out / f"kasrazen-food-{g['outtype']}.gguf"), g["outtype"].upper()], check=True)


def main():
    ap = config.parser(__doc__, "gemma_food.yaml")
    ap.add_argument("--merge-only", action="store_true")
    ap.add_argument("--skip-merge", action="store_true", help="reuse work/export/merged")
    ap.add_argument("--scale", type=float, help="override the LoRA scale (alpha / rank) if your mlx-vlm version scales differently")
    a = ap.parse_args()
    full = config.load(a.config, a.set)
    e, t = full["export"], full["train"]
    out = config.path(e["out"]); out.mkdir(parents=True, exist_ok=True)
    merged = out / "merged"
    if not a.skip_merge:
        st = merge(config.path(t["base_dir"]), config.path(t["out"]), merged, a.scale)
        print(f"merged {st['merged_modules']} modules (scale {st['scale']:.3f}) → {merged}")
    if a.merge_only:
        return
    to_litert(merged, out, e["litert"])
    if e.get("gguf", {}).get("enabled"):
        to_gguf(merged, out, e["gguf"])
    for f in sorted(out.glob("*.litertlm")) + sorted(out.glob("*.gguf")):
        print(f"{f.name}  {f.stat().st_size / 2**20:.0f} MiB")


if __name__ == "__main__":
    main()
