"""Builds foods.db for the app: USDA (FNDDS, SR Legacy, Foundation) + INDB + the curated Indian core
(+ an Open Food Facts barcode pack when given). Usage:

    .venv/bin/python -I db/build_db.py --out out/core.db [--off data/off_in.jsonl]

Writes a report next to the database listing every repair and every dropped row.
"""
import argparse, json, os, sqlite3, sys
import yaml

sys.path.insert(0, os.path.dirname(__file__))
import indb, text, usda

HERE = os.path.dirname(__file__)
RAW = os.path.join(HERE, "..", "data", "raw")
PACKS = {
    "core_in": ("Kasrazen Indian core", "Kasrazen estimates + USDA/INDB rows, curated", "CC BY 4.0 (Kasrazen)"),
    "indb": ("Indian Nutrient Databank", "Jaacks et al. 2024, Curr Dev Nutr; github.com/lindsayjaacks/Indian-Nutrient-Databank-INDB-", "open access (see repo)"),
    "fndds": ("USDA FNDDS 2021-2023", "USDA FoodData Central", "public domain"),
    "usda_sr": ("USDA SR Legacy", "USDA FoodData Central", "public domain"),
    "usda_fnd": ("USDA Foundation Foods", "USDA FoodData Central", "public domain"),
    "off_in": ("Open Food Facts (India-first)", "openfoodfacts.org", "ODbL 1.0"),
}
BASE_RANK = {"core_in": 0, "indb": 20, "fndds": 10, "usda_sr": 6, "usda_fnd": 7, "off_in": 4}


def atwater(n):
    return 4 * n["protein"] + 4 * n["carbs"] + 9 * n["fat"] + 2 * n.get("fiber", 0)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--off", help="JSONL from ingest_off.py")
    a = ap.parse_args()
    report = []

    foods = []
    for z, in [("foundation_food_csv_2025-12-18",), ("sr_legacy_food_csv_2018-04",), ("survey_food_csv_2024-10-31",)]:
        foods += usda.load(os.path.join(RAW, "usda", f"FoodData_Central_{z}.zip"))
    indb_rows = indb.load(os.path.join(RAW, "indb"), report)
    kept = []
    for f in indb_rows:
        at, k = atwater(f["n"]), f["n"]["kcal"]
        if abs(at - k) > 0.3 * max(k, at, 20):
            report.append(f"drop-inconsistent {f['src_id']} {f['name']}: says {k:.0f} kcal, macros give {at:.0f}")
            f["dropped"] = True
        kept.append(f)
    foods += kept

    core = yaml.safe_load(open(os.path.join(HERE, "indian_core.yaml")))
    syn = core["synonyms"]
    by_name = {(f["pack"], f["name"]): f for f in foods}
    by_indb = {f["src_id"]: f for f in kept}
    core_rows = {}
    for c in core["foods"]:
        if "from" in c:
            src = by_name.get((c["from"]["pack"], c["from"]["name"]))
            if src is None:
                raise SystemExit(f"indian_core: no {c['from']}")
            f = src
            f["kind"] = "ingredient" if c["from"]["pack"] == "usda_sr" else "dish"
        elif "indb" in c:
            f = by_indb.get(c["indb"])
            if f is None:
                raise SystemExit(f"indian_core: no INDB row {c['indb']}")
            f.pop("dropped", None)
            f["aliases"] = f["aliases"] + [f["base"]]
        else:
            f = {"pack": "core_in", "src_id": None, "kind": "dish", "quality": 1, "portions": [], "aliases": [], "prep": None, "n": {}}
            foods.append(f)
        if "n" in c:
            f["n"] = {**f["n"], **{k: float(v) for k, v in c["n"].items()}}
            f["quality"] = 1
            at = atwater(f["n"])
            if abs(at - f["n"]["kcal"]) > 0.12 * f["n"]["kcal"]:
                raise SystemExit(f"indian_core: {c['name']} kcal {f['n']['kcal']} vs macros {at:.0f}")
        old = f.get("name", c["name"])
        f["name"] = c["name"]
        f["aliases"] = list(dict.fromkeys(c.get("aliases", []) + f["aliases"] + ([old] if old != c["name"] else [])))
        if "portions" in c:
            f["portions"] = [(p[0], float(p[1]), len(p) > 2) for p in c["portions"]]
        f["prep"] = c.get("prep", f.get("prep"))
        f["rank"] = c.get("rank", 50)
        f["core"] = True
        core_rows[c["name"]] = f

    if a.off:
        import off
        foods += off.load(a.off, report)

    foods = [f for f in foods if not f.get("dropped")]
    # Same name in two USDA packs: keep the better-measured one.
    seen, uniq = {}, []
    for f in sorted(foods, key=lambda f: (-f.get("core", False), -f["quality"])):
        key = text.fold(f["name"], {})
        if key in seen and not f.get("core") and f["pack"] != "off_in":
            continue
        seen[key] = f
        uniq.append(f)
    foods = uniq

    if os.path.exists(a.out):
        os.remove(a.out)
    os.makedirs(os.path.dirname(a.out) or ".", exist_ok=True)
    db = sqlite3.connect(a.out)
    db.executescript(open(os.path.join(HERE, "schema.sql")).read())
    counts = {}
    ids = {}
    for i, f in enumerate(foods, start=1):
        n = f["n"]
        rank = f.get("rank", 0) + BASE_RANK[f["pack"]]
        pack = "core_in" if f.get("core") and f["pack"] != "indb" and f["pack"] not in ("usda_sr", "fndds") else f["pack"]
        db.execute("INSERT INTO food VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                   (i, f["pack"], f["src_id"], f["name"], f["kind"], f.get("prep"), round(n["kcal"], 1), round(n["protein"], 2),
                    round(n["carbs"], 2), round(n["fat"], 2), _r(n.get("fiber")), _r(n.get("sugar")), _r(n.get("sodium")), f["quality"], rank))
        ids[id(f)] = i
        counts[f["pack"]] = counts.get(f["pack"], 0) + 1
        ports = f["portions"]
        has_main = any(len(p) > 2 and p[2] for p in ports)
        for j, p in enumerate(ports):
            main = (p[2] if len(p) > 2 else False) or (not has_main and j == 0)
            db.execute("INSERT INTO portion VALUES (?,?,?,?)", (i, p[0], p[1], int(main)))
        if f.get("barcode"):
            db.execute("INSERT OR IGNORE INTO barcode VALUES (?,?,?,?)", (f["barcode"], i, f.get("brand"), f.get("serving_g")))
        terms = text.fold(" ".join([f["name"]] + f["aliases"] + ([f["brand"]] if f.get("brand") else [])), syn)
        db.execute("INSERT INTO food_fts(rowid, terms) VALUES (?,?)", (i, terms))
        db.execute("INSERT INTO food_tri(rowid, terms) VALUES (?,?)", (i, terms))
    for ci, c in enumerate(core["combos"], start=1):
        db.execute("INSERT INTO combo VALUES (?,?,?)", (ci, c["name"], json.dumps(c.get("aliases", []))))
        for name, grams, label in c["items"]:
            db.execute("INSERT INTO combo_item VALUES (?,?,?,?)", (ci, ids[id(core_rows[name])], float(grams), str(label)))
        terms = text.fold(" ".join([c["name"]] + c.get("aliases", [])), syn)
        db.execute("INSERT INTO food_fts(rowid, terms) VALUES (?,?)", (-ci, terms))
    for w, canon in syn.items():
        db.execute("INSERT INTO synonym VALUES (?,?)", (w, canon))
    for p, (name, src, lic) in PACKS.items():
        if p in counts:
            db.execute("INSERT INTO pack VALUES (?,?,?,?,?,?)", (p, name, "2026.12", src, lic, counts[p]))
    db.execute("INSERT INTO food_fts(food_fts) VALUES ('optimize')")
    db.execute("INSERT INTO food_tri(food_tri) VALUES ('optimize')")
    db.commit()
    db.execute("VACUUM")
    db.close()
    with open(a.out + ".report.txt", "w") as fh:
        fh.write("\n".join(report))
    print(f"{a.out}: {sum(counts.values())} foods {counts}, {len(core['combos'])} combos, "
          f"{os.path.getsize(a.out) / 1e6:.1f} MB; {len(report)} report lines")


def _r(v):
    return None if v is None else round(float(v), 2)


if __name__ == "__main__":
    main()
