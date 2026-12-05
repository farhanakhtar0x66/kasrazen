"""One training/eval example, whatever dataset it came from, plus leak-free splits.

Splits are by *entity* (a dish, a product, a photo session), never by image: two photos of the same plate must
land in the same split, or validation numbers flatter the model."""
from __future__ import annotations

import hashlib
import json
from collections import Counter
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Iterable, Iterator

SPLITS = ("train", "val", "test", "calib")


@dataclass
class Item:
    term: str                     # canonical_search_term the model should say
    grams: float | None           # None when the source has no weight (class-only datasets)
    display: str = ""
    prep: str = "other"
    hidden_fat: bool = False


@dataclass
class Record:
    image: str
    source: str
    entity: str
    items: list[Item]
    label: str = "gold"           # gold: measured grams · silver: teacher grams · weak: identity only
    plate_cm: float | None = None
    split: str = ""
    meta: dict = field(default_factory=dict)

    @staticmethod
    def from_json(d: dict) -> "Record":
        d = dict(d)
        d["items"] = [Item(**i) for i in d.get("items", [])]
        return Record(**d)


def split_of(entity: str, seed: str = "kz1", ratios=(0.8, 0.07, 0.08, 0.05)) -> str:
    """Stable bucket from a hash of the entity id, so re-running the builder never moves an entity."""
    h = int(hashlib.sha1(f"{seed}:{entity}".encode()).hexdigest()[:12], 16) / 16 ** 12
    acc = 0.0
    for name, r in zip(SPLITS, ratios):
        acc += r
        if h < acc:
            return name
    return SPLITS[-1]


def write(path: Path | str, recs: Iterable[Record]) -> int:
    n = 0
    with open(path, "w") as f:
        for r in recs:
            f.write(json.dumps(asdict(r), ensure_ascii=False) + "\n")
            n += 1
    return n


def read(path: Path | str, split: str | None = None) -> Iterator[Record]:
    with open(path) as f:
        for line in f:
            r = Record.from_json(json.loads(line))
            if split is None or r.split == split:
                yield r


def merged(*paths: Path | str) -> list[Record]:
    """Records from several JSONL files; a later file's record replaces an earlier one for the same image
    (distilled.jsonl over records.jsonl). Missing files are skipped."""
    out: dict[tuple[str, str], Record] = {}
    order: list[tuple[str, str]] = []
    for p in paths:
        if not Path(p).exists():
            continue
        dup: Counter = Counter()
        for r in read(p):
            k = (r.image, str(dup[r.image]))     # oversampled copies of one image stay separate rows
            dup[r.image] += 1
            if k not in out:
                order.append(k)
            out[k] = r
    return [out[k] for k in order]


def leaks(recs: Iterable[Record]) -> dict[str, set[str]]:
    """Entities seen in more than one split (should be empty)."""
    where: dict[str, set[str]] = {}
    for r in recs:
        where.setdefault(r.entity, set()).add(r.split)
    return {e: s for e, s in where.items() if len(s) > 1}


def target(rec: Record, tax, meal_name: str = "") -> dict | None:
    """The exact JSON the model should produce for this photo, valid against the app's schema.

    Fallback per-100 g numbers come from the database row the term grounds to, so the model learns realistic
    values for when the phone finds no match. Items without grams can't make a target (weak labels go to the teacher first)."""
    items = []
    for it in rec.items:
        if it.grams is None:
            return None
        row = tax.snap(it.term, it.prep)
        kcal, p, c, f = (row.kcal, row.protein, row.carbs, row.fat) if row else (0.0, 0.0, 0.0, 0.0)
        items.append({
            "display_name": it.display or it.term.capitalize(),
            "canonical_search_term": it.term,
            "prep_method": it.prep,
            "estimated_grams": int(round(it.grams / 5.0) * 5) or 5,
            "likely_hidden_fats": it.hidden_fat,
            "confidence": 0.95 if rec.label == "gold" else 0.8,
            "fallback_kcal_per_100g": round(kcal),
            "fallback_macros_per_100g": {"protein_g": round(p, 1), "carbs_g": round(c, 1), "fat_g": round(f, 1)},
        })
    return {"meal_name": meal_name, "items": items}
