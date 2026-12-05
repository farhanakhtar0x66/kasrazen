"""A tiny random SmolVLM-shaped router trains, calibrates, saves, reloads and exports to ONNX (fp32/INT8/INT4)
with the same answers. No download: the backbone is built from a small config."""
import random
import sys
from pathlib import Path

import pytest
import torch

ROOT = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(ROOT), str(ROOT / "laya")]
transformers = pytest.importorskip("transformers")
from router import Baked, Layout, Router, fit_temperature, slice_layers, soft_ce  # noqa: E402
import prune_and_train_laya as pt  # noqa: E402

ROUTES = ["PLATED_MEAL", "BARCODE_PACKAGE", "NUTRITION_LABEL", "BLURRY_UNUSABLE", "NOT_FOOD"]
IMG_TOK = 299


def tiny():
    from transformers import Idefics3Config, Idefics3Model
    cfg = Idefics3Config(
        vision_config=dict(hidden_size=32, intermediate_size=64, num_hidden_layers=2, num_attention_heads=2, image_size=64, patch_size=16),
        text_config=dict(model_type="llama", hidden_size=48, intermediate_size=96, num_hidden_layers=6, num_attention_heads=4,
                         num_key_value_heads=2, vocab_size=300),
        scale_factor=2, image_token_id=IMG_TOK)
    torch.manual_seed(0)
    bb = Idefics3Model(cfg)
    kept = slice_layers(bb, 3, "spread")
    # 64 px / 16 px patches = 16 patches, pixel shuffle 2 → 4 image tokens
    layout = Layout(prefix_ids=[1, 2, 3] + [IMG_TOK] * 4 + [7, 8], image_span=(3, 7),
                    option_ids=[[10 + k, 20 + k, 30] for k in range(len(ROUTES))])
    return Router(bb, layout, len(ROUTES)), kept


def test_slicing_keeps_requested_layers():
    r, kept = tiny()
    assert kept == [0, 2, 5]
    assert len(r.backbone.text_model.layers) == 3 and r.backbone.config.text_config.num_hidden_layers == 3


def test_logits_do_not_depend_on_option_order():
    r, _ = tiny()
    r.eval()
    f = torch.randn(2, 4, 48)
    a, _ = r(f, order=[0, 1, 2, 3, 4])
    b, _ = r(f, order=[4, 2, 0, 3, 1])
    assert a.shape == (2, 5)
    # Not equal in general (the model sees a different sequence), but each logit must stay with its own route:
    # a constant head makes this exact.
    torch.nn.init.zeros_(r.choice[2].weight)
    torch.nn.init.constant_(r.choice[2].bias, 0.0)
    a, _ = r(f, order=[0, 1, 2, 3, 4]); b, _ = r(f, order=[4, 2, 0, 3, 1])
    assert torch.allclose(a, b)


def test_temperature_fit_is_clamped_and_sensible():
    torch.manual_seed(1)
    y = torch.randint(0, 5, (400,))
    logits = torch.randn(400, 5)                # noisy: right about half the time
    logits[torch.arange(400), y] += 1.0
    assert 0.0 < fit_temperature(logits * 8, y) <= float(torch.log(torch.tensor(10.0)))   # overconfident → T > 1
    assert fit_temperature(logits / 8, y) < 0.0                                          # underconfident → T < 1


def _images(tmp: Path, n: int):
    """Colour says the route, so a tiny model can learn it."""
    from PIL import Image
    colours = [(200, 60, 40), (40, 200, 60), (40, 60, 200), (128, 128, 128), (220, 220, 40)]
    rows = []
    rng = random.Random(0)
    for i in range(n):
        k = i % 5
        c = tuple(max(0, min(255, v + rng.randint(-20, 20))) for v in colours[k])
        p = tmp / f"{i}.png"
        Image.new("RGB", (64, 64), c).save(p)
        t = [0.01] * 5; t[k] = 0.96
        rows.append({"image": str(p), "route": ROUTES[k], "entity": f"e{i}", "quality": 1.0, "blur": 0.0, "target": t})
    return rows


def test_train_calibrate_save_load_export(tmp_path):
    r, kept = tiny()
    norm = {"mean": [0.5] * 3, "std": [0.5] * 3, "size": 64}
    rows = _images(tmp_path, 100)
    by = {"train": rows[:60], "val": rows[60:75], "calib": rows[75:85], "test": rows[85:]}
    feats = {s: pt.cache_features(r, by[s], tmp_path, norm, "cpu") for s in by}
    cfg = {"train": {"epochs": 40, "batch_size": 10, "lr": 3e-3, "head_lr": 1e-2, "seed": 0}, "model": {"score_weight": 0.3}}
    pt.train(r, feats, by, cfg, "cpu")
    rep = pt.calibrate_and_measure(r, feats, by, ROUTES, "cpu")
    assert rep["test"]["accuracy"] >= 0.6, rep            # chance is 0.2; a 3-layer random model learns colour
    assert 0.1 <= rep["temperature"] <= 10

    ck = tmp_path / "router.pt"
    pt.save(ck, r, r.layout, norm, ROUTES, kept, rep)
    r2, meta = pt.load(ck)
    assert meta["routes"] == ROUTES
    px = torch.stack([pt.pixels(Path(x["image"]), norm) for x in by["test"]])
    p1 = Baked(r.eval())(px)[0]
    p2 = Baked(r2)(px)[0]
    assert (p1.argmax(-1) == p2.argmax(-1)).all()           # fp16 storage keeps the answers

    pytest.importorskip("onnxruntime")
    import export_laya as ex
    fp32 = ex.onnx_fp32(Baked(r2), 64, tmp_path / "r.onnx")
    for f in (fp32, ex.onnx_int8(fp32, tmp_path / "r8.onnx"), ex.onnx_int4(fp32, tmp_path / "r4.onnx")):
        ms, run = ex.bench_onnx(f, 64, 3, 1)
        out = torch.tensor(run(px[:1]))
        assert out.shape == (1, 5) and abs(float(out.sum()) - 1) < 1e-3
        assert int(out.argmax()) == int(p2[0].argmax()), f.name


def test_soft_ce_matches_ce_for_one_hot():
    logits = torch.randn(4, 5)
    y = torch.tensor([0, 3, 1, 4])
    assert torch.allclose(soft_ce(logits, torch.nn.functional.one_hot(y, 5).float()), torch.nn.functional.cross_entropy(logits, y))
