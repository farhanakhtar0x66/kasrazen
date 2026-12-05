"""Adapters: each turns one public dataset into kz.records.Record rows. Images are referenced, never copied.

Formats change between releases, so every adapter states what layout it expects and fails with a clear message."""
from __future__ import annotations

import csv
import re
from pathlib import Path
from typing import Iterator

from kz.contract import PREPS
from kz.records import Item, Record

IMG = {".jpg", ".jpeg", ".png", ".webp"}


def _need(p: Path, what: str):
    if not p.exists():
        raise FileNotFoundError(f"{p} not found ({what})")


def nutrition5k(root: Path, **_) -> Iterator[Record]:
    """Nutrition5k (Google, CC BY 4.0). Expects metadata/dish_metadata_cafe{1,2}.csv and
    imagery/realsense_overhead/<dish_id>/rgb.png. Gold grams per ingredient; overhead cafeteria shots only, which is
    exactly why it must never be the only source (its scale doesn't transfer to phone photos)."""
    meta = root / "metadata"
    _need(meta, "Nutrition5k metadata/")
    for f in sorted(meta.glob("dish_metadata_cafe*.csv")):
        for row in csv.reader(open(f)):
            dish = row[0]
            img = root / "imagery" / "realsense_overhead" / dish / "rgb.png"
            if not img.exists():
                continue
            items = []
            for k in range(6, len(row) - 6, 7):  # (ingr_id, name, grams, kcal, fat, carb, protein)
                name, grams = row[k + 1].strip(), float(row[k + 2] or 0)
                if name and grams >= 2:
                    items.append(Item(term=name.lower(), grams=grams, display=name.capitalize()))
            if items:
                yield Record(image=str(img), source="nutrition5k", entity=f"n5k:{dish}", items=items, label="gold")


def portion_csv(root: Path, name: str = "portion_csv", **_) -> Iterator[Record]:
    """Any dataset with measured weights, converted to one CSV: image,entity,term,grams[,prep][,plate_cm].
    One row per food item; rows sharing `image` form one plate. Use it for the Food Portion Benchmark (FPB),
    your own weighed Indian plates, or ASA24-style recalls with photos. Paths are relative to the CSV."""
    f = root if root.suffix == ".csv" else root / "portions.csv"
    _need(f, "portion CSV with columns image,entity,term,grams")
    plates: dict[str, Record] = {}
    for r in csv.DictReader(open(f)):
        img = str((f.parent / r["image"]).resolve())
        rec = plates.setdefault(img, Record(image=img, source=name, entity=f"{name}:{r.get('entity') or r['image']}", items=[], label="gold",
                                            plate_cm=float(r["plate_cm"]) if r.get("plate_cm") else None))
        prep = (r.get("prep") or "").strip().lower()
        rec.items.append(Item(term=r["term"].strip().lower(), grams=float(r["grams"]), prep=prep if prep in PREPS else "other"))
    yield from plates.values()


def imagefolder(root: Path, name: str = "imagefolder", names: str | None = None, per_class: int | None = None, **_) -> Iterator[Record]:
    """Class-per-folder datasets: Food-101 (images/<class>/), UEC-Food-256 (<id>/ with category.txt), Kaggle Indian
    food sets. Identity only (label "weak"): the teacher adds grams later. `names` maps folder → canonical term
    (CSV folder,term, or UEC's tab-separated category.txt)."""
    base = root / "images" if (root / "images").is_dir() else root
    _need(base, "class folders")
    mapping = {}
    if names:
        nf = Path(names) if Path(names).is_absolute() else root / names
        for line in open(nf):
            parts = re.split(r"[\t,]", line.strip(), maxsplit=1)
            if len(parts) == 2 and parts[0].lower() not in ("id", "folder"):
                mapping[parts[0]] = parts[1]
    for d in sorted(p for p in base.iterdir() if p.is_dir()):
        term = mapping.get(d.name, d.name).replace("_", " ").strip().lower()
        files = sorted(p for p in d.iterdir() if p.suffix.lower() in IMG)
        for img in files[:per_class] if per_class else files:
            yield Record(image=str(img), source=name, entity=f"{name}:{d.name}/{img.stem}", items=[Item(term=term, grams=None, display=term.capitalize())], label="weak")


ADAPTERS = {"nutrition5k": nutrition5k, "portion_csv": portion_csv, "imagefolder": imagefolder}

