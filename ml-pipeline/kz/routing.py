"""Shared by both photo routers (the small classifier in classifier/ and the SmolVLM one in laya/): the photo set,
its entity splits, the test metrics and temperature calibration. Same data and splits, so the two compare fairly."""
from __future__ import annotations

import math
import random
from pathlib import Path

import torch
import torch.nn.functional as F

from . import config, metrics, records

IMG = {".jpg", ".jpeg", ".png", ".webp"}
PLATED_THRESHOLD = 0.85   # fuel/Route.kt Router.PLATED_THRESHOLD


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


def soft_ce(logits: torch.Tensor, target: torch.Tensor) -> torch.Tensor:
    return -(target * F.log_softmax(logits, dim=-1)).sum(-1).mean()


def fit_temperature(logits: torch.Tensor, labels: torch.Tensor) -> float:
    """One temperature by LBFGS on log T, clamped to [0.1, 10] (as Laya's calibration does per question type)."""
    log_t = torch.zeros((), requires_grad=True)
    opt = torch.optim.LBFGS([log_t], lr=0.1, max_iter=200)

    def step():
        opt.zero_grad()
        loss = F.cross_entropy(logits / log_t.clamp(math.log(0.1), math.log(10)).exp(), labels)
        loss.backward()
        return loss

    opt.step(step)
    return float(log_t.detach().clamp(math.log(0.1), math.log(10)))
