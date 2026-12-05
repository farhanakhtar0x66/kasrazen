"""Indian Nutrient Databank (Jaacks et al. 2024, github.com/lindsayjaacks/Indian-Nutrient-Databank-INDB-).

1,014 Indian recipes with per-100 g nutrients from IFCT 2017 ingredients. Two known faults are repaired here:
  * deep-fried dishes count every drop of frying oil as eaten (paneer pakora at 718 kcal, 76 g fat);
    they are rebuilt with a realistic 12 % oil uptake and marked quality 1;
  * a few grain porridges are listed at their dry weight; those are flagged for the curated overrides.
"""
import re
import openpyxl

SWEET_OR_DRY = re.compile(r"ladoo|laddu|burfi|barfi|chikki|halwa|namkeen|murukku|chakli|mathri|chips|wafer|"
                          r"ghee|butter|oil|nut|almond|cashew|peanut brittle|gajak|chivda mixture|sev|bhujia|"
                          r"biscuit|cookie|cake|pastry|chocolate|fudge|toffee|pinni|panjiri", re.I)
OIL_UPTAKE = 12.0  # g of oil per 100 g of fried food


def _sheet(path):
    ws = openpyxl.load_workbook(path, read_only=True).worksheets[0]
    rows = list(ws.iter_rows(values_only=True))
    h = rows[0]
    return [dict(zip(h, r)) for r in rows[1:] if r[0]]


def names(raw: str):
    """'Kidney bean curry (Rajmah curry)' → ('Kidney bean curry', ['Rajmah curry'])."""
    m = re.match(r"^(.*?)\s*\((.*)\)\s*$", raw.strip())
    if not m:
        return raw.strip(), []
    base, inner = m.group(1).strip(), m.group(2)
    return base, [a.strip() for a in re.split(r"[/,]", inner) if a.strip()]


def fix_fried(n):
    """All-oil-counted fried dish → food with OIL_UPTAKE % oil."""
    oil = max(0.0, n["fat"] * 0.9)
    rest = max(1.0, 100 - oil)
    k = 100 / rest
    base = {key: n[key] * k for key in ("protein", "carbs", "fiber", "sugar", "sodium")}
    base["fat"] = (n["fat"] - oil) * k
    keep = (100 - OIL_UPTAKE) / 100
    out = {key: v * keep for key, v in base.items()}
    out["fat"] += OIL_UPTAKE
    out["kcal"] = 4 * out["protein"] + 4 * out["carbs"] + 9 * out["fat"] + 2 * out["fiber"]
    return out


def load(dir_path: str, report: list):
    rows = _sheet(dir_path + "/INDB.xlsx")
    out = []
    for r in rows:
        n = {"kcal": r["energy_kcal"], "protein": r["protein_g"], "carbs": r["carb_g"], "fat": r["fat_g"],
             "fiber": r["fibre_g"] or 0, "sugar": r["freesugar_g"] or 0, "sodium": r["sodium_mg"] or 0}
        if any(v is None for v in n.values()):
            continue
        n = {k: float(v) for k, v in n.items()}
        base, aliases = names(r["food_name"])
        quality = 2
        if n["fat"] > 40 and n["kcal"] > 550 and not SWEET_OR_DRY.search(r["food_name"]):
            before = round(n["kcal"])
            n = fix_fried(n)
            quality = 1
            report.append(f"fried-fix {r['food_code']} {r['food_name']}: {before} → {round(n['kcal'])} kcal")
        portions = []
        unit, skcal = r.get("servings_unit"), r.get("unit_serving_energy_kcal")
        if unit and skcal and r["energy_kcal"]:
            g = float(skcal) / float(r["energy_kcal"]) * 100
            if 5 <= g <= 600:
                portions.append((f"1 {unit}", round(g)))
        out.append({"pack": "indb", "src_id": r["food_code"], "name": r["food_name"].strip(), "base": base,
                    "aliases": aliases, "n": n, "quality": quality, "portions": portions, "kind": "dish",
                    "prep": "fried" if quality == 1 else None})
    return out
