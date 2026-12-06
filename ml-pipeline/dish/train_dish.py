"""Trains DishNet (dish/dishnet.py) on the dish photo set (configs/dish.yaml), then fits the score threshold on validation
plates and measures the test split the way the phone runs it (whole photo + four tiles, most confident view).

    .venv/bin/python -I dish/train_dish.py --build-only     # write work/dish/rows.jsonl and show photos per class
    .venv/bin/python -I dish/train_dish.py                  # build + train + threshold + test (MPS on the Mac)

Training mixes single-dish photos with made-up plates: 2–4 dishes pasted as katoris on a plate, labelled with all of
them (`data.composite_p`). Khana and Commons photos show one dish each; the plates teach "rajma + rice + dahi".

Output work/dish/dishnet.pt: weights, classes, threshold and test metrics:
- singles: top-1 / top-3 on held-out single-dish photos (per class too)
- plates:  micro precision / recall / F1 and exact-plate rate on held-out made-up plates (2–4 dishes)
"""
from __future__ import annotations

import hashlib
import json
import math
import random
import sys
from collections import Counter, defaultdict
from pathlib import Path

import torch
import torch.nn.functional as F

ROOT = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(ROOT), str(Path(__file__).resolve().parent)]
from kz import config  # noqa: E402
from dishnet import IMAGENET_MEAN, IMAGENET_STD, DishNet, views  # noqa: E402

IMG = {".jpg", ".jpeg", ".png", ".webp"}


# ---------------------------------------------------------------- photo set

def split_of(entity: str, val: float, test: float) -> str:
    h = int(hashlib.sha1(entity.encode()).hexdigest()[:8], 16) / 0xFFFFFFFF
    return "test" if h < test else "val" if h < test + val else "train"


def build(cfg: dict) -> list[dict]:
    """One row per photo: image path (relative to data.root), class index, entity, source, split."""
    d = cfg["data"]
    root = config.path(d["root"])
    keys = [c["key"] for c in cfg["classes"]]
    by_label = {}
    for i, c in enumerate(cfg["classes"]):
        for l in c.get("khana", []):
            by_label[("khana", l)] = i
        for l in c.get("fpb", []):
            by_label[("fpb", l)] = i
    rows: list[dict] = []

    def add(p: Path, i: int, entity: str, source: str, split: str | None = None):
        rows.append({"image": str(p.relative_to(root)), "cls": i, "entity": entity, "source": source,
                     "split": split or split_of(entity, d["val_frac"], d["test_frac"])})

    kh = root / "khana" / "images"
    if kh.exists():
        for p in kh.rglob("*"):
            # Khana's files are bare hashes (JPEGs without an extension); the tarball also carries macOS "._" twins.
            if p.name.startswith(".") or not p.is_file() or (p.suffix and p.suffix.lower() not in IMG):
                continue
            label = p.parent.name.replace("_", " ").lower()
            i = by_label.get(("khana", label))
            if i is None:
                continue
            parts = {q.lower() for q in p.parts}
            own = "test" if "test" in parts else "val" if parts & {"val", "valid", "validation"} else None
            add(p, i, "khana:" + p.name, "khana", own if own else None)
    cm = root / "commons"
    if cm.exists():
        for i, k in enumerate(keys):
            for p in sorted((cm / k).glob("*")):
                if p.suffix.lower() in IMG:
                    add(p, i, "commons:" + p.stem, "commons")
    fc = root / "fpb" / "crops"
    if fc.exists():
        for cls_dir in sorted(fc.iterdir()):
            i = by_label.get(("fpb", cls_dir.name))
            if i is None:
                continue
            for p in sorted(cls_dir.glob("*.jpg")):
                # Several photos (and angles) of one weighed portion share a split: "<class>_<size>_RGB_…".
                ent = p.stem.split("_RGB")[0]
                add(p, i, "fpb:" + ent, "fpb")
    # Real home plates the app exported (dataset/fetch_dish_data.py fixes): several classes each, labelled by what the
    # user logged or, failing that, what Gemini said. Never capped: they're the photos most like the phone's.
    key_idx = {k: i for i, k in enumerate(keys)}
    for lab in sorted((root / "fixes").glob("*/labels.jsonl")) if (root / "fixes").exists() else []:
        for line in lab.read_text().splitlines():
            r = json.loads(line)
            cls = [key_idx[k] for k in r["classes"] if k in key_idx]
            p = root / r["image"]
            if cls and p.exists():
                ent = "home:" + p.name
                rows.append({"image": str(p.relative_to(root)), "cls": cls[0], "classes": cls, "entity": ent, "source": "home",
                             "split": split_of(ent, d["val_frac"], d["test_frac"])})
    # Cap each class's training photos, so Khana's ~1,600 a dish don't drown the classes Commons fills.
    rng = random.Random(cfg["train"]["seed"])
    rng.shuffle(rows)
    seen: Counter = Counter()
    kept = []
    for r in rows:
        if r["split"] == "train" and r["source"] != "home":
            if seen[r["cls"]] >= d["per_class_max"]:
                continue
            seen[r["cls"]] += 1
        kept.append(r)
    return kept


# ---------------------------------------------------------------- images and made-up plates

def open_rgb(path: Path, size: int):
    from PIL import Image, ImageOps
    im = Image.open(path)
    im.draft("RGB", (size, size))
    return ImageOps.exif_transpose(im).convert("RGB")


def to_tensor(im, size: int | None = None) -> torch.Tensor:
    """CHW float in 0..1 (stretched to size×size if given), as the app hands pixels to the model."""
    from PIL import Image
    if size:
        im = im.resize((size, size), Image.BILINEAR)
    w, h = im.size
    return torch.frombuffer(bytearray(im.tobytes()), dtype=torch.uint8).view(h, w, 3).permute(2, 0, 1).float() / 255


def normalise(x: torch.Tensor) -> torch.Tensor:
    return (x - torch.tensor(IMAGENET_MEAN).view(3, 1, 1)) / torch.tensor(IMAGENET_STD).view(3, 1, 1)


TABLES = [(120, 84, 56), (158, 120, 86), (200, 190, 175), (60, 60, 64), (225, 225, 220), (95, 70, 50), (180, 150, 120)]
PLATES = [(238, 238, 235), (205, 208, 212), (190, 192, 196), (245, 240, 230), (170, 172, 176)]   # white, steel, bone


def plate(images: list, rng: random.Random, canvas: int):
    """Pastes 2–4 dish photos as round katoris / mounds on a plate: a thali the dataset doesn't have."""
    from PIL import Image, ImageDraw, ImageFilter
    bg = Image.new("RGB", (canvas, canvas), rng.choice(TABLES))
    d = ImageDraw.Draw(bg)
    cx, cy = canvas / 2 + rng.uniform(-0.05, 0.05) * canvas, canvas / 2 + rng.uniform(-0.05, 0.05) * canvas
    R = canvas * rng.uniform(0.44, 0.52)
    d.ellipse((cx - R, cy - R, cx + R, cy + R), fill=rng.choice(PLATES))
    k = len(images)
    start = rng.uniform(0, 2 * math.pi)
    ring = R * (0.0 if k == 1 else rng.uniform(0.42, 0.52))
    for j, im in enumerate(images):
        a = start + 2 * math.pi * j / k
        r = R * rng.uniform(0.34, 0.46) if k > 2 else R * rng.uniform(0.42, 0.5)
        x, y = cx + ring * math.cos(a), cy + ring * math.sin(a)
        side = int(2 * r)
        w, h = im.size
        s = min(w, h) * rng.uniform(0.6, 0.95)            # the middle of the photo: the food, not its plate
        im = im.crop(((w - s) / 2, (h - s) / 2, (w + s) / 2, (h + s) / 2)).resize((side, side), Image.BILINEAR)
        mask = Image.new("L", (side, side), 0)
        ImageDraw.Draw(mask).ellipse((1, 1, side - 2, side - 2), fill=255)
        bg.paste(im, (int(x - r), int(y - r)), mask.filter(ImageFilter.GaussianBlur(2)))
    return bg


class Photos(torch.utils.data.Dataset):
    """Training samples: a single photo (augmented) or, with probability composite_p, a made-up plate of 2–4 dishes."""

    def __init__(self, rows: list[dict], root: Path, n: int, size: int, composite_p: float, smooth: float, seed: int):
        self.rows, self.root, self.n, self.size, self.cp, self.smooth, self.seed = rows, root, n, size, composite_p, smooth, seed
        self.by_cls = defaultdict(list)
        for i, r in enumerate(rows):
            self.by_cls[r["cls"]].append(i)
        self.aug = None

    def _aug(self):
        if self.aug is None:
            from torchvision.transforms import v2 as T
            self.aug = T.Compose([T.RandomResizedCrop(self.size, scale=(0.4, 1.0), ratio=(0.75, 1.33), antialias=True),
                                  T.RandomHorizontalFlip(), T.RandomRotation(15), T.ColorJitter(0.35, 0.35, 0.3, 0.03)])
        return self.aug

    def __len__(self):
        return len(self.rows)

    def target(self, classes) -> torch.Tensor:
        y = torch.zeros(self.n)
        for c in classes:
            y[c] = 1.0 - self.smooth
        return y

    def __getitem__(self, i):
        rng = random.Random(torch.initial_seed() * 1000003 + i)
        r = self.rows[i]
        if r.get("source") != "home" and rng.random() < self.cp:
            pool = [c for c in self.by_cls if c != r["cls"]]
            k = min(rng.choice([2, 3, 3, 4]), len(pool) + 1)
            others = rng.sample(pool, k - 1)
            picks = [r] + [self.rows[rng.choice(self.by_cls[c])] for c in others]
            im = plate([open_rgb(self.root / p["image"], self.size * 2) for p in picks], rng, self.size * 2)
            classes = [p["cls"] for p in picks]
        else:
            im = open_rgb(self.root / r["image"], self.size * 2)
            classes = r.get("classes", [r["cls"]])
        x = to_tensor(self._aug()(im), self.size)
        return normalise(x), self.target(classes)


def eval_plates(rows: list[dict], n: int, seed: int) -> list[list[int]]:
    """Fixed made-up plates from held-out photos: indices into rows, 2–4 different dishes each."""
    rng = random.Random(seed)
    by = defaultdict(list)
    for i, r in enumerate(rows):
        by[r["cls"]].append(i)
    cls = sorted(by)
    out = []
    for _ in range(n):
        k = rng.choice([2, 3, 4])
        out.append([rng.choice(by[c]) for c in rng.sample(cls, min(k, len(cls)))])
    return out


# ---------------------------------------------------------------- phone-style prediction and metrics

class EvalSet(torch.utils.data.Dataset):
    """Held-out single photos, the way the phone sees them: the whole photo at 2× size (views() cuts the tiles)."""

    def __init__(self, rows, root, size):
        self.rows, self.root, self.size = rows, root, size

    def __len__(self):
        return len(self.rows)

    def __getitem__(self, i):
        return to_tensor(open_rgb(self.root / self.rows[i]["image"], self.size * 2), self.size * 2)


class PlateSet(torch.utils.data.Dataset):
    """Held-out made-up plates (indices into rows), rendered the same way every time."""

    def __init__(self, rows, root, plates, size, seed):
        self.rows, self.root, self.plates, self.size, self.seed = rows, root, plates, size, seed

    def __len__(self):
        return len(self.plates)

    def __getitem__(self, j):
        big = self.size * 2
        im = plate([open_rgb(self.root / self.rows[p]["image"], big) for p in self.plates[j]], random.Random(self.seed * 100003 + j), big)
        return to_tensor(im, big)


@torch.no_grad()
def predict(net: DishNet, ds, size: int, tile: float, dev, workers: int) -> torch.Tensor:
    """Per-sample class probabilities: sigmoid per view, most confident of the five views (as Baked does)."""
    net.eval()
    out = []
    dl = torch.utils.data.DataLoader(ds, batch_size=32, num_workers=workers)
    for x in dl:
        v = views(x, tile, size)
        v = (v - torch.tensor(IMAGENET_MEAN).view(1, 3, 1, 1)) / torch.tensor(IMAGENET_STD).view(1, 3, 1, 1)
        p = torch.sigmoid(net(v.to(dev)).float().cpu() * torch.exp(-net.log_t.cpu()))
        out.append(p.view(len(x), 5, -1).max(1).values)
    return torch.cat(out) if out else torch.zeros(0, net.n)


def singles_metrics(p: torch.Tensor, rows: list[dict], keys: list[str]) -> dict:
    y = torch.tensor([r["cls"] for r in rows])
    top3 = p.topk(3, -1).indices
    per = {}
    for c in sorted(set(y.tolist())):
        m = y == c
        per[keys[c]] = {"n": int(m.sum()), "top1": round(float((top3[m, 0] == c).float().mean()), 3)}
    return {"n": len(rows), "top1": round(float((top3[:, 0] == y).float().mean()), 4),
            "top3": round(float((top3 == y[:, None]).any(-1).float().mean()), 4), "per_class": per}


def plate_metrics(p: torch.Tensor, plates: list[list[int]], rows: list[dict], t: float) -> dict:
    tp = fp = fn = exact = 0
    for probs, ps in zip(p, plates):
        truth = {rows[i]["cls"] for i in ps}
        pred = set(torch.nonzero(probs >= t).flatten().tolist())
        tp += len(truth & pred); fp += len(pred - truth); fn += len(truth - pred)
        exact += pred == truth
    prec, rec = tp / max(tp + fp, 1), tp / max(tp + fn, 1)
    return {"n": len(plates), "threshold": round(t, 3), "precision": round(prec, 4), "recall": round(rec, 4),
            "f1": round(2 * prec * rec / max(prec + rec, 1e-9), 4), "exact_plate": round(exact / max(len(plates), 1), 4)}


def best_threshold(p, plates, rows) -> float:
    return max((plate_metrics(p, plates, rows, t / 100)["f1"], t / 100) for t in range(15, 90, 2))[1]


# ---------------------------------------------------------------- training

def device_of(name: str) -> torch.device:
    if name != "auto":
        return torch.device(name)
    if torch.backends.mps.is_available():
        return torch.device("mps")
    return torch.device("cuda" if torch.cuda.is_available() else "cpu")


def train(net: DishNet, rows: dict, root: Path, cfg: dict, dev) -> dict:
    t, m, d = cfg["train"], cfg["model"], cfg["data"]
    size, n = m["image_size"], net.n
    torch.manual_seed(t["seed"]); random.seed(t["seed"])
    ds = Photos(rows["train"], root, n, size, d["composite_p"], t["label_smoothing"], t["seed"])
    # Every web class is drawn equally often (each sums to weight 1). Real home plates, the photos most like the
    # phone's, together weigh as much as `home_weight` classes.
    count = Counter(r["cls"] for r in rows["train"] if r.get("source") != "home")
    n_home = sum(1 for r in rows["train"] if r.get("source") == "home")
    home_w = t.get("home_weight", 4.0)
    w = [home_w / n_home if r.get("source") == "home" else 1.0 / count[r["cls"]] for r in rows["train"]]
    per_epoch = min(len(rows["train"]), t.get("samples_per_epoch", 60000))
    sampler = torch.utils.data.WeightedRandomSampler(w, per_epoch, replacement=True, generator=torch.Generator().manual_seed(t["seed"]))
    tr = torch.utils.data.DataLoader(ds, batch_size=t["batch_size"], sampler=sampler, num_workers=t["workers"],
                                     persistent_workers=t["workers"] > 0, drop_last=True)
    vrows = rows["val"][: t.get("val_singles", 3000)]
    opt = torch.optim.AdamW([{"params": net.backbone_params(), "lr": t["lr"]},
                             {"params": net.head_params(), "lr": t["head_lr"]}], weight_decay=t["weight_decay"])
    steps = max(1, t["epochs"] * len(tr))
    sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=[t["lr"], t["head_lr"]], total_steps=steps, pct_start=0.1)
    best, best_state, hist = -1.0, None, []
    import time
    for ep in range(t["epochs"]):
        net.train()
        tot = k = 0
        t0 = time.time()
        for x, y in tr:
            x, y = x.to(dev, non_blocking=True), y.to(dev, non_blocking=True)
            loss = F.binary_cross_entropy_with_logits(net(x), y)
            opt.zero_grad(set_to_none=True); loss.backward(); opt.step(); sched.step()
            tot += float(loss) * len(x); k += len(x)
        ps = predict(net, EvalSet(vrows, root, size), size, cfg["infer"]["tiles"], dev, t["workers"])
        s = singles_metrics(ps, vrows, [c["key"] for c in cfg["classes"]])
        hist.append({"epoch": ep + 1, "loss": round(tot / max(k, 1), 5), "val_top1": s["top1"], "val_top3": s["top3"],
                     "min": round((time.time() - t0) / 60, 1)})
        print(f"  epoch {ep + 1}/{t['epochs']}  loss {tot / max(k, 1):.5f}  val top1 {s['top1']}  top3 {s['top3']}  ({hist[-1]['min']} min)", flush=True)
        if s["top1"] > best:
            best, best_state = s["top1"], {kk: v.detach().cpu().clone() for kk, v in net.state_dict().items()}
            save(config.path(t["out"]).with_suffix(".partial.pt"), net, cfg, {"history": hist})
    if best_state:
        net.load_state_dict(best_state)
    return {"history": hist, "best_val_top1": best}


def plates_probs(net, rows, plates, root, size, tile, dev, workers):
    return predict(net, PlateSet(rows, root, plates, size, 7), size, tile, dev, workers)


def evaluate(net: DishNet, rows: dict, root: Path, cfg: dict, dev) -> dict:
    t, size, tile = cfg["train"], cfg["model"]["image_size"], cfg["infer"]["tiles"]
    keys = [c["key"] for c in cfg["classes"]]
    web = {s: [r for r in rows[s] if r.get("source") != "home"] for s in ("val", "test")}
    home = {s: [r for r in rows[s] if r.get("source") == "home"] for s in ("val", "test")}
    vplates = eval_plates(web["val"], t.get("val_plates", 600), t["seed"])
    thr = best_threshold(plates_probs(net, web["val"], vplates, root, size, tile, dev, t["workers"]), vplates, web["val"])
    if len(home["val"]) >= t.get("home_min_val", 20):
        # Enough real plates: tune the threshold on them instead of made-up plates.
        hp = predict(net, EvalSet(home["val"], root, size), size, tile, dev, t["workers"])
        thr = max((home_metrics(hp, home["val"], x / 100)["f1"], x / 100) for x in range(15, 90, 2))[1]
    tplates = eval_plates(web["test"], t.get("test_plates", 1000), t["seed"] + 1)
    ps = predict(net, EvalSet(web["test"], root, size), size, tile, dev, t["workers"])
    pp = plates_probs(net, web["test"], tplates, root, size, tile, dev, t["workers"])
    out = {"threshold": thr, "test_singles": singles_metrics(ps, web["test"], keys),
           "test_plates": plate_metrics(pp, tplates, web["test"], thr)}
    if home["test"]:
        out["test_home"] = home_metrics(predict(net, EvalSet(home["test"], root, size), size, tile, dev, t["workers"]), home["test"], thr)
    return out


def home_metrics(p: torch.Tensor, rows: list[dict], t: float) -> dict:
    """Real home plates against their labels (logged, else Gemini): micro precision / recall / F1, exact plates."""
    tp = fp = fn = exact = 0
    for probs, r in zip(p, rows):
        truth, pred = set(r["classes"]), set(torch.nonzero(probs >= t).flatten().tolist())
        tp += len(truth & pred); fp += len(pred - truth); fn += len(truth - pred); exact += truth == pred
    prec, rec = tp / max(tp + fp, 1), tp / max(tp + fn, 1)
    return {"n": len(rows), "threshold": round(t, 3), "precision": round(prec, 4), "recall": round(rec, 4),
            "f1": round(2 * prec * rec / max(prec + rec, 1e-9), 4), "exact_plate": round(exact / max(len(rows), 1), 4)}


def save(path: Path, net: DishNet, cfg: dict, report: dict):
    path.parent.mkdir(parents=True, exist_ok=True)
    m = cfg["model"]
    torch.save({"arch": m["arch"], "classes": cfg["classes"], "size": m["image_size"], "tile": cfg["infer"]["tiles"],
                "dropout": m.get("dropout", 0.2), "state": {k: v.detach().cpu() for k, v in net.state_dict().items()},
                "report": report}, path)


def load(path: Path, dev="cpu") -> tuple[DishNet, dict]:
    ck = torch.load(path, map_location="cpu", weights_only=False)
    net = DishNet(ck["arch"], len(ck["classes"]), pretrained=False, dropout=ck.get("dropout", 0.2))
    net.load_state_dict(ck["state"])
    return net.to(dev).eval(), ck


def main():
    ap = config.parser(__doc__, "dish.yaml")
    ap.add_argument("--build-only", action="store_true")
    ap.add_argument("--eval-only", action="store_true", help="re-measure work/dish/dishnet.pt")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)
    rows = build(cfg)
    if not rows:
        raise SystemExit("no photos found under data.root; run dataset/fetch_dish_data.py first")
    out = config.path(cfg["work"]) / "rows.jsonl"
    out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w") as f:
        for r in rows:
            f.write(json.dumps(r) + "\n")
    by = {s: [r for r in rows if r["split"] == s] for s in ("train", "val", "test")}
    keys = [c["key"] for c in cfg["classes"]]
    cnt = {s: Counter(r["cls"] for r in v) for s, v in by.items()}
    print("photos:", {s: len(v) for s, v in by.items()}, "by source:", dict(Counter(r["source"] for r in rows)))
    # Home plates train and test too: hold the test ones out of the web-only metrics below.
    thin = [(keys[i], cnt["train"][i]) for i in range(len(keys)) if cnt["train"][i] < 60]
    print("classes with < 60 training photos:", thin)
    if a.build_only:
        return
    dev = device_of(cfg["train"]["device"])
    root = config.path(cfg["data"]["root"])
    if a.eval_only:
        net, _ = load(config.path(cfg["train"]["out"]), dev)
        report = torch.load(config.path(cfg["train"]["out"]), weights_only=False)["report"]
    else:
        missing = [keys[i] for i in range(len(keys)) if cnt["train"][i] == 0]
        if missing:
            print(f"WARNING: no training photos for {missing}; they can never be predicted")
        print(f"training {cfg['model']['arch']} @ {cfg['model']['image_size']} px on {dev}: {len(by['train'])} photos, {len(keys)} classes")
        net = DishNet(cfg["model"]["arch"], len(keys), pretrained=True, dropout=cfg["model"]["dropout"]).to(dev)
        report = train(net, by, root, cfg, dev)
    report.update(evaluate(net, by, root, cfg, dev))
    save(config.path(cfg["train"]["out"]), net, cfg, report)
    brief = {k: v for k, v in report.items() if k not in ("history",)}
    brief["test_singles"] = {k: v for k, v in report["test_singles"].items() if k != "per_class"}
    print(json.dumps(brief, indent=1))
    worst = sorted(report["test_singles"]["per_class"].items(), key=lambda kv: kv[1]["top1"])[:12]
    print("weakest classes:", worst)


if __name__ == "__main__":
    main()
