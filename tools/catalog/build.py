"""Merge the curated family files into app/src/main/assets/catalog.json.

Usage: python3 -I tools/catalog/build.py <tools/catalog dir> <out catalog.json>
Levels: explicit "lv" > numeric spec > spreadsheet row (row 8 -> 1.0, row 51 -> 20.0).
"""
import glob
import json
import os
import sys

TIER_CUTS = [(8.95, "BEGINNER"), (14.7, "INTERMEDIATE"), (17.6, "ADVANCED"), (99, "ELITE")]


def row_level(row):
    return round(1 + (row - 8) * 19 / 43, 2)


def tier(level):
    return next(t for cut, t in TIER_CUTS if level <= cut)


def video(spec):
    if not spec:
        return None
    vid, _, start = spec.partition("@")
    return {"youtubeId": vid, "startSec": int(start or 0)}


def main(root, out):
    draft = {c["name"].strip(): c for c in json.load(open(os.path.join(root, "sources", "draft_sheet.json")))}
    muscles = json.load(open(os.path.join(root, "src", "muscles.json")))
    chains, exercises, anim, used_sheet = [], [], [], set()

    for path in sorted(glob.glob(os.path.join(root, "src", "*.json"))):
        if path.endswith("muscles.json") or path.endswith("benchmarks.json"):
            continue
        doc = json.load(open(path))
        for ch in doc["chains"]:
            family = ch.get("family", doc["family"])
            ids = []
            for i, step in enumerate(ch["steps"]):
                eid, name, spec = step[0], step[1], step[2]
                o = step[3] if len(step) > 3 else {}
                sheet = draft.get(o["sheet"].strip()) if "sheet" in o else None
                if "sheet" in o and sheet is None:
                    sys.exit(f"{eid}: sheet name '{o['sheet']}' not found in draft")
                if sheet:
                    used_sheet.add(sheet["name"].strip())
                row = int(spec[1:]) if isinstance(spec, str) and spec.startswith("r") else (sheet["row"] if sheet else None)
                if "lv" in o:
                    level = float(o["lv"])
                elif isinstance(spec, (int, float)):
                    level = float(spec)
                else:
                    level = row_level(row)
                vid = None if o.get("video") == "none" else (video(o.get("video")) or (sheet or {}).get("video") or video(o.get("sheet_video")))
                ex = {
                    "id": eid, "name": name, "family": family, "chainId": ch["chain"], "step": i,
                    "level": level, "tier": tier(level),
                    "milestone": bool(o.get("ms", (sheet or {}).get("milestone", False))),
                    "metric": o.get("metric", ch.get("metric", "REPS")),
                    "muscles": {k: float(v) for k, v in o.get("m", ch.get("m", {})).items()},
                    "equipment": o.get("eq", ch.get("eq", [])),
                    "alternatives": o.get("alt", []),
                    "bridges": o.get("br", []),
                    "contraindications": o.get("contra", ch.get("contra", [])),
                    "prerequisites": o.get("pre", []),
                    "cues": o.get("cues", ch.get("cues", [])),
                }
                if vid:
                    ex["video"] = vid
                rng = o.get("range", ch.get("range"))
                if rng:
                    ex["range"] = {"lo": rng[0], "hi": rng[1]}
                rest = o.get("rest", ch.get("rest"))
                if rest:
                    ex["restSec"] = rest
                for key in ("goal", "safety", "repSec", "sets"):
                    if key in o or key in ch:
                        ex[key] = o.get(key, ch.get(key))
                note = o.get("only", ch.get("only"))
                if note:
                    ex["equipmentNote"] = note
                if sheet and sheet.get("ironCrossPrereq"):
                    ex["ironCrossPrereq"] = True
                if row:
                    ex["sheetRow"] = row
                if o.get("anim"):
                    anim.append(eid)
                exercises.append(ex)
                ids.append(eid)
            chain = {"id": ch["chain"], "family": family, "name": ch["name"], "steps": ids, "slot": ch["slot"]}
            if ch.get("warmupFor"):
                chain["warmupFor"] = ch["warmupFor"]
            chains.append(chain)

    bench_path = os.path.join(root, "src", "benchmarks.json")
    benchmarks = json.load(open(bench_path)) if os.path.exists(bench_path) else []
    catalog = {"version": 1, "muscles": muscles, "chains": chains, "exercises": exercises, "benchmarks": benchmarks}
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "w") as f:
        json.dump(catalog, f, ensure_ascii=False, separators=(",", ":"))
    json.dump(anim, open(os.path.join(root, "sources", "animation_priority.json"), "w"), indent=1)
    unused = sorted(set(draft) - used_sheet)
    json.dump(unused, open(os.path.join(root, "sources", "sheet_unused.json"), "w"), indent=1)
    print(f"{len(exercises)} exercises in {len(chains)} chains -> {out} ({os.path.getsize(out) // 1024} KB)")
    print(f"{len(anim)} marked for first animations; {len(used_sheet)}/{len(draft)} sheet cells used; unused: {unused}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
