# Kasrazen exercise catalog

`app/src/main/assets/catalog.json` is generated. Do not edit it by hand: edit `src/*.json`, then rebuild.

```bash
cd tools/catalog
python3 -I extract_sheet.py   # only if the xlsx changes → sources/draft_sheet.json
python3 -I build.py . ../../app/src/main/assets/catalog.json
python3 -I check_links.py ../../app/src/main/assets/catalog.json sources/link_report.json
python3 -I validate.py ../../app/src/main/assets/catalog.json sources/link_report.json
```

`validate.py` must report 0 errors. Warnings are allowed (see "Warnings" below).

## Sources

- **Bodyweight Fitness Progressions v5.4** (u/shellerik, r/bodyweightfitness), sheet "Version 5.4". The row number is the difficulty scale: `level = 1 + (row − 8) · 19/43`, so row 8 → 1.0 and row 51 → 20.0. Tiers come from the separator rows:

  | Rows | Tier |
  |---|---|
  | 8–26 | BEGINNER |
  | 28–39 | INTERMEDIATE |
  | 41–47 | ADVANCED |
  | 48–51 | ELITE |

  In the sheet, bold marks a milestone and a yellow cell marks an Iron Cross prerequisite.
- **Muscle skill tree** by u/KNightNox (r/bodyweightfitness). Only its structure is used (muscle groups, discipline trees); its artwork is not in this repository and none of it ships.
- Hand-written steps that appear in neither source (home alternatives, gap fillers, disciplines) get an explicit level placed between their neighbours.

## Top level

```
{ version, muscles: [MuscleGroup], chains: [Chain], exercises: [Exercise], benchmarks: [Benchmark] }
```

`MuscleGroup { id, name, region, side }`: 15 groups.

`Chain { id, family, name, slot, steps: [exerciseId], warmupFor? }`: one ladder, easiest step first. A chain with `warmupFor: SPRINT|SWIM` is done before that discipline: WARMUP-family chains run in full, drill chains give the last four drills at or below the athlete's current level. A slot is the movement pattern the engine progresses independently:

- Strength slots: H_PUSH, V_PUSH, DIP, H_PULL, V_PULL, SQUAT, HINGE, CORE, …
- Discipline slots: RUN, SWIM, MARTIAL, ACRO, GRIP, …

## Exercise

| field | meaning |
|---|---|
| `id`, `name` | stable snake_case id; display name with abbreviations expanded |
| `family`, `chainId`, `step` | owning chain and index within it |
| `level` (1–20), `tier`, `milestone` | difficulty on the shared cross-chain scale |
| `metric` | one of REPS, REPS_PER_SIDE, HOLD, HOLD_PER_SIDE, DISTANCE_TIME, ROUNDS, SKILL_ATTEMPTS |
| `muscles` | `{muscleId: 1.0 primary \| 0.5 secondary}` |
| `equipment` | every item is needed. NONE/WALL/FLOOR_SMOOTH are assumed available. Having RINGS_STRAPS also unlocks TABLE and PULLUP_BAR moves. |
| `alternatives` | swaps when equipment is missing; often easier fallbacks (see the engine notes below) |
| `bridges` | negatives/assisted/partials for large jumps |
| `contraindications` | WRIST, SHOULDER, ELBOW, LOW_BACK, KNEE, IMPACT |
| `prerequisites` | exercise ids that must be achieved first (cross-chain allowed) |
| `cues` | 2–3 short form cues |
| `video` | `{youtubeId, startSec}`. Optional; every id passes oEmbed (embeddable). |
| `range`, `restSec`, `repSec`, `sets` | catalog defaults: target range (sprints 3–6), rest, seconds per rep for time estimates, fixed set count. Discipline reps default to one set. |
| optional | `goal` (endurance target), `safety`, `equipmentNote`, `sheetRow`, `ironCrossPrereq`, `animationId` |

## Benchmarks (`src/benchmarks.json`)

`Benchmark { id, name, slot, male[4], female[4], ageModel, note }` are timed tests: 60/100/200 m sprint and 50/100/400 m freestyle. The four times are the adult (18–34) thresholds for BEGINNER, INTERMEDIATE, ADVANCED and ELITE, getting faster. The engine age-grades them:

- under 12: ×1.30, falling to ×1.04 at 16–17
- 35–59: +0.65%/yr for sprint, +0.5%/yr for swim
- 60 and over: +1.1%/yr for sprint, +0.9%/yr for swim

They are rough club standards, not records.

## Source file format (`src/<family>.json`)

```json
{ "family": "PUSH", "chains": [ {
    "chain": "pushup", "name": "Push-up", "slot": "H_PUSH",
    "m": {...}, "metric": "REPS", "eq": [], "contra": [], "cues": [...], "only": "…",
    "steps": [ ["id", "Name", "r16" | 3.5, { opts }] ] } ] }
```

The third item of a step is its level source: `"rNN"` is a sheet row, and a number is an explicit level. Chain-level keys are defaults that every step inherits.

Per-step `opts`:
- `sheet`: the sheet cell name. Pulls in its video, milestone and row.
- `lv`, `m`, `eq`, `alt`, `br`, `contra`, `pre`, `cues`, `metric`, `goal`, `safety`, `ms`.
- `video`: `"ID@sec"` overrides the sheet's link; `"none"` drops it.
- `sheet_video`: uses a sheet cell's link without taking the rest of that cell.
- `only`: emitted as `equipmentNote`.
- `range: [lo, hi]`, `rest`, `repSec`, `sets` (also allowed at chain level).
- `anim`: marks the step for the first animation batch (`sources/animation_priority.json`).

## Validation rules (errors)

- Enum values, references and muscle ids must be valid; muscle weights must be 0.5 or 1.0.
- Each exercise needs at least 2 cues.
- Every exercise that needs equipment has an alternative that needs none, or an `equipmentNote` that says so plainly.
- No prerequisite cycles.
- Every strength slot is trainable with no equipment.
- With a link report: no dead or blocked videos.

## Warnings

- **Level order:** a step is easier than the one before it.
- **No-equipment gap:** consecutive steps a no-equipment user can do are more than 3 levels apart, below level 12. The remaining warnings are skill ladders where the sheet itself jumps (L-sit → V-sit, planche tiers, flips, sparring). These are accepted.

## Engine notes

- `Eligibility.ladder` substitutes alternatives, but skips a substitute that is more than 1 level easier than the step it replaces. Otherwise a missing-equipment fallback would turn "next step" into a step backwards.
- When a chain runs out for a user's setup, the slot moves to the nearest harder doable step (at most +2.5 levels) in another chain of the same slot. Example: a KNEE limitation ends the squat ladder, so the slot continues on split squats. If no such step exists, the slot reports CHAIN_COMPLETE.
- `SimulationTest` loads this file and runs 24 simulated weeks for a full-gym athlete and a no-equipment athlete with wrist and knee limits.

## Video fallback

Exercises without `video` show the 3D figure and an "Open a YouTube search" link in the app.
