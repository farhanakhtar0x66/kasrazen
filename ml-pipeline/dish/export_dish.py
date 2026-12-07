"""Exports DishNet to LiteRT and checks it against PyTorch. Runs in .venv-litert (litert-torch pins its own torch):

    .venv-litert/bin/python -I dish/export_dish.py              # fp32 + dynamic INT8, measured
    .venv-litert/bin/python -I dish/export_dish.py --install    # …and copy dishnet.tflite + classes.json into the app

The graph takes (5, S, S, 3) float RGB in 0..1: the whole photo and its four corner tiles (each `tile` of the side,
order: whole, top-left, top-right, bottom-left, bottom-right), each stretched to S×S. It returns `probs` (1, n): per
class the most confident view, temperature baked in. classes.json carries the class order, each class's exact
foods.db row and default grams, and the threshold fitted on validation plates.
"""
from __future__ import annotations

import json
import shutil
import statistics
import sys
import time
from pathlib import Path

import numpy as np
import torch

ROOT = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(ROOT), str(Path(__file__).resolve().parent)]
from kz import config  # noqa: E402
from dishnet import Baked, views  # noqa: E402
from train_dish import load, open_rgb, to_tensor  # noqa: E402


def quantize(src: Path, dst: Path) -> Path:
    """INT8 weights, float activations (as the router): runs on any phone CPU."""
    from ai_edge_quantizer import quantizer, recipe
    qt = quantizer.Quantizer(str(src))
    qt.load_quantization_recipe(recipe.dynamic_wi8_afp32())
    qt.quantize().export_model(str(dst), overwrite=True)
    return dst


def weight_only(src: Path, dst: Path) -> Path:
    """INT8 weights stored, expanded to float when the model loads: a quarter of the size, float maths and speed."""
    from ai_edge_quantizer import quantizer, recipe
    qt = quantizer.Quantizer(str(src))
    qt.load_quantization_recipe(recipe.weight_only_wi8_afp32())
    qt.quantize().export_model(str(dst), overwrite=True)
    return dst


def to_tflite(baked: Baked, size: int, dst: Path) -> Path:
    import litert_torch
    litert_torch.convert(baked.eval(), (torch.rand(5, size, size, 3),)).export(str(dst))
    return dst


def run(path: Path, threads: int):
    from ai_edge_litert.interpreter import Interpreter
    it = Interpreter(model_path=str(path), num_threads=threads)
    sig = next(iter(it.get_signature_list()))
    r = it.get_signature_runner(sig)
    name = it.get_signature_list()[sig]["inputs"][0]
    return lambda x: next(iter(r(**{name: x}).values()))


def five(path: Path, size: int, tile: float) -> np.ndarray:
    """A photo as the phone hands it over: five views, NHWC, 0..1."""
    x = to_tensor(open_rgb(path, size * 2), size * 2).unsqueeze(0)
    return views(x, tile, size).permute(0, 2, 3, 1).numpy().astype("float32")


def main():
    ap = config.parser(__doc__, "dish.yaml")
    ap.add_argument("--install", action="store_true")
    ap.add_argument("--n-check", type=int, default=300, help="test photos compared between PyTorch and LiteRT")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)
    net, ck = load(config.path(cfg["train"]["out"]))
    size, tile, classes = ck["size"], ck["tile"], ck["classes"]
    baked = Baked(net).eval()
    out = config.path(cfg["export"]["out"]); out.mkdir(parents=True, exist_ok=True)

    root = config.path(cfg["data"]["root"])
    rows = [json.loads(l) for l in open(config.path(cfg["work"]) / "rows.jsonl")]
    test = [r for r in rows if r["split"] == "test"][: a.n_check]
    xs = [five(root / r["image"], size, tile) for r in test]
    with torch.no_grad():
        ref = [baked(torch.from_numpy(x)).numpy() for x in xs]

    fp32 = to_tflite(baked, size, out / "dishnet_fp32.tflite")
    int8 = quantize(fp32, out / "dishnet_dynamic_int8.tflite")
    wo8 = weight_only(fp32, out / "dishnet_weight_int8.tflite")
    lines = ["| file | MB | ms, 4 thr | ms, 1 thr | top-1 agrees w/ torch | max prob drift | test top-1 |", "|---|---|---|---|---|---|---|"]
    res = {}
    for path in (fp32, int8, wo8):
        f4, f1 = run(path, 4), run(path, 1)
        ms = {}
        for t, f in ((4, f4), (1, f1)):
            for _ in range(3):
                f(xs[0])
            ts = []
            for x in xs[:30]:
                t0 = time.perf_counter(); f(x); ts.append((time.perf_counter() - t0) * 1000)
            ms[t] = round(statistics.median(ts), 1)
        preds = [f4(x) for x in xs]
        agree = np.mean([p.argmax() == q.argmax() for p, q in zip(preds, ref)])
        drift = max(float(np.abs(p - q).max()) for p, q in zip(preds, ref))
        top1 = np.mean([p.argmax() == r["cls"] for p, r in zip(preds, test)])
        res[path.name] = {"mb": round(path.stat().st_size / 2**20, 2), "ms": ms, "agree": round(float(agree), 4),
                          "drift": round(drift, 4), "top1": round(float(top1), 4)}
        lines.append(f"| {path.name} | {res[path.name]['mb']} | {ms[4]} | {ms[1]} | {agree:.3f} | {drift:.3f} | {top1:.3f} |")

    rep = ck["report"]
    meta = {"size": size, "tile": tile, "views": ["whole", "top_left", "top_right", "bottom_left", "bottom_right"],
            "input": {"shape": [5, size, size, 3], "layout": "NHWC", "color": "RGB", "range": [0, 1], "resize": "stretch, bilinear"},
            "threshold": rep.get("threshold", cfg["infer"]["threshold"]),
            "also": cfg["infer"].get("also", 0.5),
            "classes": [{"key": c["key"], "food": c["food"], "grams": c["grams"], "count": bool(c.get("count", False)), "parts": c.get("parts", []), "type": c.get("type")} for c in classes],
            "test": {"singles_top1": rep.get("test_singles", {}).get("top1"), "singles_top3": rep.get("test_singles", {}).get("top3"),
                     "plates": rep.get("test_plates")}}
    (out / "classes.json").write_text(json.dumps(meta, indent=1, ensure_ascii=False))
    text = "\n".join(["# DishNet export", "", f"{ck['arch']} at {size} px, 5 views (tile {tile}), {len(classes)} classes", "", *lines, ""])
    (out / "report.md").write_text(text)
    print(text)
    if a.install:
        dst = config.path(cfg["export"]["install"]); dst.mkdir(parents=True, exist_ok=True)
        # fp32 by default: dynamic INT8 disagreed with PyTorch on ~5 % of test photos (score drift up to 0.69 against a
        # 0.83 threshold) and ran slower on CPU (79 vs 34 ms, 4 threads). It's 16.6 MB instead of 4.5 MB.
        # Weight-only INT8 when it matches fp32 on the test photos: a quarter of the size at float speed.
        pick = {"int8": int8, "weight_int8": wo8}.get(cfg["export"].get("install_format"), fp32)
        shutil.copy(pick, dst / "dishnet.tflite")
        shutil.copy(out / "classes.json", dst / "classes.json")
        print("installed →", dst)


if __name__ == "__main__":
    main()
