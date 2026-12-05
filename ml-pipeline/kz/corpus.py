"""The text the food model must still read and write after vocabulary pruning."""
from __future__ import annotations

import json
import random
from pathlib import Path

from . import contract
from .taxonomy import Taxonomy


def build(tax: Taxonomy, extra_files: list[Path] = (), samples: int = 3000, seed: int = 7) -> list[str]:
    out: list[str] = []
    # The prompt side: the app's exact system and user turns, and the schema's field names.
    out += [contract.system(), contract.prompt(), contract.prompt(26.0), json.dumps(contract.schema())]
    # Everything the database can be called, raw and folded (Title Case, lowercase, aliases, Hinglish synonyms).
    names = tax.names()
    out += names + [n.lower() for n in names] + tax.aliases()
    out += [f"{w} {c}" for w, c in tax.syn.items()]
    for p in extra_files:
        out += [l for l in Path(p).read_text().splitlines() if l.strip() and not l.startswith("#")]
    # The answer side: realistic answers in the exact JSON the model emits, numbers included.
    rng = random.Random(seed)
    rows = tax.c.execute("SELECT name, kcal, protein, carbs, fat FROM food WHERE pack IN ('core_in','indb','usda_sr','fndds')").fetchall()
    for _ in range(samples):
        picked = rng.sample(rows, k=rng.randint(1, 4))
        items = [{
            "display_name": n.split(" (")[0], "canonical_search_term": n.split(" (")[0].split(",")[0].lower(),
            "prep_method": rng.choice(contract.PREPS), "estimated_grams": rng.choice(range(5, 605, 5)),
            "likely_hidden_fats": rng.random() < 0.5, "confidence": round(rng.random(), 2),
            "fallback_kcal_per_100g": round(k), "fallback_macros_per_100g": {"protein_g": round(p, 1), "carbs_g": round(c, 1), "fat_g": round(f, 1)},
        } for n, k, p, c, f in picked]
        out.append(json.dumps({"meal_name": " with ".join(i["display_name"] for i in items[:2]), "items": items}, separators=(",", ":")))
    out += [str(i) for i in range(0, 2001)] + [f"{i/10:.1f}" for i in range(0, 1001)]
    return out
