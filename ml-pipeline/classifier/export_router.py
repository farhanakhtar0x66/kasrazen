"""Exports the classifier router to LiteRT (.tflite) and checks it against the budget. Runs in the separate
.venv-litert (litert-torch pins its own torch):

    uv venv --python 3.12 .venv-litert && uv pip install --python .venv-litert/bin/python litert-torch torchvision pillow pyyaml
    .venv-litert/bin/python -I classifier/export_router.py                 # all formats, measured
    .venv-litert/bin/python -I classifier/export_router.py --install       # …and copy the chosen one into the app
    .venv-litert/bin/python -I classifier/export_router.py --untrained     # ImageNet backbone + random heads: size/speed only

The graph takes (1, S, S, 3) float RGB in 0..1, already stretched to S×S, and returns `probs` (1, 5) in
fuel/Route.kt order with the temperature baked in, and `quality` (1, 1). router_meta.json says exactly that.

Formats: tflite_fp32; tflite_dynamic_int8 (int8 weights, float input/activations: the default, runs on any
phone CPU); tflite_int8 (fully integer, calibrated on training photos, int8 input: experimental, LiteRT's XNNPACK
CPU engine failed to prepare it for MobileNetV3 in testing, so it's off by default). Each is measured here: size,
median latency on this CPU at each thread count, and accuracy on the test split next to the PyTorch model.
A desktop CPU is faster than a phone's, so treat a latency near the limit as over it.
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
from net import Baked, RouterNet  # noqa: E402
from train_router import load, open_rgb, phone_tensor  # noqa: E402


def to_tflite(baked: Baked, size: int, dst: Path) -> Path:
    import litert_torch
    litert_torch.convert(baked.eval(), (torch.rand(1, size, size, 3),)).export(str(dst))
    return dst


def quantize(src: Path, dst: Path, static: bool, calib: list[np.ndarray]) -> Path:
    from ai_edge_litert.interpreter import Interpreter
    from ai_edge_quantizer import quantizer, recipe
    qt = quantizer.Quantizer(str(src))
    qt.load_quantization_recipe(recipe.static_wi8_ai8() if static else recipe.dynamic_wi8_afp32())
    if static:
        it = Interpreter(model_path=str(src))
        sig = next(iter(it.get_signature_list()))
        name = it.get_signature_list()[sig]["inputs"][0]
        result = qt.calibrate({sig: [{name: x} for x in calib]})
        qt.quantize(result).export_model(str(dst), overwrite=True)
    else:
        qt.quantize().export_model(str(dst), overwrite=True)
    return dst


class Runner:
    def __init__(self, path: Path, threads: int):
        from ai_edge_litert.interpreter import Interpreter
        self.it = Interpreter(model_path=str(path), num_threads=threads)
        sig = next(iter(self.it.get_signature_list()))
        self.run_sig = self.it.get_signature_runner(sig)
        self.inp = self.it.get_signature_list()[sig]["inputs"][0]

    def __call__(self, x: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
        out = self.run_sig(**{self.inp: x})
        arrs = sorted(out.values(), key=lambda a: -a.shape[-1])     # probs (1, n) first, quality (1, 1) second
        return arrs[0], arrs[1]


def bench(run: Runner, size: int, n: int) -> float:
    x = np.random.rand(1, size, size, 3).astype("float32")
    for _ in range(5):
        run(x)
    ts = []
    for _ in range(n):
        t0 = time.perf_counter(); run(x); ts.append((time.perf_counter() - t0) * 1000)
    return statistics.median(ts)


def photos(rows: list[dict], base: Path, size: int) -> list[np.ndarray]:
    out = []
    for r in rows:
        p = Path(r["image"]) if Path(r["image"]).is_absolute() else base / r["image"]
        out.append(phone_tensor(open_rgb(p, size, r.get("blur", 0.0)), size).unsqueeze(0).numpy())
    return out


def score(fn, xs: list[np.ndarray], rows: list[dict], ref: list[int] | None = None) -> dict:
    if not rows:
        return {}
    preds = [int(np.argmax(fn(x)[0])) for x in xs]
    ys = [int(np.argmax(r["target"])) for r in rows]
    s = {"accuracy": round(sum(p == y for p, y in zip(preds, ys)) / len(ys), 4)}
    if ref is not None:
        s["agrees_with_torch"] = round(sum(p == q for p, q in zip(preds, ref)) / len(ref), 4)
    return s, preds


def main():
    ap = config.parser(__doc__, "router_cnn.yaml")
    ap.add_argument("--untrained", action="store_true", help="ImageNet backbone with random heads: size and latency only")
    ap.add_argument("--install", action="store_true", help="copy export.install's file and router_meta.json into the app")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)
    e = cfg["export"]
    out = config.path(e["out"]); out.mkdir(parents=True, exist_ok=True)
    if a.untrained:
        net, ck = RouterNet(cfg["model"]["arch"], len(cfg["routes"]), pretrained=True).eval(), {
            "arch": cfg["model"]["arch"], "routes": cfg["routes"], "size": cfg["model"]["image_size"], "report": {}}
    else:
        net, ck = load(config.path(cfg["train"]["out"]))
    size = ck["size"]
    baked = Baked(net).eval()

    jl = config.path(cfg["data"]["jsonl"])
    rows = [json.loads(l) for l in open(jl)] if jl.exists() and not a.untrained else []
    base = config.path(cfg["data"]["images"])
    test = [r for r in rows if r["split"] == "test"]
    calib_rows = [r for r in rows if r["split"] == "train"][: e.get("calib_images", 200)]
    calib = photos(calib_rows, base, size) if calib_rows else [np.random.rand(1, size, size, 3).astype("float32") for _ in range(32)]
    xs = photos(test, base, size)

    results = {}
    with torch.no_grad():
        torch_fn = lambda x: [t.detach().numpy() for t in baked(torch.from_numpy(x))]  # noqa: E731
        if test:
            results["torch_fp32"], ref = score(torch_fn, xs, test)
        else:
            ref = None

    made = {}
    fp32 = to_tflite(baked, size, out / "router_fp32.tflite")
    if "tflite_fp32" in e["formats"]:
        made["tflite_fp32"] = fp32
    for fmt, static in (("tflite_dynamic_int8", False), ("tflite_int8", True)):
        if fmt in e["formats"]:
            try:
                made[fmt] = quantize(fp32, out / f"router_{fmt.removeprefix('tflite_')}.tflite", static, calib)
            except Exception as ex:
                print(f"{fmt}: not built ({type(ex).__name__}: {str(ex)[:300]})")

    threads = e.get("threads", [4, 1])
    lines = [f"| file | MB | {' | '.join(f'ms, {t} thr' for t in threads)} | test acc | agrees w/ torch | budget |",
             "|---|---|" + "---|" * len(threads) + "---|---|---|"]
    for fmt, path in made.items():
        mb = path.stat().st_size / 2**20
        try:
            ms = {t: round(bench(Runner(path, t), size, e.get("bench_runs", 50)), 1) for t in threads}
        except Exception as ex:   # e.g. XNNPACK can't prepare a fully-integer graph
            print(f"{fmt}: built but does not run ({str(ex)[:160]})")
            results[fmt] = {"mb": round(mb, 2), "error": str(ex)[:300]}
            lines.append(f"| {path.name} | {mb:.1f} | {' | '.join('—' for _ in threads)} | — | — | does not run |")
            continue
        s = score(Runner(path, threads[0]), xs, test, ref)[0] if test else {}
        # sanity: the phone file must agree with PyTorch on a random input
        x = calib[0]
        drift = float(np.abs(Runner(path, 1)(x)[0] - torch_fn(x)[0]).max())
        results[fmt] = {"mb": round(mb, 2), "ms": ms, "max_prob_drift_vs_torch": round(drift, 4), **s}
        ok = mb <= e["max_mb"] and max(ms.values()) <= e["max_ms"]
        lines.append(f"| {path.name} | {mb:.1f} | {' | '.join(str(ms[t]) for t in threads)} | {s.get('accuracy', '—')} | "
                     f"{s.get('agrees_with_torch', '—')} | {'ok' if ok else 'over'} |")

    meta = {"routes": ck["routes"], "input": {"shape": [1, size, size, 3], "layout": "NHWC", "color": "RGB", "range": [0, 1],
                                             "resize": "stretch to size×size, bilinear"},
            "outputs": {"probs": [1, len(ck["routes"])], "quality": [1, 1]},
            "temperature_baked": float(net.log_t.exp()), "plated_threshold": 0.85, "arch": ck["arch"],
            "trained": not a.untrained, "test": ck["report"].get("test", {})}
    (out / "router_meta.json").write_text(json.dumps(meta, indent=1))
    rep = "\n".join(["# Classifier router export", "", f"{ck['arch']} at {size} px, {'UNTRAINED heads (size and speed only)' if a.untrained else 'trained'}",
                     "", *lines, "", f"PyTorch fp32 on the test split: {results.get('torch_fp32', '(no test photos)')}", ""])
    (out / "report.md").write_text(rep)
    (out / "results.json").write_text(json.dumps(results, indent=1))
    print(rep)

    if a.install:
        if a.untrained:
            raise SystemExit("refusing to install an untrained router into the app")
        pick = made.get(e.get("install", "tflite_int8"))
        if not pick:
            raise SystemExit(f"{e.get('install')} was not built")
        dst = config.path(e["app_assets"]); dst.mkdir(parents=True, exist_ok=True)
        shutil.copy(pick, dst / "router.tflite")
        shutil.copy(out / "router_meta.json", dst / "router_meta.json")
        print(f"installed {pick.name} → {dst / 'router.tflite'}")


if __name__ == "__main__":
    main()
