"""Blends every downloaded food dataset into one JSONL of kz.records.Record, with leak-free entity splits.

    .venv/bin/python -I dataset/build_dataset.py                       # all sources in configs/gemma_food.yaml
    .venv/bin/python -I dataset/build_dataset.py --set dataset.min_sources=1   # only for a quick local test

What it guarantees:
  * splits are by entity (dish / plate / photo), so no plate is in both train and test; it aborts if one leaks
  * at least `dataset.min_sources` distinct sources contribute measured or teacher grams (single-dataset models learn
    one cafeteria's plates and one camera's scale)
  * every term is checked against the food database the phone uses; terms that don't ground are reported, because
    the model would be learning names the app can't look up
  * `force_split` pins a source to one split (the Indian benchmark plates are test-only, never trained on)

Weak (identity-only) records are kept; dataset/distill_teacher.py turns them into silver records with grams.
"""
from __future__ import annotations

import hashlib
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from kz import config, records  # noqa: E402
from kz.records import Record  # noqa: E402
from kz.taxonomy import Taxonomy  # noqa: E402

sys.path.insert(0, str(Path(__file__).resolve().parent))
import sources  # noqa: E402


def relative(img: str, base: Path) -> str:
    p = Path(img).resolve()
    try:
        return str(p.relative_to(base.resolve()))
    except ValueError:
        return str(p)


def _bucket(key: str) -> float:
    return int(hashlib.sha1(key.encode()).hexdigest()[:8], 16) / 16 ** 8


def collect(cfg: dict) -> tuple[list[Record], dict]:
    base = config.path(cfg["images"])
    out, per_source, skipped = [], {}, []
    for spec in cfg["sources"]:
        spec = dict(spec)
        adapter, root = spec.pop("adapter"), config.path(spec.pop("root"))
        name = spec.get("name", adapter)
        force, repeat, cap = spec.pop("force_split", None), int(spec.pop("repeat", 1)), spec.pop("max_records", None)
        if not root.exists():
            if cfg.get("missing", "skip") == "fail":
                raise FileNotFoundError(f"source {name}: {root} not found")
            skipped.append(f"{name} ({root})")
            continue
        fn = sources.ADAPTERS[adapter]
        got = []
        for rec in fn(root, **spec):
            if not Path(rec.image).exists():
                continue
            rec.image = relative(rec.image, base)
            rec.split = force or records.split_of(rec.entity)
            got.append(rec)
            if cap and len(got) >= cap:
                break
        # Oversampling only ever duplicates training rows, so it can't leak.
        out += got + [r for r in got if r.split == "train"] * (repeat - 1)
        per_source[name] = Counter(r.label for r in got)
    return out, {"skipped": skipped, "per_source": {k: dict(v) for k, v in per_source.items()}}


def ground(recs: list[Record], tax: Taxonomy) -> dict:
    """Marks each item with the row it snaps to; returns the grounding report."""
    cache: dict[tuple[str, str], int | None] = {}
    miss = Counter()
    total = hit = 0
    for r in recs:
        for it in r.items:
            key = (it.term, it.prep)
            if key not in cache:
                row = tax.snap(it.term, it.prep)
                cache[key] = row.id if row else None
            total += 1
            if cache[key] is None:
                miss[it.term] += 1
            else:
                hit += 1
        r.meta["grounded"] = [cache[(i.term, i.prep)] for i in r.items]
    return {"items": total, "grounded": hit, "rate": round(hit / total, 4) if total else 0.0, "top_unmatched": miss.most_common(60)}


def scale_hints(recs: list[Record], share: float):
    """Records with a measured plate size get the depth line in their prompt for `share` of them (stable per entity);
    the rest learn to work from the in-photo anchors alone, which is what the phone sends without ARCore."""
    for r in recs:
        if r.plate_cm and _bucket("depth:" + r.entity) >= share:
            r.meta["plate_cm_measured"] = r.plate_cm
            r.plate_cm = None


def build(cfg: dict, tax: Taxonomy) -> dict:
    recs, rep = collect(cfg)
    if not recs:
        raise SystemExit("no records: download at least two sources (see the README's dataset section)")
    # Diversity is counted on what the model trains on (a test-only benchmark doesn't count), and at least one
    # source must carry measured grams: teacher grams alone would only teach the teacher's guesses.
    train = {r.source for r in recs if r.split == "train"}
    gold = {r.source for r in recs if r.split == "train" and r.label == "gold"}
    need = cfg.get("min_sources", 2)
    if len(train) < need or not gold:
        raise SystemExit(f"training sources: {', '.join(sorted(train)) or 'none'} (with measured grams: {', '.join(sorted(gold)) or 'none'}); "
                         f"need {need} sources, at least one weighed. Add another dataset, or your own weighed plates via portion_csv.")
    leaked = records.leaks(recs)
    if leaked:
        raise SystemExit(f"{len(leaked)} entities are in more than one split, e.g. {next(iter(leaked.items()))}")
    rep["grounding"] = ground(recs, tax)
    scale_hints(recs, cfg.get("depth_hint_share", 0.5))
    by = defaultdict(Counter)
    for r in recs:
        by[r.split][r.source] += 1
    rep["splits"] = {k: dict(v) for k, v in by.items()}
    rep["records"] = len(recs)
    rep["labels"] = dict(Counter(r.label for r in recs))
    out = config.path(cfg["jsonl"])
    out.parent.mkdir(parents=True, exist_ok=True)
    records.write(out, recs)
    rp = config.path(cfg["report"])
    rp.write_text(json.dumps(rep, indent=1))
    return rep


def main():
    ap = config.parser(__doc__, "gemma_food.yaml")
    ap.add_argument("--db", default=None, help="food database (default out/core.db)")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)["dataset"]
    tax = Taxonomy(a.db) if a.db else Taxonomy()
    rep = build(cfg, tax)
    print(f"{rep['records']} records  labels {rep['labels']}")
    for s, c in rep["splits"].items():
        print(f"  {s:6} {dict(c)}")
    g = rep["grounding"]
    print(f"grounded {g['grounded']}/{g['items']} terms ({g['rate']:.1%})")
    if g["top_unmatched"]:
        print("most common terms the app can't look up (add aliases in db/indian_core.yaml or map them in the source):")
        for t, n in g["top_unmatched"][:15]:
            print(f"  {n:5}  {t}")
    if rep["skipped"]:
        print("not downloaded, skipped:", *rep["skipped"], sep="\n  ")


if __name__ == "__main__":
    main()
