# Kasrazen ML pipeline

This folder builds the offline food database the app ships with, and trains the two small image models that run on the phone.

**How the app reads a plate photo (v0.3):**
- **Router.** A small image classifier (MobileNetV3, about 4 MB). It decides what the camera sees: a plated meal, a package, a nutrition label, a blurry shot, or not food.
- **Dish recognizer (DishNet).** A multi-label MobileNetV3, trained ahead of time on about 110 dishes, mostly Indian. It ships inside the APK and answers in about 0.1 s.
  - Each class names its foods.db row exactly, with a typical serving, so calories come straight from the database.
  - Mixed plates are its weak spot.
- **Gemini 3.5 Flash-Lite**, if the user turns on precise reading with their own API key. It reads the plates the recognizer isn't sure of, and the plates the user asks it to.
- **Corrections.** When the user writes what's wrong ("it's rajma not dal, 2 rotis"), the plate is fixed from the database, and the fix is remembered. The same mistake is corrected next time on that phone.
- **Shared plates (opt-in beta).** Users who turn on "Share anonymously" send each logged photo plate (shrunk, EXIF stripped) with both readings, what they logged and what they typed, to the developer's Supabase project. `dataset/fetch_dish_data.py shared` pulls them in as labelled home plates for the next training run (see [Retraining from shared plates](#retraining-from-shared-plates)).

Calories always come from the database (database row × grams), never from a model.

Gemma 4 E2B (an on-device vision-language model, 2.6 GB) read plates in v0.2. It was removed in v0.3: 10–27 s a photo on a 4 GB phone, and it confused Indian dishes. Its training scripts were removed with it.

The benchmark is a plate of **rajma + rice + dahi**. It should come back as three items with the right grams.

## Pipeline

```
 db/build_db.py ─► out/core.db   (the app's food database: USDA + INDB + the curated Indian core in db/indian_core.yaml)

 configs/dish.yaml ─► dataset/fetch_dish_data.py ─► dish/train_dish.py ─► dish/export_dish.py ─► app assets/dish/
                      (Khana, FPB crops, Commons)   (MobileNetV3, made-up plates)  (LiteRT, INT8 weights + classes.json)

 route photos ─► classifier/train_router.py ─► classifier/export_router.py ─► app assets/router/

 food photos with grams ─► dataset/build_dataset.py ─► dataset/distill_teacher.py ─► eval/eval_food.py
                           (entity splits, ≥ 2 sources)  (a big VLM labels photos)    (top-1/3, gram MAE, kcal MAPE)

 alternative router: SmolVLM-256M (laya/)   (~670 ms on a Mac CPU: too slow)
```

The answer format and JSON schema in `schema/` are written from Kotlin by `ContractTest` (`KZ_WRITE_CONTRACT=1 ./gradlew :fuel:test`), and that test fails if the two copies drift apart.

## Dish recognizer

```
configs/dish.yaml ─ 110 classes: exact foods.db row, typical grams, katori/glass type, sources (Khana labels, FPB classes, Commons phrases)
       │
dataset/fetch_dish_data.py commons|khana|fpb ─► data/raw/dish/{commons,khana/images,fpb/crops} + SOURCES.csv
       │
dish/train_dish.py ─► work/dish/dishnet.pt   (MobileNetV3-Large @ 256 px, sigmoid per class; half the training
       │                                       samples are made-up plates of 2–4 dishes pasted as katoris)
dish/export_dish.py --install ─► app/src/main/assets/dish/{dishnet.tflite, classes.json}   (.venv-litert)
```

**How it reads a plate:**
- **Five views in one call:** the whole photo and its four corner tiles (60% of each side). For each class it keeps the most confident view, so a katori of dahi at the plate's edge isn't lost. Training-time evaluation cuts the same views (`views()` in `dish/dishnet.py`, `DishNet.views` in the app).
- **Two thresholds:**
  - the main one is fitted on held-out made-up plates;
  - once one dish passes it, others need only `infer.also` (0.5), because a real plate's second dish scores lower.
- **Whole-plate classes** ("rajma chawal", "thali") list their parts, so seeing both doesn't log the rice twice. They ground to the database combo with its usual portions.
- **Katori and glass dishes** scale to the user's own katori and glass sizes.

```bash
.venv/bin/python -I dataset/fetch_dish_data.py commons
.venv/bin/gdown --folder <Khana Drive folder, see khana.omkarprabhu.in> -O data/raw/dish/khana
.venv/bin/python -I dataset/fetch_dish_data.py khana
.venv/bin/hf download issai/Food_Portion_Benchmark --repo-type dataset --include "FPB_Dataset/RGB/train/*" \
    --include "FPB_Dataset/RGB/val/*" --include "FPB_Dataset/RGB/data.yaml" --local-dir data/raw/dish/fpb
.venv/bin/python -I dataset/fetch_dish_data.py fpb
.venv/bin/python -I dish/train_dish.py --build-only
.venv/bin/python -I dish/train_dish.py
.venv-litert/bin/python -I dish/export_dish.py --install
# on the phone: adb shell am instrument -w -e class app.kasrazen.data.fuel.ai.DishNetTest app.kasrazen.test/androidx.test.runner.AndroidJUnitRunner
```

**First model (2026-12-06):**
- **Data:** Khana 79,801 photos (bare-hash JPEGs with macOS `._` twins in the tarball), FPB 4,000 crops, Commons 2,204.
- **Training:** 10 epochs on MPS, about 2 h.
- **Test results:**
  - Single photos: top-1 0.884, top-3 0.962 (rajma chawal 0.94, chole bhature 0.97, palak paneer 0.96).
  - Made-up plates at threshold 0.83: precision 0.85, recall 0.68.
- **Shipped as weight-only INT8 since v0.4.0** (4.6 MB). Weights are stored in 8 bits and expanded to float when the model loads, so the maths is float:

  | format | MB | ms, 4 threads (Mac) | test top-1 | top-1 agrees with PyTorch |
  |---|---|---|---|---|
  | fp32 (shipped until v0.3.6) | 16.7 | 7.5 | 0.877 | 1.000 |
  | dynamic INT8 (rejected) | 4.5 | 21.6 | 0.873 | 0.947 |
  | **weight-only INT8** | 4.6 | 7.1 | 0.877 | 0.983 |

  `configs/dish.yaml` → `export.install_format: weight_int8` picks it; `fp32` goes back.
- **Emulator speed:** about 70–110 ms a photo.
- **Unseen real web plates:**
  - single dishes were right (aloo paratha, masala dosa, chole bhature);
  - mixed home plates were weak (a rajma chawal thali came back as pulao at 0.98);
  - a tester's dal-rice plate got nothing.
- **Next:** segment, then classify (instance masks, then per-crop matching). That's Phase 2 of the v0.3 plan.

**Licences and portions:**
- Khana (research and education only) and FPB (CC BY-NC 4.0) are non-commercial. The owner chose to use them (2026-12-06), so the app must stay free while this model ships. Retrain on Commons and other open sets alone before any paid release.
- Portions are typical servings, not measured. IIIT Hyderabad's weighed Indian thali set is what's needed to learn and measure them: WED, 1,394 photos with grams per item, at `cvit.iiit.ac.in/images/datasets/food_nutrition/WED.tar.gz`. Its host was down when this was built.

## Retraining from shared plates

The app's opt-in sharing writes to a Supabase project the developer owns (tables `plates` and `events`, private bucket `plates`; schema in [`../supabase/schema.sql`](../supabase/schema.sql)). The app's key can only add rows; reading needs the project's **secret (service) key**, which lives only in your shell, never in a file here.

```bash
export SUPABASE_URL=https://<project>.supabase.co
export SUPABASE_SERVICE_KEY=<Project Settings → API keys → secret key>
.venv/bin/python -I dataset/fetch_dish_data.py shared      # new plates since the last run → data/raw/dish/fixes/shared/
.venv/bin/python -I dish/train_dish.py                      # picks up fixes/*/labels.jsonl with the other home plates
.venv-litert/bin/python -I dish/export_dish.py --install    # measured against PyTorch, then copied into the app
```

Each shared plate is labelled by what the user logged (else Gemini's reading), mapped to DishNet classes by exact foods.db row. Foods no class covers are printed: those are the candidates for new classes. `fixes/shared/state.json` remembers how far the last run got.

## Hardware split

| Step | Where | Why |
|---|---|---|
| Database, dataset build, eval scoring | Mac | CPU only, minutes |
| Dish recognizer and router training | Mac, PyTorch MPS | MobileNetV3 on ~85k photos: about 12 min an epoch |
| Exports | Mac, in `.venv-litert` | litert-torch pins its own torch, so it gets its own environment |
| Teacher labelling | Mac (MLX) or any OpenAI-compatible server | the teacher is the slow part |

## Setup

```bash
cd ml-pipeline
uv sync --group core --group gemma --group laya      # Mac ("gemma" group = mlx-vlm and friends, used by the teacher/eval)
uv pip install --python .venv/bin/python torchvision gdown
uv venv --python 3.12 .venv-litert && uv pip install --python .venv-litert/bin/python litert-torch torchvision pillow pyyaml
.venv/bin/python -I -m pytest -q tests               # smoke tests, no downloads, ~2 min
```

The classifiers' ImageNet weights come from torchvision (BSD-3) on first use.

## Run it

```bash
# the food database (already built: out/core.db, copied to app/src/main/assets/fuel/foods.db)
.venv/bin/python -I db/build_db.py --out out/core.db --off data/off_in.jsonl

# router: photos in data/raw/router/{plated,packages,labels,blurry,not_food}/<one folder per thing>/
.venv/bin/python -I dataset/fetch_router_photos.py                    # Commons + Open Food Facts, licences in SOURCES*.csv
.venv/bin/python -I classifier/train_router.py
.venv-litert/bin/python -I classifier/export_router.py --install
#    then on a phone: install the app and test APKs and run CnnRouterTest with `adb shell am instrument`

# measuring photo readers on weighed plates (any model's predictions, or an mlx-vlm model)
.venv/bin/python -I dataset/build_dataset.py
.venv/bin/python -I eval/eval_food.py --predictions preds.jsonl
```

Every script reads `configs/dish.yaml`, `configs/router_cnn.yaml`, `configs/food_data.yaml` or `configs/laya_router.yaml`. Any value can be overridden with `--set a.b=value`.

## Datasets

| Source | What it gives | Used by | Licence |
|---|---|---|---|
| Khana | 131k web photos, 80 Indian dishes | DishNet | non-commercial research |
| Food Portion Benchmark (FPB) | 14k lab photos, boxes and grams per item, 138 Central Asian dishes | DishNet crops; portion work | CC BY-NC 4.0 |
| Wikimedia Commons | dishes the others miss; router plates and scenes | DishNet, router | CC BY / BY-SA / CC0 |
| Open Food Facts | pack fronts, nutrition tables | router; barcode pack in foods.db | CC BY-SA / ODbL |
| IIIT-H Indian Thali (ITD masks, WED grams) | real thalis with weighed items | (wanted: host down 2026-12-06) | not stated |
| Nutrition5k | overhead RGB-D, plate mass | (planned for portions) | CC BY 4.0 |
| Your weighed plates (`data/raw/kz_plates/`, `kz_bench/`) | gold grams for what you eat | eval | yours |

`build_dataset.py` refuses to build from fewer than two sources, or with no weighed source. **Weighing your own plates** is still the best way to measure portions honestly. Weigh each food on a kitchen scale, take 2–3 photos, and add one row per food to `portions.csv` (see `templates/portions.csv`). Keep about 20 plates in `kz_bench/` as a test set that is never trained on.

## What has been checked

These are checked by the tests, on tiny synthetic data:
- the dish recognizer: splits and caps, made-up plates, the phone's five views, training and evaluation, the baked graph against the net, and every class naming a real foods.db row;
- the classifier router: training from scratch, one split per entity, and the baked graph and LiteRT export agreeing with PyTorch;
- the dataset → teacher → eval chain, including the single-source refusal and the resumable teacher;
- the SmolVLM router: training, calibration, and ONNX export.

**Router, trained (2026-12-05):**
- **Data:** 1,914 openly licensed photos, MobileNetV3-Large, 12 epochs.
- **Test accuracy:** 0.935, with plated precision 1.00 at 0.85.
- **Mistakes:** mostly packs read as labels and back, which costs little because ML Kit's barcode and OCR readings override the classifier.
- **Emulator speed:** 16–130 ms, plus the photo resize.
