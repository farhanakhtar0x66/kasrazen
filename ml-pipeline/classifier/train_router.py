"""Trains the classifier router: MobileNetV3 fine-tuned on the route photo set, then a temperature fitted on the
calibration split so its confidence means what it says (the app only wakes the food model at ≥ 0.85).

    .venv/bin/python -I classifier/train_router.py --build-only     # write work/router/router.jsonl and show counts
    .venv/bin/python -I classifier/train_router.py                  # build + train + calibrate (MPS on the Mac)

Photos go in the folders under `data.folders` (sub-folder = one product or scene, so all its shots share a split).
Food-dataset photos are added as PLATED_MEAL and a share of sharp photos are blurred on the fly as BLURRY_UNUSABLE.
The photo set and splits are the same as the SmolVLM router's (kz/routing.py).

Output `work/router/router_cnn.pt`: weights, temperature and test metrics (accuracy, per-route recall, confusion,
ECE before and after calibration, PLATED_MEAL precision/recall at 0.85). export_router.py makes the phone file.
"""
from __future__ import annotations

import json
import random
import sys
from collections import Counter
from pathlib import Path

import torch
import torch.nn.functional as F

ROOT = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(ROOT), str(Path(__file__).resolve().parent)]
from kz import config  # noqa: E402
from kz.routing import build, fit_temperature, measure, soft_ce  # noqa: E402
from net import IMAGENET_MEAN, IMAGENET_STD, RouterNet  # noqa: E402


# ---------------------------------------------------------------- images

def open_rgb(path: Path, size: int, blur: float = 0.0):
    from PIL import Image, ImageFilter, ImageOps
    im = Image.open(path)
    im.draft("RGB", (size * 2, size * 2))               # fast JPEG decode at reduced scale
    im = ImageOps.exif_transpose(im).convert("RGB")
    if blur:
        # An unusable shot is blurred, too dark, or both. Which one is fixed per photo (same in every epoch and
        # in the export check), so a test photo always means the same thing.
        kind = (sum(map(ord, str(path))) + int(blur * 10)) % 3
        if kind in (0, 2):
            im = im.filter(ImageFilter.GaussianBlur(blur * max(im.size) / 512))
        if kind in (1, 2):
            from PIL import ImageEnhance
            im = ImageEnhance.Brightness(im).enhance(0.05 + (blur % 1) * 0.12)
            if kind == 1:
                im = im.filter(ImageFilter.GaussianBlur(0.6 * max(im.size) / 512))   # dark shots are rarely sharp
    return im


def phone_tensor(im, size: int) -> torch.Tensor:
    """What the app does: stretch to size×size (bilinear), RGB in 0..1. Returns NHWC-ready HWC float."""
    from PIL import Image
    im = im.resize((size, size), Image.BILINEAR)
    return torch.frombuffer(bytearray(im.tobytes()), dtype=torch.uint8).view(size, size, 3).float() / 255


def normalise(hwc: torch.Tensor) -> torch.Tensor:
    x = hwc.permute(2, 0, 1)
    return (x - torch.tensor(IMAGENET_MEAN).view(3, 1, 1)) / torch.tensor(IMAGENET_STD).view(3, 1, 1)


class Photos(torch.utils.data.Dataset):
    def __init__(self, rows: list[dict], base: Path, size: int, train: bool):
        self.rows, self.base, self.size, self.train = rows, base, size, train
        if train:
            from torchvision.transforms import v2 as T
            # No flips: mirrored print would teach the label/package routes text that never occurs.
            self.aug = T.Compose([T.RandomResizedCrop(size, scale=(0.45, 1.0), ratio=(0.7, 1.4), antialias=True),
                                  T.RandomRotation(10), T.ColorJitter(0.35, 0.35, 0.3, 0.04)])

    def __len__(self):
        return len(self.rows)

    def __getitem__(self, i):
        r = self.rows[i]
        p = Path(r["image"]) if Path(r["image"]).is_absolute() else self.base / r["image"]
        im = open_rgb(p, self.size, r.get("blur", 0.0))
        if self.train:
            im = self.aug(im)
        x = normalise(phone_tensor(im, self.size))
        return x, torch.tensor(r["target"]), torch.tensor(float(r["quality"]))


# ---------------------------------------------------------------- training

def device_of(name: str) -> torch.device:
    if name != "auto":
        return torch.device(name)
    if torch.backends.mps.is_available():
        return torch.device("mps")
    return torch.device("cuda" if torch.cuda.is_available() else "cpu")


def loader(rows, base, size, train, t) -> torch.utils.data.DataLoader:
    ds = Photos(rows, base, size, train)
    sampler = None
    if train and t.get("balance", True):
        n = Counter(r["route"] for r in rows)
        w = [1.0 / n[r["route"]] for r in rows]
        sampler = torch.utils.data.WeightedRandomSampler(w, num_samples=len(rows), replacement=True,
                                                         generator=torch.Generator().manual_seed(t.get("seed", 17)))
    return torch.utils.data.DataLoader(ds, batch_size=t["batch_size"], shuffle=train and sampler is None, sampler=sampler,
                                       num_workers=t.get("workers", 0), drop_last=False)


@torch.no_grad()
def predict(net: RouterNet, dl, dev) -> tuple[torch.Tensor, torch.Tensor]:
    net.eval()
    out_l, out_q = [], []
    for x, _, _ in dl:
        lg, q = net(x.to(dev))
        out_l.append(lg.float().cpu()); out_q.append(q.float().cpu())
    return (torch.cat(out_l) if out_l else torch.zeros(0, net.n)), (torch.cat(out_q) if out_q else torch.zeros(0))


def train(net: RouterNet, rows: dict, base: Path, cfg: dict, dev) -> dict:
    t, m = cfg["train"], cfg["model"]
    torch.manual_seed(t.get("seed", 17)); random.seed(t.get("seed", 17))
    tr = loader(rows["train"], base, m["image_size"], True, t)
    va = loader(rows["val"], base, m["image_size"], False, t) if rows["val"] else None
    opt = torch.optim.AdamW([{"params": net.backbone_params(), "lr": t["lr"]},
                             {"params": net.head_params(), "lr": t["head_lr"]}], weight_decay=t["weight_decay"])
    steps = max(1, t["epochs"] * len(tr))
    sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=[t["lr"], t["head_lr"]], total_steps=steps, pct_start=0.1)
    best, best_state, hist = -1.0, None, []
    for ep in range(t["epochs"]):
        net.train()
        tot = n = 0
        for x, y, q in tr:
            x, y, q = x.to(dev), y.to(dev), q.to(dev)
            lg, ql = net(x)
            loss = soft_ce(lg, y) + m.get("quality_weight", 0.3) * F.binary_cross_entropy_with_logits(ql, q)
            opt.zero_grad(); loss.backward(); opt.step(); sched.step()
            tot += float(loss) * len(x); n += len(x)
        acc = None
        if va is not None:
            lg, _ = predict(net, va, dev)
            acc = float((lg.argmax(-1) == torch.tensor([r["target"] for r in rows["val"]]).argmax(-1)).float().mean())
        hist.append({"epoch": ep + 1, "loss": round(tot / max(n, 1), 4), "val_accuracy": acc})
        print(f"  epoch {ep + 1}/{t['epochs']}  loss {tot / max(n, 1):.4f}  val acc {acc if acc is None else round(acc, 4)}")
        score = acc if acc is not None else -tot / max(n, 1)
        if score > best:
            best, best_state = score, {k: v.detach().cpu().clone() for k, v in net.state_dict().items()}
    if best_state:
        net.load_state_dict(best_state)
    return {"history": hist, "best_val": best}


def calibrate_and_measure(net: RouterNet, rows: dict, base: Path, cfg: dict, dev) -> dict:
    t, size, routes = cfg["train"], cfg["model"]["image_size"], cfg["routes"]
    out = {}
    if rows["calib"]:
        cl, _ = predict(net, loader(rows["calib"], base, size, False, t), dev)
        y = torch.tensor([r["target"] for r in rows["calib"]]).argmax(-1)
        net.log_t.fill_(fit_temperature(cl, y))
    out["temperature"] = float(net.log_t.exp())
    if rows["test"]:
        tl, tq = predict(net, loader(rows["test"], base, size, False, t), dev)
        out["test_uncalibrated"] = measure(F.softmax(tl, -1), rows["test"], routes)
        out["test"] = measure(F.softmax(tl / net.log_t.exp().cpu(), -1), rows["test"], routes)
        qy = torch.tensor([r["quality"] for r in rows["test"]])
        out["test"]["quality_accuracy"] = float(((torch.sigmoid(tq) >= 0.5).float() == qy).float().mean())
    return out


def save(path: Path, net: RouterNet, cfg: dict, report: dict):
    path.parent.mkdir(parents=True, exist_ok=True)
    m = cfg["model"]
    torch.save({"arch": m["arch"], "routes": cfg["routes"], "size": m["image_size"], "dropout": m.get("dropout", 0.2),
                "mean": IMAGENET_MEAN, "std": IMAGENET_STD, "state": net.state_dict(), "report": report}, path)


def load(path: Path, dev="cpu") -> tuple[RouterNet, dict]:
    ck = torch.load(path, map_location="cpu", weights_only=False)
    net = RouterNet(ck["arch"], len(ck["routes"]), pretrained=False, dropout=ck.get("dropout", 0.2))
    net.load_state_dict(ck["state"])
    return net.to(dev).eval(), ck


def main():
    ap = config.parser(__doc__, "router_cnn.yaml")
    ap.add_argument("--build-only", action="store_true")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)
    cfg.setdefault("question", "")
    rows = build({**cfg, "routes": {r: "" for r in cfg["routes"]}})
    if not rows:
        raise SystemExit("no photos found: fill the folders under data.folders (see the README)")
    out = config.path(cfg["data"]["jsonl"]); out.parent.mkdir(parents=True, exist_ok=True)
    with open(out, "w") as f:
        for r in rows:
            f.write(json.dumps(r) + "\n")
    by = {s: [r for r in rows if r["split"] == s] for s in ("train", "val", "test", "calib")}
    print("photos per route and split:")
    for route in cfg["routes"]:
        print(f"  {route:16s}", {s: sum(r['route'] == route for r in v) for s, v in by.items()})
    if a.build_only:
        return
    missing = [r for r in cfg["routes"] if not any(x["route"] == r for x in by["train"])]
    if missing:
        raise SystemExit(f"no training photos for {missing}; every route needs examples")

    dev = device_of(cfg["train"].get("device", "auto"))
    print(f"training {cfg['model']['arch']} on {dev}")
    net = RouterNet(cfg["model"]["arch"], len(cfg["routes"]), pretrained=cfg["model"].get("pretrained", True),
                    dropout=cfg["model"].get("dropout", 0.2), bn_momentum=cfg["model"].get("bn_momentum")).to(dev)
    base = config.path(cfg["data"]["images"])
    report = train(net, by, base, cfg, dev)
    report.update(calibrate_and_measure(net, by, base, cfg, dev))
    save(config.path(cfg["train"]["out"]), net.cpu(), cfg, report)
    print(json.dumps({k: v for k, v in report.items() if k != "history"}, indent=1, default=str))


if __name__ == "__main__":
    main()
