"""USDA FoodData Central (public domain): Foundation, SR Legacy and FNDDS survey foods."""
import csv, io, re, zipfile

KCAL, KCAL_ATW_S, KCAL_ATW_G = 1008, 2048, 2047
NUT = {1003: "protein", 1004: "fat", 1005: "carbs", 1050: "carbs_sum", 1079: "fiber", 2000: "sugar", 1063: "sugar", 1093: "sodium",
       # FNDDS files use the old nutrient numbers.
       203: "protein", 204: "fat", 205: "carbs", 291: "fiber", 269: "sugar", 307: "sodium"}
TYPES = {"foundation_food": ("usda_fnd", 3), "sr_legacy_food": ("usda_sr", 2), "survey_fndds_food": ("fndds", 2)}
PREP = [("fried", "fried"), ("grilled", "grilled"), ("broiled", "grilled"), ("roasted", "baked"), ("baked", "baked"),
        ("boiled", "boiled"), ("steamed", "steamed"), ("raw", "raw"), ("curry", "curry"), ("stewed", "curry")]
# Whole groups that no Indian home user logs and that bloat search.
SKIP = re.compile(r"\b(baby food|babyfood|infant formula|toddler|alaska native|apache|navajo|hopi|shoshone|cheyenne|"
                  r"beaver|caribou|seal|walrus|whale|moose|elk|bear|squirrel|oyster loaf)\b", re.I)


def _rows(z: zipfile.ZipFile, name: str):
    path = next(n for n in z.namelist() if n.endswith("/" + name))
    with z.open(path) as f:
        yield from csv.DictReader(io.TextIOWrapper(f, "utf-8"))


def prep_of(name: str) -> str | None:
    n = name.lower()
    for k, v in PREP:
        if re.search(r"\b" + k + r"\b", n):
            return v
    return None


def load(zip_path: str):
    z = zipfile.ZipFile(zip_path)
    foods = {}
    for r in _rows(z, "food.csv"):
        t = TYPES.get(r["data_type"])
        if not t or SKIP.search(r["description"]):
            continue
        foods[r["fdc_id"]] = {"pack": t[0], "quality": t[1], "src_id": r["fdc_id"], "name": re.sub(r"\s*\(Includes foods for USDA's Food Distribution Program\)", "", r["description"]).strip(),
                              "n": {}, "portions": [], "aliases": []}
    for r in _rows(z, "food_nutrient.csv"):
        f = foods.get(r["fdc_id"])
        if f is None or not r["amount"]:
            continue
        nid, a = int(r["nutrient_id"]), float(r["amount"])
        if nid == 208:
            nid = KCAL
        if nid in (KCAL, KCAL_ATW_S, KCAL_ATW_G):
            # Prefer the classic energy figure, then Atwater specific, then general.
            rank = {KCAL: 3, KCAL_ATW_S: 2, KCAL_ATW_G: 1}[nid]
            if rank > f["n"].get("_kr", 0):
                f["n"]["kcal"], f["n"]["_kr"] = a, rank
        elif nid in NUT:
            f["n"].setdefault(NUT[nid], a)
    units = {r["id"]: r["name"] for r in _rows(z, "measure_unit.csv")}
    for r in _rows(z, "food_portion.csv"):
        f = foods.get(r["fdc_id"])
        g = float(r["gram_weight"] or 0)
        if f is None or g <= 0:
            continue
        label = r["portion_description"] or " ".join(x for x in [r["amount"], units.get(r["measure_unit_id"], ""), r["modifier"]] if x and x != "undetermined")
        label = re.sub(r"\s+", " ", label).strip()
        if label and "not specified" not in label.lower() and len(f["portions"]) < 6:
            f["portions"].append((label, round(g, 1)))
    out = []
    for f in foods.values():
        n = f["n"]
        n.pop("_kr", None)
        if "carbs" not in n and "carbs_sum" in n:
            n["carbs"] = n["carbs_sum"]
        n.pop("carbs_sum", None)
        if not all(k in n for k in ("protein", "fat", "carbs")):
            continue
        if "kcal" not in n:
            n["kcal"] = 4 * n["protein"] + 4 * n["carbs"] + 9 * n["fat"]
        f["prep"] = prep_of(f["name"])
        f["kind"] = "dish" if f["pack"] == "fndds" else "ingredient"
        out.append(f)
    return out
