"""Evaluation numbers for the food model and the router. Pure functions over plain data, so they're testable."""
from __future__ import annotations

import math
from dataclasses import dataclass


@dataclass
class Pair:
    gold_term: str
    gold_grams: float | None
    gold_row: int | None          # database row the gold term grounds to
    pred_rows: list[int]          # rows the model's top candidates ground to (best first); empty if missed
    pred_grams: float | None


def match_items(gold: list[dict], pred: list[dict], tax) -> list[Pair]:
    """Pairs each gold item with the predicted item grounding to the same row; leftovers pair by order.
    gold/pred items: {"term", "grams", "prep"} (pred may also carry "alts": more candidate terms, best first)."""
    pred_rows = [[r.id for r in (tax.snap(t, p.get("prep")) for t in [p["term"], *p.get("alts", [])]) if r] for p in pred]
    used, pairs = set(), []
    for g in gold:
        gr = tax.snap(g["term"], g.get("prep"))
        gid = gr.id if gr else None
        hit = next((i for i, rows in enumerate(pred_rows) if i not in used and gid is not None and rows[:1] == [gid]), None)
        if hit is None:
            hit = next((i for i, rows in enumerate(pred_rows) if i not in used and gid in rows), None)
        if hit is None:
            hit = next((i for i in range(len(pred)) if i not in used), None)
        if hit is None:
            pairs.append(Pair(g["term"], g.get("grams"), gid, [], None))
        else:
            used.add(hit)
            pairs.append(Pair(g["term"], g.get("grams"), gid, pred_rows[hit], pred[hit].get("grams")))
    return pairs


def top_k(pairs: list[Pair], k: int) -> float:
    ok = [p for p in pairs if p.gold_row is not None]
    return sum(p.gold_row in p.pred_rows[:k] for p in ok) / len(ok) if ok else float("nan")


def gram_mae(pairs: list[Pair]) -> float:
    xs = [abs(p.pred_grams - p.gold_grams) for p in pairs if p.gold_grams is not None and p.pred_grams is not None]
    return sum(xs) / len(xs) if xs else float("nan")


def mape(pred: list[float], gold: list[float]) -> float:
    xs = [abs(p - g) / g for p, g in zip(pred, gold) if g and g > 0]
    return 100 * sum(xs) / len(xs) if xs else float("nan")


def ece(probs: list[list[float]], labels: list[int], bins: int = 15) -> float:
    """Expected calibration error of the top choice: |accuracy − confidence| averaged over confidence bins."""
    if not labels:
        return float("nan")
    conf = [max(p) for p in probs]
    hit = [int(max(range(len(p)), key=p.__getitem__) == y) for p, y in zip(probs, labels)]
    total = 0.0
    for b in range(bins):
        lo, hi = b / bins, (b + 1) / bins
        idx = [i for i, c in enumerate(conf) if lo < c <= hi or (b == 0 and c == 0)]
        if idx:
            total += len(idx) / len(conf) * abs(sum(hit[i] for i in idx) / len(idx) - sum(conf[i] for i in idx) / len(idx))
    return total


def summary(name: str, values: dict[str, float]) -> str:
    return f"{name:28s} " + "  ".join(f"{k}={'—' if math.isnan(v) else f'{v:.3f}'}" for k, v in values.items())
