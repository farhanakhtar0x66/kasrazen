"""Smoke tests for the classifier router: no downloads (random-init MobileNetV3-Small on synthetic photos)."""
from __future__ import annotations

import json
import random
import subprocess
import sys
from pathlib import Path

import pytest
import torch

ROOT = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(ROOT), str(ROOT / "classifier")]
pytest.importorskip("torchvision")
PY = [sys.executable, "-I"]
LITERT_PY = ROOT / ".venv-litert" / "bin" / "python"
ROUTES = ["PLATED_MEAL", "BARCODE_PACKAGE", "NUTRITION_LABEL", "BLURRY_UNUSABLE", "NOT_FOOD"]


def photo_set(root: Path, per_route: int = 36):
    """Five visually distinct kinds of 'photo': a round plate, black bars, a grid of lines, flat grey noise, stripes."""
    from PIL import Image, ImageDraw
    rng = random.Random(3)
    for k, route in enumerate(["plated", "packages", "labels", "blurry", "not_food"]):
        for e in range(per_route):
            d = root / "router" / route / f"thing{e}"
            d.mkdir(parents=True, exist_ok=True)
            im = Image.new("RGB", (96, 96), tuple(rng.randint(90, 200) for _ in range(3)))
            g = ImageDraw.Draw(im)
            j = rng.randint(-6, 6)
            if k == 0:
                g.ellipse([14 + j, 14, 82 + j, 82], fill=(240, 240, 235)); g.ellipse([34, 34 + j, 62, 62 + j], fill=(150, 60, 30))
            elif k == 1:
                for x in range(20 + j, 76, 5):
                    g.rectangle([x, 20, x + rng.randint(1, 2), 76], fill=(0, 0, 0))
            elif k == 2:
                g.rectangle([10, 10, 86, 86], fill=(255, 255, 255))
                for y in range(16 + j % 4, 86, 9):
                    g.line([14, y, 82, y], fill=(0, 0, 0), width=2)
            elif k == 3:
                im = Image.effect_noise((96, 96), 8).convert("RGB")
            else:
                for x in range(0, 96, 12):
                    g.rectangle([x + j, 0, x + j + 5, 96], fill=(30, 140, 60))
            im.save(d / "a.png")


def overrides(tmp: Path) -> list[str]:
    s = [f"data.images={tmp}", f"data.jsonl={tmp}/router.jsonl", "data.food_records=null", "data.synthetic_blur=0.0",
         f"train.out={tmp}/router.pt", "train.epochs=8", "train.batch_size=16", "train.device=cpu", "train.lr=0.003",
         "train.head_lr=0.01", "model.arch=mobilenet_v3_small", "model.pretrained=false", "model.bn_momentum=0.1", "model.image_size=64",
         f"export.out={tmp}/export", "export.bench_runs=3", "export.threads=[1]", "export.calib_images=8"]
    for route, folder in zip(ROUTES, ["plated", "packages", "labels", "blurry", "not_food"]):
        s.append(f"data.folders.{route}=[{tmp}/router/{folder}]")
    return [x for o in s for x in ("--set", o)]


@pytest.fixture(scope="module")
def trained(tmp_path_factory):
    tmp = tmp_path_factory.mktemp("router")
    photo_set(tmp)
    p = subprocess.run(PY + [str(ROOT / "classifier" / "train_router.py"), *overrides(tmp)], capture_output=True, text=True, cwd=ROOT)
    assert p.returncode == 0, p.stdout[-2000:] + p.stderr[-2000:]
    return tmp


def test_trains_calibrates_and_beats_chance(trained):
    ck = torch.load(trained / "router.pt", map_location="cpu", weights_only=False)
    rep = ck["report"]
    assert ck["routes"] == ROUTES and ck["size"] == 64
    assert 0.0999 <= rep["temperature"] <= 10.001          # fit_temperature clamps to [0.1, 10]
    assert rep["test"]["n"] > 0 and rep["test"]["accuracy"] >= 0.6, rep["test"]   # chance is 0.2
    rows = [json.loads(l) for l in open(trained / "router.jsonl")]
    by_entity = {}
    for r in rows:
        by_entity.setdefault(r["entity"], set()).add(r["split"])
    assert all(len(s) == 1 for s in by_entity.values())          # one entity, one split


def test_baked_graph_matches_net(trained):
    from net import Baked
    from train_router import load
    net, ck = load(trained / "router.pt")
    x = torch.rand(2, 64, 64, 3)
    probs, q = Baked(net)(x)
    assert probs.shape == (2, 5) and q.shape == (2, 1)
    assert torch.allclose(probs.sum(-1), torch.ones(2), atol=1e-5)
    from net import IMAGENET_MEAN, IMAGENET_STD
    xn = (x.permute(0, 3, 1, 2) - torch.tensor(IMAGENET_MEAN).view(1, 3, 1, 1)) / torch.tensor(IMAGENET_STD).view(1, 3, 1, 1)
    logits, _ = net(xn)
    assert torch.allclose(probs, torch.softmax(logits / net.log_t.exp(), -1), atol=1e-5)


@pytest.mark.skipif(not LITERT_PY.exists(), reason="export needs .venv-litert (see export_router.py)")
def test_export_tflite_matches_torch(trained):
    p = subprocess.run([str(LITERT_PY), "-I", str(ROOT / "classifier" / "export_router.py"), *overrides(trained)],
                       capture_output=True, text=True, cwd=ROOT)
    assert p.returncode == 0, p.stdout[-2000:] + p.stderr[-2000:]
    res = json.loads((trained / "export" / "results.json").read_text())
    assert res["tflite_fp32"]["max_prob_drift_vs_torch"] < 1e-3
    assert res["tflite_dynamic_int8"]["max_prob_drift_vs_torch"] < 0.1
    assert res["tflite_fp32"]["agrees_with_torch"] == 1.0
    meta = json.loads((trained / "export" / "router_meta.json").read_text())
    assert meta["routes"] == ROUTES and meta["input"]["shape"] == [1, 64, 64, 3] and meta["trained"]
