"""Validate catalog.json against the engine's rules. Exits non-zero on any error.

Usage: python3 -I tools/catalog/validate.py <catalog.json> [link_report.json]
"""
import json
import sys

METRICS = {"REPS", "REPS_PER_SIDE", "HOLD", "HOLD_PER_SIDE", "DISTANCE_TIME", "ROUNDS", "SKILL_ATTEMPTS"}
EQUIP = {"NONE", "WALL", "FLOOR_SMOOTH", "TABLE", "CHAIR_BENCH", "STEP_BOX", "PULLUP_BAR", "RINGS_STRAPS", "PARALLEL_BARS",
         "BANDS", "AB_WHEEL", "BACKPACK", "JUMP_ROPE", "POOL", "BAG", "ROPE", "CLIMB_WALL", "SLACKLINE"}
ALWAYS = {"NONE", "WALL", "FLOOR_SMOOTH"}
LIMITS = {"WRIST", "SHOULDER", "ELBOW", "LOW_BACK", "KNEE", "IMPACT"}
FAMILIES = {"PUSH", "PULL", "CORE", "LEGS", "BACK", "RUN", "SWIM", "MARTIAL", "ACRO", "GRIP", "WARMUP"}
SLOTS = {"H_PUSH", "V_PUSH", "DIP", "H_PULL", "V_PULL", "SQUAT", "HINGE", "CORE", "CORE_LATERAL", "SKILL", "BACK", "PLYO", "GRIP",
         "RUN", "SPRINT", "SWIM", "MARTIAL", "ACRO", "WARMUP"}


def main(path, report_path=None):
    c = json.load(open(path))
    errors, warnings = [], []
    ex = {}
    for e in c["exercises"]:
        if e["id"] in ex:
            errors.append(f"duplicate id {e['id']}")
        ex[e["id"]] = e
    chains = {ch["id"]: ch for ch in c["chains"]}
    muscles = {m["id"] for m in c["muscles"]}

    for ch in c["chains"]:
        if not ch["steps"]:
            errors.append(f"chain {ch['id']} is empty")
        if ch["slot"] not in SLOTS:
            errors.append(f"chain {ch['id']} has unknown slot {ch['slot']}")
        levels = [ex[s]["level"] for s in ch["steps"] if s in ex]
        for a, b, s in zip(levels, levels[1:], ch["steps"][1:]):
            if b + 0.01 < a:
                warnings.append(f"{ch['id']}: {s} ({b}) is easier than the step before ({a})")
        # A no-equipment user can't make a huge jump: flag gaps over 3 levels below elite on that path.
        home = [(s, ex[s]["level"]) for s in ch["steps"] if s in ex and set(ex[s]["equipment"]) <= ALWAYS]
        for (sa, a), (sb, b) in zip(home, home[1:]):
            if b - a > 3.0 and a < 12:
                warnings.append(f"{ch['id']}: no-equipment gap {sa} ({a}) -> {sb} ({b})")
        if ch.get("warmupFor") and ch["warmupFor"] not in SLOTS:
            errors.append(f"chain {ch['id']} warms up unknown slot {ch['warmupFor']}")
        for s in ch["steps"]:
            if s not in ex:
                errors.append(f"chain {ch['id']} -> unknown {s}")
            elif ex[s]["chainId"] != ch["id"]:
                errors.append(f"{s} is in chain {ch['id']} but says {ex[s]['chainId']}")

    def doable(e):
        return set(e["equipment"]) <= ALWAYS

    for e in c["exercises"]:
        i = e["id"]
        if e["chainId"] not in chains:
            errors.append(f"{i}: unknown chain")
        if e["family"] not in FAMILIES:
            errors.append(f"{i}: unknown family {e['family']}")
        if e["metric"] not in METRICS:
            errors.append(f"{i}: unknown metric {e['metric']}")
        for q in e["equipment"]:
            if q not in EQUIP:
                errors.append(f"{i}: unknown equipment {q}")
        for l in e["contraindications"]:
            if l not in LIMITS:
                errors.append(f"{i}: unknown limitation {l}")
        if e["family"] != "WARMUP":
            if not e["muscles"]:
                errors.append(f"{i}: no muscles")
            for m, w in e["muscles"].items():
                if m not in muscles:
                    errors.append(f"{i}: unknown muscle {m}")
                if w not in (0.5, 1.0):
                    errors.append(f"{i}: muscle weight {w} must be 0.5 or 1.0")
        if len(e["cues"]) < 2:
            errors.append(f"{i}: needs at least 2 cues")
        if not 0 <= e["level"] <= 20:
            errors.append(f"{i}: level {e['level']} out of range")
        for ref in e["alternatives"] + e["bridges"] + e["prerequisites"]:
            if ref not in ex:
                errors.append(f"{i}: references unknown {ref}")
        # Equipment rule: a no-equipment alternative, or an explicit reason why there can't be one.
        if not doable(e) and "equipmentNote" not in e:
            alts = [ex[a] for a in e["alternatives"] if a in ex]
            if not any(doable(a) or any(doable(ex[b]) for b in a["alternatives"] if b in ex) for a in alts):
                errors.append(f"{i}: needs {e['equipment']} and has no no-equipment alternative or equipmentNote")

    # Prerequisite cycles.
    state = {}

    def visit(i, path):
        if state.get(i) == 1:
            errors.append("prerequisite cycle: " + " -> ".join(path + [i]))
            return
        if state.get(i) == 2:
            return
        state[i] = 1
        for p in ex[i]["prerequisites"]:
            if p in ex:
                visit(p, path + [i])
        state[i] = 2

    for i in ex:
        visit(i, [])

    # Every strength slot must be trainable with no equipment at all.
    for slot in ["H_PUSH", "V_PUSH", "DIP", "H_PULL", "V_PULL", "SQUAT", "HINGE", "CORE", "CORE_LATERAL", "SKILL", "BACK", "PLYO", "GRIP"]:
        if not any(doable(ex[s]) or any(doable(ex[a]) for a in ex[s]["alternatives"]) for ch in c["chains"] if ch["slot"] == slot for s in ch["steps"]):
            errors.append(f"slot {slot} has nothing doable without equipment")

    for e in c["exercises"]:
        r = e.get("range")
        if r and not (1 <= r["lo"] <= r["hi"]):
            errors.append(f"{e['id']}: bad range {r}")
        if "restSec" in e and not (0 < e["restSec"] <= 1200):
            errors.append(f"{e['id']}: rest {e['restSec']} s out of bounds")
    for b in c.get("benchmarks", []):
        if b["slot"] not in SLOTS:
            errors.append(f"benchmark {b['id']}: unknown slot {b['slot']}")
        for sex in ("male", "female"):
            t = b[sex]
            if len(t) != 4 or any(x <= y for x, y in zip(t, t[1:])):
                errors.append(f"benchmark {b['id']}: {sex} needs 4 thresholds getting faster")

    if report_path:
        report = json.load(open(report_path))
        for e in c["exercises"]:
            v = e.get("video")
            if v:
                r = report.get(v["youtubeId"])
                if r is None:
                    errors.append(f"{e['id']}: video {v['youtubeId']} not checked")
                elif r["status"] != 200:
                    errors.append(f"{e['id']}: video {v['youtubeId']} is broken ({r['status']})")

    with_video = sum(1 for e in c["exercises"] if e.get("video"))
    print(f"{len(ex)} exercises, {len(chains)} chains, {with_video} with embedded video, {len(warnings)} warnings, {len(errors)} errors")
    for w in warnings:
        print("  warn:", w)
    for e in errors:
        print("  ERROR:", e)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))
