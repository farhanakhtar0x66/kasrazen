"""Exports the trained router for the phone and checks it against the budget (< 150 MB, < 50 ms).

    .venv/bin/python -I laya/export_laya.py                    # ONNX fp32 → INT8 + INT4, LiteRT INT8 if litert-torch is installed
    .venv/bin/python -I laya/export_laya.py --set export.formats=[onnx_int8]

The exported graph takes one normalised image (1, 3, 512, 512) and returns calibrated route probabilities
(canonical order, see router_meta.json) and a photo-quality score. The prompt and option text are baked in.

Each variant is measured on this machine: file size, median latency over `bench_runs` (CPU, `threads` threads),
and accuracy / ECE on the test split against the fp32 model. A desktop CPU is faster than a phone's, so treat a
latency near the limit as over it and confirm on a mid-range device.
"""
from __future__ import annotations

import json
import statistics
import sys
import time
from pathlib import Path

import torch

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
sys.path.insert(0, str(Path(__file__).resolve().parent))
from kz import config, metrics  # noqa: E402
from prune_and_train_laya import load, pixels  # noqa: E402
from router import Baked  # noqa: E402


def onnx_fp32(baked: Baked, size: int, dst: Path) -> Path:
    baked.eval()
    x = torch.randn(1, 3, size, size)
    kw = dict(input_names=["pixel_values"], output_names=["probs", "quality"], opset_version=18)
    try:
        torch.onnx.export(baked, (x,), str(dst), dynamo=True, external_data=False, **kw)
    except Exception as e:  # the dynamo exporter is newer; the tracer handles this graph too
        print(f"  dynamo export failed ({type(e).__name__}); retrying with the tracer")
        torch.onnx.export(baked, (x,), str(dst), dynamo=False, **kw)
    return dst


def onnx_int8(src: Path, dst: Path) -> Path:
    from onnxruntime.quantization import QuantType, quantize_dynamic
    quantize_dynamic(str(src), str(dst), weight_type=QuantType.QInt8, per_channel=True)
    return dst


def onnx_int4(src: Path, dst: Path) -> Path:
    import onnx
    try:
        from onnxruntime.quantization.matmul_nbits_quantizer import MatMulNBitsQuantizer as Q
    except ImportError:
        from onnxruntime.quantization.matmul_4bits_quantizer import MatMul4BitsQuantizer as Q
    q = Q(onnx.load(str(src)), block_size=32, is_symmetric=True)
    q.process()
    q.model.save_model_to_file(str(dst), use_external_data_format=False)
    return dst


def litert_int8(baked: Baked, size: int, dst: Path) -> Path:
    """Dynamic-range INT8 through litert-torch (formerly ai-edge-torch) and its PT2E quantizer."""
    try:
        import litert_torch as lt
    except ImportError:
        try:
            import ai_edge_torch as lt
        except ImportError:
            raise RuntimeError("litert-torch not installed (pip install litert-torch-nightly)")
    from torch.ao.quantization.quantize_pt2e import convert_pt2e, prepare_pt2e
    pq = __import__(lt.__name__ + ".quantize.pt2e_quantizer", fromlist=["x"])
    qc = __import__(lt.__name__ + ".quantize.quant_config", fromlist=["x"])
    x = (torch.randn(1, 3, size, size),)
    quantizer = pq.PT2EQuantizer().set_global(pq.get_symmetric_quantization_config(is_per_channel=True, is_dynamic=True))
    m = torch.export.export(baked.eval(), x).module()
    m = prepare_pt2e(m, quantizer)
    m(*x)
    m = convert_pt2e(m, fold_quantize=False)
    lt.convert(m, x, quant_config=qc.QuantConfig(pt2e_quantizer=quantizer)).export(str(dst))
    return dst


def bench_onnx(path: Path, size: int, runs: int, threads: int):
    import numpy as np
    import onnxruntime as ort
    so = ort.SessionOptions()
    so.intra_op_num_threads = threads
    s = ort.InferenceSession(str(path), so, providers=["CPUExecutionProvider"])
    x = np.random.randn(1, 3, size, size).astype("float32")
    for _ in range(5):
        s.run(None, {"pixel_values": x})
    ts = []
    for _ in range(runs):
        t0 = time.perf_counter(); s.run(None, {"pixel_values": x}); ts.append((time.perf_counter() - t0) * 1000)
    return statistics.median(ts), lambda px: s.run(None, {"pixel_values": px.numpy()})[0]


def bench_litert(path: Path, size: int, runs: int, threads: int):
    try:
        from ai_edge_litert.interpreter import Interpreter
    except ImportError:
        return None, None
    import numpy as np
    it = Interpreter(model_path=str(path), num_threads=threads)
    it.allocate_tensors()
    inp, out = it.get_input_details()[0]["index"], it.get_output_details()
    probs_idx = next(o["index"] for o in out if list(o["shape"])[-1] != 1 and len(o["shape"]) == 2)
    def run(px):
        it.set_tensor(inp, px.numpy().astype("float32")); it.invoke(); return it.get_tensor(probs_idx)
    x = torch.randn(1, 3, size, size)
    for _ in range(3):
        run(x)
    ts = []
    for _ in range(runs):
        t0 = time.perf_counter(); run(x); ts.append((time.perf_counter() - t0) * 1000)
    return statistics.median(ts), run


def score(run, rows: list[dict], base: Path, norm: dict) -> dict:
    if not rows or run is None:
        return {}
    probs, ys = [], []
    for r in rows:
        img = Path(r["image"]) if Path(r["image"]).is_absolute() else base / r["image"]
        p = run(pixels(img, norm, r["blur"]).unsqueeze(0))
        probs.append([float(v) for v in p[0]])
        ys.append(max(range(len(r["target"])), key=r["target"].__getitem__))
    acc = sum(max(range(len(p)), key=p.__getitem__) == y for p, y in zip(probs, ys)) / len(ys)
    return {"accuracy": acc, "ece": metrics.ece(probs, ys)}


def main():
    ap = config.parser(__doc__, "laya_router.yaml")
    ap.add_argument("--no-eval", action="store_true", help="skip accuracy on the test split (size + latency only)")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)
    e = cfg["export"]
    out = config.path(e["out"]); out.mkdir(parents=True, exist_ok=True)
    r, ck = load(config.path(cfg["train"]["out"]))
    baked = Baked(r).eval()
    norm, size = ck["norm"], ck["norm"]["size"]
    rows = [] if a.no_eval else [json.loads(l) for l in open(config.path(cfg["data"]["jsonl"])) if json.loads(l)["split"] == "test"]
    base = config.path(cfg["data"]["images"])

    meta = {"routes": ck["routes"], "input": "pixel_values", "shape": [1, 3, size, size], "resize": "stretch, bicubic",
            "mean": norm["mean"], "std": norm["std"], "outputs": ["probs", "quality"], "temperature_baked": float(r.log_t.exp()),
            "plated_threshold": 0.85, "kept_layers": ck["kept_layers"], "trained_metrics": ck["report"].get("test", {})}
    (out / "router_meta.json").write_text(json.dumps(meta, indent=1))

    results = {"fp32_torch": score(lambda px: baked(px)[0].detach(), rows, base, norm)}
    fp32 = onnx_fp32(baked, size, out / "router_fp32.onnx")
    made = {"onnx_fp32": fp32}
    for fmt in e["formats"]:
        try:
            if fmt == "onnx_int8":
                made[fmt] = onnx_int8(fp32, out / "router_int8.onnx")
            elif fmt == "onnx_int4":
                made[fmt] = onnx_int4(fp32, out / "router_int4.onnx")
            elif fmt == "litert_int8":
                made[fmt] = litert_int8(baked, size, out / "router_int8.tflite")
        except Exception as ex:
            print(f"{fmt}: not built ({type(ex).__name__}: {str(ex)[:200]})")
    lines = ["| file | MB | median ms (this CPU) | accuracy | ECE | budget |", "|---|---|---|---|---|---|"]
    for fmt, path in made.items():
        mb = path.stat().st_size / 2**20
        ms, run = (bench_litert if path.suffix == ".tflite" else bench_onnx)(path, size, e.get("bench_runs", 50), e.get("threads", 4))
        s = score(run, rows, base, norm)
        results[fmt] = {"mb": round(mb, 1), "ms": round(ms, 1) if ms else None, **s}
        ok = mb <= e["max_mb"] and (ms is None or ms <= e["max_ms"])
        lines.append(f"| {path.name} | {mb:.0f} | {f'{ms:.0f}' if ms else '—'} | {s.get('accuracy', float('nan')):.3f} | {s.get('ece', float('nan')):.3f} | {'ok' if ok else 'over'} |")
    ref = results["fp32_torch"]
    rep = "\n".join([f"# Router export", "", f"fp32 torch on the test split: {ref}", "", *lines, ""])
    (out / "report.md").write_text(rep)
    (out / "results.json").write_text(json.dumps(results, indent=1, default=str))
    print(rep)
    print("copy to the app: router_meta.json and the chosen model into app/src/main/assets/router/")


if __name__ == "__main__":
    main()
