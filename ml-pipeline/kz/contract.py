"""The contract with the phone. Schema and prompts are copies of the app's fuel.Vision (kept in step by ContractTest),
so the model is trained on exactly the words it will see on the device. `parse` mirrors Vision.parse."""
from __future__ import annotations

import json
import math
from functools import lru_cache

from . import ROOT

SCHEMA_DIR = ROOT / "schema"
PREPS = ["grilled", "boiled", "fried", "curry", "raw", "baked", "steamed", "other"]
MAX_ITEMS = 8


@lru_cache
def schema() -> dict:
    return json.loads((SCHEMA_DIR / "food_vision.schema.json").read_text())


@lru_cache
def system() -> str:
    return (SCHEMA_DIR / "system.txt").read_text()


def prompt(plate_cm: float | None = None) -> str:
    """The user turn the app sends with the photo: depth-measured plate size when known, visual anchors otherwise."""
    if plate_cm is None:
        return (SCHEMA_DIR / "prompt_anchors.txt").read_text()
    # Kotlin's roundToInt rounds half up.
    return (SCHEMA_DIR / "prompt_depth.txt").read_text().replace("{plate_cm}", str(math.floor(plate_cm + 0.5)))


def validate(obj) -> list[str]:
    """Schema errors, empty when the object is exactly what the constrained decoder allows."""
    import jsonschema

    v = jsonschema.Draft202012Validator(schema())
    return [f"{'/'.join(map(str, e.path))}: {e.message}" for e in v.iter_errors(obj)]


def _num(x, default=None):
    try:
        f = float(x)
        return default if math.isnan(f) else f
    except (TypeError, ValueError):
        return default


def parse(raw: str) -> dict | None:
    """Tolerant read of a model reply, then the same clamping the app applies. None when there's no JSON object."""
    start, end = raw.find("{"), raw.rfind("}")
    if start < 0 or end <= start:
        return None
    try:
        obj = json.loads(raw[start:end + 1])
    except json.JSONDecodeError:
        return None
    if not isinstance(obj, dict):
        return None
    items = []
    for s in obj.get("items") or []:
        if not isinstance(s, dict):
            continue
        term = str(s.get("canonical_search_term") or "").strip() or str(s.get("display_name") or "").strip()
        grams = _num(s.get("estimated_grams"), 0.0)
        if not term or grams <= 0:
            continue
        kcal = _num(s.get("fallback_kcal_per_100g"))
        m = s.get("fallback_macros_per_100g") if isinstance(s.get("fallback_macros_per_100g"), dict) else None
        macros = None
        if m is not None:
            p, c, f = (_num(m.get(k), 0.0) for k in ("protein_g", "carbs_g", "fat_g"))
            if all(0 <= v <= 100 for v in (p, c, f)) and p + c + f <= 101:
                macros = {"protein_g": p, "carbs_g": c, "fat_g": f}
        prep = str(s.get("prep_method") or "other").lower()
        items.append({
            "display_name": (str(s.get("display_name") or "").strip() or term)[:60],
            "canonical_search_term": term.lower()[:60],
            "prep_method": prep if prep in PREPS else "other",
            "estimated_grams": min(max(grams, 1.0), 2000.0),
            "likely_hidden_fats": bool(s.get("likely_hidden_fats", False)),
            "confidence": min(max(_num(s.get("confidence"), 0.5), 0.0), 1.0),
            "fallback_kcal_per_100g": kcal if kcal is not None and 0 <= kcal <= 900 else None,
            "fallback_macros_per_100g": macros,
        })
    return {"meal_name": str(obj.get("meal_name") or "").strip()[:60], "items": items[:MAX_ITEMS]}


def chat(target: dict | None, plate_cm: float | None = None) -> list[dict]:
    """One training example as chat turns, in the order the app sends them: system, image + prompt, answer."""
    turns = [
        {"role": "system", "content": [{"type": "text", "text": system()}]},
        {"role": "user", "content": [{"type": "image"}, {"type": "text", "text": prompt(plate_cm)}]},
    ]
    if target is not None:
        turns.append({"role": "assistant", "content": [{"type": "text", "text": json.dumps(target, ensure_ascii=False, separators=(",", ":"))}]})
    return turns
