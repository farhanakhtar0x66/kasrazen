# Kasrazen Fuel: offline nutrition. Milestone 0

Repo inspection, how the brief fits this app, the database schema and the plan for Milestones 1–3.
Nothing gets built until this is approved.

---

## 1. What the repo is

| Area | What is there today | What it means for nutrition |
|---|---|---|
| Platform | Native Android only. Kotlin 2.4, AGP 9.3, minSdk 26, target 36. No iOS, web or desktop. | We take the **native Android** branch of the brief: LiteRT-LM, ML Kit, ARCore. No web or llama-server adapter. |
| UI | Jetpack Compose **foundation only**, with no Material components. The kit is in `ui/kit`: `KeyButton`, `HoldButton`, `Choice`, `Sheet`, `Stepper`, `Odometer`, `Bar`, `Label`, `Chip`. Archivo and DM Mono type, a paper/ink palette, and a colour per exercise family. | Every nutrition screen reuses this kit. No Material and no new design language. |
| Navigation | A `HorizontalPager` with tabs **TODAY · PATH · YOU** (`feature/main/Main.kt`), plus overlay screens such as `Setup` and the session player. | A new tab: **TODAY · FUEL · PATH · YOU**. Today also gets a small macro strip. |
| State | `AppModel` with Compose state, and a manual `AppContainer`. No Hilt and no ViewModel framework. | `NutritionModel` gets the same treatment and hangs off `AppContainer`. |
| Storage | **One JSON file** (`state.json` via `AtomicFile`, kotlinx-serialization). No SQLite, no Room. | Nutrition is the first part of the app that needs SQL. See §3. The workout data schema is **left alone**. |
| Engine | `:engine` is pure JVM (progression, scheduler, rank and XP). `:figure` is pure JVM (3D demos). | New pure-JVM module **`:fuel`** for macro maths, targets, portion scaling, the search scoring and the JSON parse/validate step. It is unit-testable like the other two. |
| Network | YouTube embeds only. No other network calls. | The only new network use is the one-time pack/model download, on Wi-Fi, which the user starts. Logging and inference never touch the network. |
| Size | 1.9 MB release APK. | Large assets stay **out of the APK** (see §6). |

## 2. Changes to the brief for this repo

The brief stays as written except where something here doesn't hold.

1. **The phone's built-in SQLite has no FTS5.** Android's system SQLite is built without FTS5. We use `androidx.sqlite:sqlite-bundled`, which builds SQLite with `SQLITE_ENABLE_FTS5`, through its `SQLiteDriver` API directly. Room is not used, so there's no KSP; that matches how the app is already built.
2. **No `sqlite-vec` on the phone.** The bundled driver can't load extensions without a custom native build. Vector search is instead a **brute-force int8 cosine scan in Kotlin** over embeddings stored as BLOBs. About 25k rows × 384 dims comes to roughly 10 MB, and a scan takes 10–20 ms on a mid-range phone. The ml-pipeline still uses `sqlite-vec` for its own evaluation.
3. **Vector search is only used with AI on.** Lite Mode has a person typing the query, so FTS5 plus aliases plus trigram fuzzy matching is enough and needs no encoder. The MiniLM-L6 encoder (int8 LiteRT, about 23 MB) ships **in the AI download pack** next to Gemma. It is only needed to match the VLM's `canonical_search_term` to the database.
4. **Barcode and OCR use ML Kit's bundled models**, not the Play Services ones, so they work on a phone that has never been online. CameraX handles the viewfinder. This adds about 6–8 MB to the APK, the one size cost we accept, because scanning is the core of Lite Mode.
5. **ARCore depth is opportunistic.** It's used only when ARCore is already installed and the phone supports Depth. Otherwise the prompt falls back to anchoring scale on utensils, hands, a katori or a roti. We never ask the user to install ARCore.
6. **`ENABLE_AUDIO_NOTES = false`** (my choice). The confirmation sheet's gram slider and the "+1 tsp ghee" chips cover what a voice note would say. Leaving it off saves about 230 MB on disk and avoids a microphone permission.
7. **The Laya router** is our own **noul / choice / score** heads on **SmolVLM-256M (Apache-2.0)**, trained in plain PyTorch. `thaitea/laya-vision-201m` exists (CC BY-NC-SA) and is used **only as a reference or teacher during development, never shipped**. I couldn't find a public `laya-train` package, so `pipeline/laya/` implements the same recipe itself: soft-CE, option shuffling and per-type temperature calibration.

## 3. Storage: two SQLite files plus the existing JSON

```
filesDir/kasrazen/state.json     existing workout state; one new field: Saved.fuel (targets + settings)
filesDir/fuel/foods.db           read-only reference data; replaced whole when a pack updates
filesDir/fuel/diary.db           the user's logs and meal memory; included in backup/export
filesDir/fuel/models/            gemma-food.litertlm, router.tflite, minilm.tflite (downloaded)
```

The reference foods and the user's own data are kept in separate files. That way a database update can never touch a user's log, and backups stay small.

### foods.db (built by `ml-pipeline/db/`)

```sql
CREATE TABLE pack (id TEXT PRIMARY KEY, name TEXT, version TEXT, source TEXT, licence TEXT, rows INTEGER);

CREATE TABLE food (
  id          INTEGER PRIMARY KEY,
  pack        TEXT NOT NULL REFERENCES pack(id),    -- usda_fnd, usda_sr, fndds, ifct, in_dishes, off_in ...
  src_id      TEXT,                                  -- fdc_id / IFCT code / OFF barcode
  name        TEXT NOT NULL,                         -- canonical: "Chicken breast, grilled"
  kind        TEXT NOT NULL,                         -- ingredient | dish | packaged
  prep        TEXT,                                  -- grilled|boiled|fried|curry|raw|baked|steamed|other
  kcal REAL, protein REAL, carbs REAL, fat REAL, fiber REAL, sugar REAL, sodium_mg REAL,  -- per 100 g
  density     REAL,                                  -- g per ml, for liquids and dals
  quality     INTEGER NOT NULL                       -- 3 lab (USDA Foundation/IFCT) 2 survey (FNDDS/SR) 1 label (OFF)
);
CREATE TABLE portion (food INTEGER REFERENCES food(id), label TEXT, grams REAL);  -- "1 katori", "1 medium roti", "1 cup"
CREATE TABLE alias   (food INTEGER REFERENCES food(id), text TEXT, lang TEXT);    -- "anda", "dahi", "curd", "paneer tikka"
CREATE TABLE barcode (code TEXT PRIMARY KEY, food INTEGER REFERENCES food(id), brand TEXT, serving_g REAL);
CREATE TABLE embedding (food INTEGER PRIMARY KEY REFERENCES food(id), v BLOB);   -- int8[384] + scale; only in the AI pack

CREATE VIRTUAL TABLE food_fts USING fts5(name, aliases, content='', tokenize='unicode61 remove_diacritics 2');
CREATE VIRTUAL TABLE food_tri USING fts5(name, tokenize='trigram');               -- typo tolerance: "panner" → paneer
```

**Search order** (`fuel.Search`, pure JVM, tested on the desktop):
1. exact barcode;
2. FTS5 BM25 over name + aliases;
3. trigram fuzzy;
4. vector cosine, only with AI on.

The scores are combined. Ties go to rows that match the VLM's `prep` and have a higher `quality`. If the best score is under a threshold, the model's `fallback_*` values are used and the item gets an amber badge.

### diary.db

```sql
CREATE TABLE entry (
  id INTEGER PRIMARY KEY, day INTEGER NOT NULL,       -- epoch day, same clock as the workout engine
  at INTEGER NOT NULL, meal TEXT,                     -- breakfast|lunch|dinner|snack
  food INTEGER, name TEXT NOT NULL, grams REAL NOT NULL,
  kcal REAL, protein REAL, carbs REAL, fat REAL, fiber REAL,  -- frozen at log time; a later DB update never rewrites history
  source TEXT NOT NULL,                               -- barcode|label|search|photo|fallback|quick|memory
  trust INTEGER NOT NULL,                             -- 2 green exact, 1 blue photo+DB, 0 amber AI-only
  group_id INTEGER                                    -- items logged together from one photo
);
CREATE TABLE addon (entry INTEGER REFERENCES entry(id), label TEXT, kcal REAL, fat REAL);  -- "+1 tsp ghee"
CREATE TABLE memory (                                 -- corrected meals offered again as "Same as yesterday's …"
  id INTEGER PRIMARY KEY, title TEXT, items TEXT,     -- JSON: [{food,name,grams,addons}]
  uses INTEGER, last_at INTEGER, sig BLOB             -- sig: sorted canonical ids, for 1-tap matching
);
CREATE TABLE custom_food (...same columns as food..., created_at INTEGER);  -- user-made foods and recipes
```

## 4. Targets: training days and rest days

The targets live in the pure-JVM `fuel.Targets` module and use data the app already has:

- **Body numbers:** `Profile.body` already holds age, sex, height and weight (all optional). If any are missing, the FUEL first-run sheet asks for them once.
- **Energy:** Mifflin-St Jeor for BMR, × an activity factor, ± the goal's adjustment. The goal comes from the workout `Goal`: build muscle is +250 kcal, endurance +150, general fitness is maintenance. The fuel sheet can set a cut or bulk explicitly.
- **Training day vs rest day.** A day counts as a training day if a session was logged that day, or if today's quest is unlocked and planned:
  - training days get +10 % carbs and calories;
  - rest days get the base;
  - protein is the same on both, 1.6–2.2 g/kg depending on goal.
- **Day switch:** when a session is saved, today becomes a training day straight away and the rings move. The session summary gets a line like "Fuel: 42 g protein to go today."
- **Trends:** daily and weekly charts drawn on the same `Canvas` style as Path's progress, with workout days marked.

## 5. UX

- **FUEL tab:**
  - day rings for kcal, protein, carbs, fat and fiber, using the kit's `Bar` and big `Odometer` numbers;
  - a "Training day" / "Rest day" label;
  - meals as rule-separated rows, the same style as Today's quest;
  - one big `KeyButton("Log food")` and a hold-to-scan camera key.
- **Capture flow:** viewfinder → barcode or label snaps immediately (green) → otherwise the router → Gemma (blue or amber) → **confirmation sheet**. The sheet has:
  - an item card per food with 0.5× / 1× / 1.5× keys and a gram slider; kcal and macros update live;
  - hidden-fat chips when `likely_hidden_fats` is set;
  - a trust badge on each item;
  - "Save" (`HoldButton`, matching how sessions start).
- **Meal memory:** if the captured items' signature matches a remembered meal, the sheet opens with "Same as yesterday's dal-chawal?" as a one-tap option.
- **Lite Mode:**
  - It turns on automatically below 4 GB RAM, or when the AI pack isn't installed.
  - It covers barcode, label OCR, search, quick add, recent foods and meal memory.
  - The camera key reads "Scan barcode or label" instead of "Snap a meal".
- **Settings in YOU:** Fuel targets, the AI pack (download, size, delete), Lite Mode forced on or off, and export to CSV or JSON. Export goes alongside the existing backup.

## 6. Size and RAM budget

| Piece | Where | Size | RAM |
|---|---|---|---|
| App + ML Kit barcode/text + CameraX + sqlite-bundled | APK | ~10 MB (now 1.9) | ~small |
| Core food pack: USDA Foundation+SR+FNDDS, Indian dishes | **APK asset, compressed**, unpacked on first open | ~6 MB in APK → ~25 MB on disk | page cache |
| Barcode pack: OFF, India-first, ~80k products | Download (Wi-Fi) | ~8 MB → ~20 MB | page cache |
| AI pack: Gemma food `.litertlm` + router + MiniLM + embeddings | Download (Wi-Fi, resumable) | target ≤ **1.3 GB** pruned (2.58 GB stock) | Gemma loaded only while the camera is open; unloaded 45 s after logging. Router + MiniLM ~120 MB, resident only while FUEL is open |

The core pack ships inside the APK, so logging works offline from the moment the app is installed. Downloads come from fixed URLs I'll set in M2 (Hugging Face Hub or GitHub Releases). They're checked with SHA-256 and resume with HTTP Range.

## 7. Training plan on your hardware

Your split works, with these details:

| Step | Where | Tooling | Notes |
|---|---|---|---|
| Build food DB, corpus, dataset | Mac | Python 3.12 (uv venv; system 3.15 is too new for the ML wheels) | All CPU |
| Teacher labels (silver JSON) | Mac **or** T4 | Gemma 4 E4B via MLX (Mac) or a 4-bit 7B VLM on T4 | A few thousand images, overnight |
| Vocab/PLE pruning, audio strip | Mac | `safetensors` slicing per tensor (mmap), so it never holds the whole bf16 model in 16 GB | |
| Gemma QLoRA | **Mac, MLX** (`mlx-vlm` LoRA, 4-bit base) | batch 1, grad-accum 8, 512 px, seq ≤ 1024 | ~6–9 GB peak; an evening for a few thousand steps |
| Fuse adapters → bf16 HF weights | Mac | `mlx_vlm` fuse with de-quantize | Reports say Gemma 4 fuse is shaky; the script checks the fused model's outputs against the adapter model's before moving on |
| Router (SmolVLM-256M → 8–12 layers + heads) | **Mac, PyTorch MPS** | plain PyTorch | Fits easily |
| `.litertlm` / router `.tflite` export | **Colab** (high-RAM CPU runtime; the T4 isn't needed for conversion) | `litert-torch` | Export holds the whole model in fp32, which is too much for 16 GB |
| Eval: JSON validity, top-1/3 DB match, gram MAE, kcal MAPE vs direct guess | Mac + phone | | Also measured on the device: tokens/s, load time, peak RAM |

## 8. Risks I'd rather say now

1. **Pruning the vocabulary is the riskiest step.** Slicing the embedding and PLE tables is simple. The hard part is the tokenizer: the `.litertlm` file embeds its own SentencePiece model, so it has to be **rebuilt with the reduced vocabulary**, and the converter has to accept a non-stock `vocab_size`. I'll prove that on a tiny run in M3 before spending training time. **Fallback:** ship the fine-tuned model with its full vocabulary (about 2.6 GB). Everything app-side is the same either way.
2. **Licences, if Kasrazen will be sold or put on Play:**
   - USDA and FNDDS are public domain.
   - Open Food Facts is ODbL. We must credit it and publish our pruned extract under ODbL. Fine.
   - IFCT 2017 (NIN/ICMR) has no stated reuse licence. Until NIN confirms, the Indian pack is built from *dishes computed from USDA ingredient values with Indian recipes and portions* (katori, roti and so on), and IFCT values are used only if you supply your own copy at build time.
   - Food-101 and UEC-Food are research-only. They're fine for experiments, but a shipped model trained on them is a grey area. The dataset builder tags every sample with its licence, so a "commercial-clean" mix can be trained separately.
3. **Model accuracy:** a 2B model guessing grams will be off by ±30 % on hard plates even after tuning. The design already handles this: the grams are editable, the database supplies the macros, and badges show how much to trust each item. The eval reports the two-step pipeline against a model that guesses calories directly, so we'll know how much the approach helps.
4. **Phones:** LiteRT-LM GPU needs OpenCL. Phones without it fall back to CPU, at about 3–6 tok/s. That's still enough for ~300 tokens in 1–2 min, but too slow to feel good. The app will measure the phone once and suggest Lite Mode if it's slow.

## 9. Milestones

**M1: the database, logging and the FUEL tab, with no AI** (shippable on its own)
- `ml-pipeline/db/`:
  - USDA FDC (Foundation + SR Legacy + FNDDS) ingest;
  - the Indian dishes pack;
  - the OFF India-first pruned extract;
  - aliases (Hinglish included);
  - FTS5/trigram tables, validator and pack manifest.
- `:fuel` module: macro maths, `Search`, `Targets`, portion scaling, hidden-fat add-ons, meal-memory matching, and unit tests.
- App:
  - `sqlite-bundled` storage, the FUEL tab, search/quick add/recent foods, and the confirmation sheet;
  - CameraX + ML Kit barcode, and label OCR that parses the nutrition panel;
  - training/rest-day targets, rings on TODAY, trends, and CSV/JSON export;
  - Lite Mode is simply the default.
- APK sent for a test on your phone.

**M2: the on-device inference layer**
- `RouterEngine` and `FoodVisionEngine` interfaces with LiteRT-LM implementations.
- First run uses the **stock** `gemma-4-E2B-it.litertlm` and a zero-shot router, so the app path is proven before any of our own training.
- The parts around the models:
  - a prompt builder with scale hints and an ARCore depth probe;
  - constrained JSON with schema validation and one retry;
  - a memory manager (lazy load, unload 45 s after logging, a RAM gate);
  - a resumable download manager with SHA-256 checks;
  - the vector search step.

**M3: `ml-pipeline/` training, compression and export**
- The scripts:
  - `strip_audio.py`
  - `prune_vocab_ple.py`, plus a tokenizer rebuild proven first on a tiny run
  - `build_dataset.py`, using teacher distillation
  - `train_gemma4_food.py` (MLX)
  - `fuse_and_check.py`
  - `export_litert.py` (Colab notebook)
  - the Laya-recipe router: `prune_and_train_laya.py` (MPS), calibration, and `export_laya.py`
  - `eval/`
- YAML configs and a README with the exact commands for the Mac and Colab.
- The trained models replace the stock ones in the app.

```
workout-app/
  fuel/                       # new pure-JVM module (like :engine)
    src/main/kotlin/app/kasrazen/fuel/{Macros,Search,Targets,Portion,Addons,Memory,VisionJson}.kt
    src/test/kotlin/...
  app/src/main/kotlin/app/kasrazen/
    data/fuel/{FoodDb,Diary,Packs,Downloads}.kt
    feature/fuel/{Fuel,LogFood,Search,Confirm,Camera,Trends,FuelSettings}.kt
    ai/{RouterEngine,FoodVisionEngine,LiteRtVision,LiteRtRouter,Prompt,ModelMemory,Device}.kt   # M2
  app/src/main/assets/fuel/core.db.zst
  ml-pipeline/
    README.md  pyproject.toml  configs/*.yaml
    db/{fetch_usda.py,ingest_usda.py,indian_dishes.py,ingest_off.py,ingest_ifct.py,aliases.py,build_db.py,validate_db.py,embed_foods.py}
    gemma/{strip_audio.py,prune_vocab_ple.py,build_dataset.py,distill_teacher.py,train_gemma4_food.py,fuse_and_check.py,export_litert.py}
    laya/{prune_and_train_laya.py,calibrate.py,export_laya.py}
    eval/{eval_vision.py,eval_router.py,bench_device.md}
    notebooks/colab_export.ipynb
```
