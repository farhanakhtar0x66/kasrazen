"""Smoke tests for the dish recognizer (dish/): synthetic photos, an untrained backbone, a few seconds.

    .venv/bin/python -I -m pytest -q tests/test_dish.py
"""
import random
import sqlite3
import sys
from pathlib import Path

import pytest
import torch

ROOT = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(ROOT), str(ROOT / "dish")]
from kz import config  # noqa: E402
import train_dish as td  # noqa: E402
from dishnet import Baked, DishNet, views  # noqa: E402

DB = ROOT.parent / "app" / "src" / "main" / "assets" / "fuel" / "foods.db"
COLORS = [(200, 40, 40), (40, 160, 60), (40, 70, 200)]


def tiny_cfg(root: Path) -> dict:
    return {
        "work": str(root / "work"),
        "data": {"root": str(root), "per_class_max": 1000, "val_frac": 0.2, "test_frac": 0.2, "composite_p": 0.5},
        "model": {"arch": "mobilenet_v3_small", "image_size": 64, "dropout": 0.1},
        "train": {"epochs": 1, "batch_size": 8, "lr": 1e-3, "head_lr": 1e-2, "weight_decay": 0.0, "label_smoothing": 0.05,
                  "workers": 0, "seed": 3, "device": "cpu", "out": str(root / "work" / "d.pt"), "samples_per_epoch": 48,
                  "val_plates": 12, "test_plates": 12},
        "infer": {"tiles": 0.6, "threshold": 0.5},
        "classes": [{"key": f"c{i}", "food": "Banana", "term": "banana", "grams": 100} for i in range(3)],
    }


@pytest.fixture()
def photos(tmp_path):
    from PIL import Image
    rng = random.Random(0)
    for i, c in enumerate(COLORS):
        d = tmp_path / "commons" / f"c{i}"
        d.mkdir(parents=True)
        for k in range(25):
            im = Image.new("RGB", (96, 96), tuple(max(0, min(255, v + rng.randint(-20, 20))) for v in c))
            im.save(d / f"p{k}.jpg")
    return tmp_path


def test_build_splits_and_caps(photos):
    cfg = tiny_cfg(photos)
    rows = td.build(cfg)
    assert len(rows) == 75 and {r["split"] for r in rows} == {"train", "val", "test"}
    assert all(r["source"] == "commons" for r in rows)
    cfg["data"]["per_class_max"] = 5
    capped = td.build(cfg)
    assert max(sum(r["cls"] == c and r["split"] == "train" for r in capped) for c in range(3)) == 5


def test_made_up_plate_and_views():
    from PIL import Image
    ims = [Image.new("RGB", (80, 80), c) for c in COLORS]
    p = td.plate(ims, random.Random(1), 128)
    assert p.size == (128, 128)
    import numpy as np
    px = np.asarray(p).reshape(-1, 3).astype(int)
    for c in COLORS:   # every dish made it onto the plate
        assert (np.abs(px - np.array(c)).sum(1) < 30).sum() > 200, c
    x = torch.rand(2, 3, 100, 100)
    v = views(x, 0.6, 32)
    assert v.shape == (10, 3, 32, 32)
    # view 1 of the first image is its top-left 60 %
    tl = torch.nn.functional.interpolate(x[:1, :, :60, :60], size=(32, 32), mode="bilinear", align_corners=False)
    assert torch.allclose(v[1:2], tl)


def test_train_evaluate_bake(photos):
    cfg = tiny_cfg(photos)
    rows = td.build(cfg)
    by = {s: [r for r in rows if r["split"] == s] for s in ("train", "val", "test")}
    net = DishNet("mobilenet_v3_small", 3, pretrained=False, dropout=0.1)
    rep = td.train(net, by, photos, cfg, torch.device("cpu"))
    rep.update(td.evaluate(net, by, photos, cfg, torch.device("cpu")))
    assert 0.0 <= rep["test_singles"]["top1"] <= 1.0 and 0.15 <= rep["threshold"] <= 0.9
    assert set(rep["test_plates"]) >= {"precision", "recall", "f1", "exact_plate"}
    td.save(Path(cfg["train"]["out"]), net, cfg, rep)
    net2, ck = td.load(Path(cfg["train"]["out"]))
    # The phone graph: five NHWC views in 0..1 → one row, each class's most confident view.
    x = torch.rand(5, 64, 64, 3)
    p = Baked(net2)(x)
    norm = (x.permute(0, 3, 1, 2) - torch.tensor(td.IMAGENET_MEAN).view(1, 3, 1, 1)) / torch.tensor(td.IMAGENET_STD).view(1, 3, 1, 1)
    assert p.shape == (1, 3) and torch.allclose(p[0], torch.sigmoid(net2(norm)).max(0).values, atol=1e-5)


@pytest.mark.skipif(not DB.exists(), reason="app food database missing")
def test_every_class_names_a_real_food():
    cfg = config.load(ROOT / "configs" / "dish.yaml")
    db = sqlite3.connect(DB)
    keys = [c["key"] for c in cfg["classes"]]
    assert len(keys) == len(set(keys))
    for c in cfg["classes"]:
        f = c["food"]
        q = ("select 1 from combo where name=?", f[6:]) if f.startswith("combo:") else ("select 1 from food where name=?", f)
        assert db.execute(q[0], (q[1],)).fetchone(), f"{c['key']}: no foods.db row named {f!r}"
        assert 5 <= c["grams"] <= 800 and any(c.get(s) for s in ("khana", "fpb", "commons")), c["key"]


def test_app_export_becomes_multi_label_home_plates(photos, monkeypatch):
    """The app's "Export for retraining" zip → labels.jsonl → multi-label rows that train and are measured apart."""
    import json
    import zipfile
    from PIL import Image
    sys.path.insert(0, str(ROOT / "dataset"))
    import fetch_dish_data as fdd
    monkeypatch.setattr(fdd, "RAW", photos)
    cfg = tiny_cfg(photos)
    cfg["classes"] = [{"key": "c0", "food": "Rajma (kidney bean curry)", "term": "rajma", "grams": 150},
                      {"key": "c1", "food": "Rice, plain (boiled chawal)", "term": "rice", "grams": 180},
                      {"key": "c2", "food": "Dahi (curd, whole milk)", "term": "dahi", "grams": 100}]
    zpath = photos / "kasrazen-fixes-test.zip"
    reads = []
    with zipfile.ZipFile(zpath, "w") as z:
        for i in range(12):
            name = f"{1000 + i}.jpg"
            buf = photos / name
            Image.new("RGB", (96, 96), (120, 40 + i, 40)).save(buf)
            z.write(buf, f"photos/{name}")
            logged = "Rajma (kidney bean curry)|150;Rice, plain (boiled chawal)|200" if i % 2 else None
            reads.append({"at": i, "photo": name, "phone": "Veg pulao|250", "gemini": "Dahi (curd, whole milk)|100;Banana|120",
                          "logged": logged, "agree": 0.0})
        z.writestr("readings.json", json.dumps(reads))
        z.writestr("corrections.json", "[]")
        z.writestr("../evil.txt", "no")                        # never extracted outside the folder
    fdd.fixes(cfg, [str(zpath)])
    out = photos / "fixes" / "kasrazen-fixes-test"
    assert not (photos / "fixes" / "evil.txt").exists() and not (photos / "evil.txt").exists()
    labels = [json.loads(l) for l in (out / "labels.jsonl").read_text().splitlines()]
    assert len(labels) == 12
    assert labels[1]["classes"] == ["c0", "c1"] and labels[1]["label_from"] == "logged"   # the user's plate wins
    assert labels[0]["classes"] == ["c2"] and labels[0]["label_from"] == "gemini"        # banana has no class: dropped

    rows = td.build(cfg)
    home = [r for r in rows if r["source"] == "home"]
    assert len(home) == 12 and all(r["classes"] for r in home)
    ds = td.Photos([r for r in home if len(r["classes"]) == 2][:1], photos, 3, 64, composite_p=1.0, smooth=0.0, seed=1)
    _, y = ds[0]
    assert y.tolist() == [1.0, 1.0, 0.0]                      # both foods, never pasted into a made-up plate
    by = {s: [r for r in rows if r["split"] == s] for s in ("train", "val", "test")}
    net = DishNet("mobilenet_v3_small", 3, pretrained=False, dropout=0.1)
    td.train(net, by, photos, cfg, torch.device("cpu"))
    rep = td.evaluate(net, by, photos, cfg, torch.device("cpu"))
    if any(r["source"] == "home" for r in by["test"]):
        assert set(rep["test_home"]) >= {"precision", "recall", "f1", "exact_plate"}
