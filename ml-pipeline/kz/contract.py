"""The contract with the phone. Schema and prompts are copies of the app's fuel.Vision (kept in step by ContractTest),
so the model is trained on exactly the words it will see on the device. `parse` mirrors Vision.parse."""
from __future__ import annotations

import json
import math
import re
from functools import lru_cache

from . import ROOT

SCHEMA_DIR = ROOT / "schema"
PREPS = ["grilled", "boiled", "fried", "curry", "raw", "baked", "steamed", "other"]
MAX_ITEMS = 8
# Vision.NOT_FOOD: things in the frame a small model sometimes lists as food.
NOT_FOOD = {"spoon", "spoons", "fork", "knife", "plate", "steel plate", "bowl", "katori", "glass", "cup", "hand", "napkin",
            "tissue", "tray", "table", "thali plate", "banana leaf", "container", "lid", "tablespoon", "teaspoon"}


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


_BULLET = re.compile(r"^\s*(?:[-*•]|\d+[.)])\s*")
_NUMBER = re.compile(r"\d+(?:\.\d+)?")


def _num_of(field: str | None) -> float | None:
    m = _NUMBER.search(field or "")
    return float(m.group()) if m else None


def _fmt(x: float) -> str:
    """Kotlin's Vision.n: whole numbers bare, the rest to one decimal."""
    return str(int(x)) if float(x) == int(x) else f"{x:.1f}"


def render(target: dict) -> str:
    """The answer as the model writes it on the phone (Vision.render): one `food | grams | prep | kcal | protein |
    carbs | fat` line per item, then `meal: …`. About a fifth of the tokens of JSON, which is what makes it fast."""
    out = []
    for i in target.get("items") or []:
        m = i.get("fallback_macros_per_100g") or {}
        nums = [i.get("fallback_kcal_per_100g") or 0, m.get("protein_g") or 0, m.get("carbs_g") or 0, m.get("fat_g") or 0]
        out.append(" | ".join([i["canonical_search_term"], _fmt(i["estimated_grams"]), i["prep_method"], *map(_fmt, nums)]))
    out.append(f"meal: {target.get('meal_name') or 'none'}")
    return "\n".join(out)


def _lines(raw: str) -> dict | None:
    """Vision.lines: the line format, forgiving about bullets, fences, table pipes and missing trailing numbers."""
    meal, items = None, []
    for line in raw.splitlines():
        l = _BULLET.sub("", line).strip().strip("`").strip()
        if not l:
            continue
        if l.lower().startswith("meal:"):
            meal = l.split(":", 1)[1].strip().strip('*"')
            meal = "" if meal.lower() == "none" else meal
            continue
        if "|" not in l:
            continue
        f = [x.strip() for x in l.split("|")]
        while f and not f[0]:
            f.pop(0)
        while f and not f[-1]:
            f.pop()
        get = lambda i: f[i] if i < len(f) else None
        grams = _num_of(get(1))
        if grams is None:
            continue
        name = (get(0) or "").strip('*"<>').strip()
        kcal, p, c, fat = (_num_of(get(i)) for i in (3, 4, 5, 6))
        macros = {"protein_g": p or 0.0, "carbs_g": c or 0.0, "fat_g": fat or 0.0} if any(v for v in (p, c, fat)) else None
        items.append({"display_name": name, "canonical_search_term": name, "prep_method": (get(2) or "other").lower().strip("<>") or "other",
                      "estimated_grams": grams, "fallback_kcal_per_100g": kcal if kcal else None, "fallback_macros_per_100g": macros})
    return None if meal is None and not items else {"meal_name": meal or "", "items": items}


def parse(raw: str) -> dict | None:
    """Tolerant read of a model reply (the line format, or JSON as older answers were), then the same clamping the
    app applies. None when it is neither."""
    obj = _lines(raw)
    if obj is None:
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
        if not term or grams <= 0 or term.lower() in NOT_FOOD:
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
        turns.append({"role": "assistant", "content": [{"type": "text", "text": render(target)}]})
    return turns
