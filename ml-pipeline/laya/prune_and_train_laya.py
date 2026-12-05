"""Builds the router's photo set, slices SmolVLM-256M to a few text layers, trains it with soft-CE, then fits a
temperature so its confidence means what it says.

    .venv/bin/python -I laya/prune_and_train_laya.py --build-only     # write work/laya/router.jsonl and show counts
    .venv/bin/python -I laya/prune_and_train_laya.py                  # build + train + calibrate (MPS on the Mac)

Photos: put example images in the folders listed under `data.folders` (sub-folders = one product / scene each,
so all shots of one thing land in the same split). Food photos from the food dataset are added as PLATED_MEAL, and
a share of sharp photos are blurred on the fly as BLURRY_UNUSABLE. Splits are by entity, never by image.

Output `work/laya/router.pt` holds the sliced model, the heads, the fitted temperature and the test metrics
(accuracy, per-route recall, ECE before/after calibration, and PLATED_MEAL precision/recall at the app's 0.85
threshold). export_laya.py turns it into the phone files.
"""
from __future__ import annotations

import json
import random
import sys
from collections import Counter
from dataclasses import asdict
from pathlib import Path

import torch
import torch.nn.functional as F

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
sys.path.insert(0, str(Path(__file__).resolve().parent))
from kz import config, metrics, records  # noqa: E402
from router import Layout, Router, fit_temperature, shuffled, slice_layers, soft_ce  # noqa: E402

IMG = {".jpg", ".jpeg", ".png", ".webp"}
PLATED_THRESHOLD = 0.85   # fuel/Route.kt Router.PLATED_THRESHOLD


# ---------------------------------------------------------------- photo set

def build(cfg: dict) -> list[dict]:
    d = cfg["data"]
    routes = list(cfg["routes"])
    base = config.path(d["images"])
    rng = random.Random(cfg["train"].get("seed", 17))
    rows: list[dict] = []

    def add(img: Path, route: str, entity: str):
        try:
            rel = str(img.resolve().relative_to(base.resolve()))
        except ValueError:
            rel = str(img.resolve())
        rows.append({"image": rel, "route": route, "entity": entity, "quality": 0.0 if route == "BLURRY_UNUSABLE" else 1.0, "blur": 0.0})

    for route, folders in d["folders"].items():
        got = []
        for f in folders:
            root = config.path(f)
            if not root.exists():
                print(f"  (no {root}; skipped)")
                continue
            for p in sorted(root.rglob("*")):
                if p.suffix.lower() in IMG:
                    rel = p.relative_to(root)
                    ent = rel.parts[0] if len(rel.parts) > 1 else rel.stem
                    got.append((p, f"{route}:{f}:{ent}"))
        rng.shuffle(got)
        for p, e in got[: d.get("per_route_max", 1500)]:
            add(p, route, e)

    fr = config.path(d.get("food_records") or "")
    if d.get("food_records") and fr.exists():
        food = list(records.read(fr))
        rng.shuffle(food)
        for r in food[: d.get("food_records_max", 1500)]:
            img = Path(r.image) if Path(r.image).is_absolute() else config.path(d.get("food_images", "data/raw")) / r.image
            if img.exists():
                add(img, "PLATED_MEAL", "food:" + r.entity)   # same entity as in the food set: same split there and here

    # Blurred copies keep their source's entity, so a photo and its blurred twin never straddle splits.
    sharp = [r for r in rows if r["route"] in ("PLATED_MEAL", "BARCODE_PACKAGE", "NUTRITION_LABEL")]
    for r in rng.sample(sharp, int(len(sharp) * d.get("synthetic_blur", 0.25))):
        rows.append({**r, "route": "BLURRY_UNUSABLE", "quality": 0.0, "blur": round(rng.uniform(6, 14), 1)})

    eps = d.get("label_smoothing", 0.05)
    for r in rows:
        r["split"] = records.split_of(r["entity"], seed="laya1")
        k = routes.index(r["route"])
        r["target"] = [1 - eps + eps / len(routes) if i == k else eps / len(routes) for i in range(len(routes))]
    return rows


# ---------------------------------------------------------------- model

def load_backbone(cfg: dict):
    """SmolVLM-256M (Hugging Face download, Apache 2.0) → vision + connector + text decoder, LM head dropped."""
    from PIL import Image
    from transformers import AutoModelForImageTextToText, AutoProcessor

    m = cfg["model"]
    proc = AutoProcessor.from_pretrained(cfg["base"])
    proc.image_processor.do_image_splitting = False
    proc.image_processor.size = {"longest_edge": m["image_size"]}
    full = AutoModelForImageTextToText.from_pretrained(cfg["base"], torch_dtype=torch.float32)
    backbone = full.model
    del full
    kept = slice_layers(backbone, m["keep_layers"], m.get("layer_pick", "first"))
    # The text side: the processor expands <image> into its placeholder tokens; we only need where they sit.
    dummy = Image.new("RGB", (m["image_size"], m["image_size"]))
    ids = proc(text=[f"User:<image>{cfg['question']}\n"], images=[[dummy]], return_tensors="pt")["input_ids"][0].tolist()
    img_id = backbone.config.image_token_id
    where = [i for i, t in enumerate(ids) if t == img_id]
    if not where or where[-1] - where[0] + 1 != len(where):
        raise SystemExit("image tokens are not one contiguous block; set image_size so the processor makes a single tile")
    opts = [proc.tokenizer(f"- {txt}\n", add_special_tokens=False)["input_ids"] for txt in cfg["routes"].values()]
    layout = Layout(prefix_ids=ids, image_span=(where[0], where[-1] + 1), option_ids=opts)
    ip = proc.image_processor
    norm = {"mean": list(ip.image_mean), "std": list(ip.image_std), "size": m["image_size"]}
    return backbone, layout, norm, kept


def pixels(path: Path, norm: dict, blur: float = 0.0) -> torch.Tensor:
    """What the phone does too: stretch to size×size, scale to [0, 1], normalise. Blur only for synthetic examples."""
    from PIL import Image, ImageFilter
    im = Image.open(path).convert("RGB")
    if blur:
        im = im.filter(ImageFilter.GaussianBlur(blur * max(im.size) / 512))
    im = im.resize((norm["size"], norm["size"]), Image.BICUBIC)
    x = torch.frombuffer(bytearray(im.tobytes()), dtype=torch.uint8).view(norm["size"], norm["size"], 3).permute(2, 0, 1).float() / 255
    return (x - torch.tensor(norm["mean"]).view(3, 1, 1)) / torch.tensor(norm["std"]).view(3, 1, 1)


def device_of(name: str) -> torch.device:
    if name != "auto":
        return torch.device(name)
    if torch.cuda.is_available():
        return torch.device("cuda")
    return torch.device("mps" if torch.backends.mps.is_available() else "cpu")


@torch.no_grad()
def cache_features(r: Router, rows: list[dict], base: Path, norm: dict, dev, bs: int = 16, loader=pixels) -> torch.Tensor:
    out = []
    for i in range(0, len(rows), bs):
        chunk = rows[i:i + bs]
        pv = torch.stack([loader(Path(x["image"]) if Path(x["image"]).is_absolute() else base / x["image"], norm, x["blur"]) for x in chunk]).to(dev)
        out.append(r.image_features(pv).half().cpu())
    return torch.cat(out)


# ---------------------------------------------------------------- train / calibrate / measure

def train(r: Router, feats: dict, rows: dict, cfg: dict, dev) -> dict:
    t, m = cfg["train"], cfg["model"]
    bb = r.backbone
    for p in bb.parameters():
        p.requires_grad = False
    body = list(bb.text_model.layers.parameters()) + list(bb.text_model.norm.parameters())
    if m.get("train_connector"):
        body += list(bb.connector.parameters())
    for p in body:
        p.requires_grad = True
    heads = list(r.choice.parameters()) + list(r.quality.parameters())
    opt = torch.optim.AdamW([{"params": body, "lr": t["lr"]}, {"params": heads, "lr": t["head_lr"]}], weight_decay=t.get("weight_decay", 0.01))
    rng = random.Random(t.get("seed", 17))
    tr = rows["train"]
    tgt = torch.tensor([x["target"] for x in tr])
    q = torch.tensor([x["quality"] for x in tr])
    steps = t["epochs"] * ((len(tr) + t["batch_size"] - 1) // t["batch_size"])
    sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=[t["lr"], t["head_lr"]], total_steps=max(1, steps), pct_start=0.1)
    best, best_state = -1.0, None
    for ep in range(t["epochs"]):
        r.train()
        idx = list(range(len(tr)))
        rng.shuffle(idx)
        tot = 0.0
        for i in range(0, len(idx), t["batch_size"]):
            b = idx[i:i + t["batch_size"]]
            logits, ql = r(feats["train"][b].float().to(dev), order=shuffled(r.n, rng))
            loss = soft_ce(logits, tgt[b].to(dev)) + m.get("score_weight", 0.3) * F.binary_cross_entropy_with_logits(ql, q[b].to(dev))
            opt.zero_grad(); loss.backward()
            torch.nn.utils.clip_grad_norm_(body + heads, 1.0)
            opt.step(); sched.step()
            tot += loss.item() * len(b)
        acc = accuracy(r, feats["val"], rows["val"], dev) if rows["val"] else float("nan")
        print(f"epoch {ep}: loss {tot / len(tr):.4f}  val acc {acc:.3f}")
        if not rows["val"] or acc > best:
            best = acc
            best_state = {k: v.detach().clone() for k, v in r.state_dict().items()}
    if best_state:
        r.load_state_dict(best_state)
    return {"val_acc": best}


@torch.no_grad()
def logits_of(r: Router, feats: torch.Tensor, dev, bs: int = 32) -> torch.Tensor:
    r.eval()
    return torch.cat([r(feats[i:i + bs].float().to(dev))[0].cpu() for i in range(0, len(feats), bs)]) if len(feats) else torch.zeros(0, r.n)


def accuracy(r: Router, feats, rows, dev) -> float:
    lg = logits_of(r, feats, dev)
    y = torch.tensor([x["target"] for x in rows]).argmax(-1)
    return float((lg.argmax(-1) == y).float().mean()) if len(rows) else float("nan")


def measure(probs: torch.Tensor, rows: list[dict], routes: list[str]) -> dict:
    """Accuracy, per-route recall, confusion, ECE, and PLATED_MEAL at the app's threshold."""
    if not rows:
        return {}
    y = torch.tensor([x["target"] for x in rows]).argmax(-1)
    pred = probs.argmax(-1)
    conf = [[int(((y == i) & (pred == j)).sum()) for j in range(len(routes))] for i in range(len(routes))]
    pi = routes.index("PLATED_MEAL")
    go = probs[:, pi] >= PLATED_THRESHOLD
    plated = y == pi
    return {
        "n": len(rows), "accuracy": float((pred == y).float().mean()),
        "recall": {routes[i]: (conf[i][i] / sum(conf[i])) if sum(conf[i]) else None for i in range(len(routes))},
        "confusion": conf,
        "ece": metrics.ece(probs.tolist(), y.tolist()),
        "plated_at_threshold": {"precision": float((go & plated).sum() / go.sum()) if go.any() else None,
                                "recall": float((go & plated).sum() / plated.sum()) if plated.any() else None},
    }


def calibrate_and_measure(r: Router, feats: dict, rows: dict, routes: list[str], dev) -> dict:
    out = {}
    test_logits = logits_of(r, feats["test"], dev)
    out["test_uncalibrated"] = measure(F.softmax(test_logits, -1), rows["test"], routes)
    if rows["calib"]:
        cl = logits_of(r, feats["calib"], dev)
        y = torch.tensor([x["target"] for x in rows["calib"]]).argmax(-1)
        r.log_t.fill_(fit_temperature(cl, y))
    out["temperature"] = float(r.log_t.exp())
    out["test"] = measure(F.softmax(test_logits / r.log_t.exp().cpu(), -1), rows["test"], routes)
    return out


def save(path: Path, r: Router, layout: Layout, norm: dict, routes: list[str], kept: list[int], report: dict):
    path.parent.mkdir(parents=True, exist_ok=True)
    state = {k: (v.half() if v.is_floating_point() and k != "log_t" else v) for k, v in r.state_dict().items()}
    torch.save({"config": r.backbone.config.to_dict(), "layout": asdict(layout), "norm": norm, "routes": routes,
                "kept_layers": kept, "state": state, "report": report}, path)


def load(path: Path, dev="cpu") -> tuple[Router, dict]:
    from transformers import Idefics3Config, Idefics3Model
    ck = torch.load(path, map_location="cpu", weights_only=False)
    bb = Idefics3Model(Idefics3Config(**ck["config"]))
    r = Router(bb, Layout(**{**ck["layout"], "image_span": tuple(ck["layout"]["image_span"])}), len(ck["routes"]))
    r.load_state_dict({k: v.float() for k, v in ck["state"].items()})
    return r.to(dev).eval(), ck


def main():
    ap = config.parser(__doc__, "laya_router.yaml")
    ap.add_argument("--build-only", action="store_true")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)
    rows = build(cfg)
    if not rows:
        raise SystemExit("no photos found: fill the folders under data.folders (see the README)")
    out = config.path(cfg["data"]["jsonl"]); out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("".join(json.dumps(r) + "\n" for r in rows))
    print(f"{len(rows)} photos → {out}")
    for s in records.SPLITS:
        print(f"  {s:6} {dict(Counter(r['route'] for r in rows if r['split'] == s))}")
    missing = [k for k in cfg["routes"] if not any(r["route"] == k for r in rows)]
    if missing:
        print("no photos for:", ", ".join(missing), "(the router can't learn a route it never sees)")
    if a.build_only:
        return
    if missing:
        raise SystemExit("add photos for every route before training")
    dev = device_of(cfg["train"].get("device", "auto"))
    backbone, layout, norm, kept = load_backbone(cfg)
    routes = list(cfg["routes"])
    r = Router(backbone, layout, len(routes)).to(dev)
    base = config.path(cfg["data"]["images"])
    by = {s: [x for x in rows if x["split"] == s] for s in records.SPLITS}
    if cfg["model"].get("train_connector"):
        raise SystemExit("train_connector: true needs on-the-fly features; not wired up in this version (keep it false)")
    print(f"caching image features on {dev} …")
    feats = {s: cache_features(r, by[s], base, norm, dev) for s in records.SPLITS}
    n_img = feats["train"].shape[1]
    if n_img != layout.image_span[1] - layout.image_span[0]:
        raise SystemExit(f"{n_img} image features vs {layout.image_span[1] - layout.image_span[0]} placeholder tokens")
    rep = train(r, feats, by, cfg, dev)
    rep.update(calibrate_and_measure(r, feats, by, routes, dev))
    print(json.dumps({k: rep[k] for k in ("val_acc", "temperature")}, indent=1))
    print(json.dumps(rep["test"], indent=1))
    save(config.path(cfg["train"]["out"]), r.cpu(), layout, norm, routes, kept, rep)
    print(f"saved → {config.path(cfg['train']['out'])}")


if __name__ == "__main__":
    main()
