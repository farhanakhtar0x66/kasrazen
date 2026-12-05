# Kasrazen ML pipeline

Builds the offline food database the app ships with and trains its two on-device models:

- **Food model.** Gemma 4 E2B, fine-tuned. Given a photo, it writes the app's JSON: each food, its canonical name, and its grams. The phone then looks every name up in its own database, so calories come from data, not from the model.
- **Router.** A small image classifier (MobileNetV3, ~4 MB). It decides what the camera sees (a plated meal, a package, a nutrition label, a blurry shot, or not food) before the 2.6 GB model is loaded. A SmolVLM-256M router is kept as an alternative (`laya/`), but it is ~60× slower.

The benchmark is a plate of **rajma + rice + dahi**. It should come back as three items with the right grams. `eval_food.py` prints a per-plate table for exactly that.

## Pipeline

```
                 db/build_db.py ─────────────► out/core.db   (the app's food database; also the model's answer vocabulary)
                                                   │
 public datasets ─► dataset/build_dataset.py ─► records.jsonl ─► dataset/distill_teacher.py ─► distilled.jsonl
 + your weighed plates   (entity splits, ≥2 sources,      (teacher labels the photos that have no weights;
                          terms checked against core.db)   schema, identity and gram checks)
                                                   │
 google/gemma-4-E2B-it ─► gemma/strip_audio.py ─► gemma/prune_vocab_ple.py ─► gemma/train_gemma4_food.py ─► gemma/export_litert.py ─► .litertlm
                          (drop audio tower)      (262k → ~15k tokens; slices    (LoRA: MLX on Mac /          (merge into bf16,
                                                   embeddings, LM head, PLE)      PEFT on Colab T4)            litert-torch, opt. GGUF)
                                                                                                │
                                                                                     eval/eval_food.py   (validity, top-1/3, gram MAE, kcal MAPE
                                                                                                          two-step vs direct, benchmark plates)

 route photos ─► classifier/train_router.py ─► router_cnn.pt ─► classifier/export_router.py ─► router.tflite ─► app/src/main/assets/router/
 (kz/routing.py:  (MobileNetV3, ImageNet-pretrained,      (LiteRT fp32 / dynamic INT8,     (--install; the app uses it
  same photo set   fine-tuned, soft-CE + quality head,     measured: size, ms, accuracy)     instead of ML Kit's heuristics)
  and splits)      temperature calibration)

 alternative: SmolVLM-256M ─► laya/prune_and_train_laya.py ─► laya/export_laya.py   (~670 ms on a Mac CPU: too slow for 50 ms)
```

The app's prompt, system text and JSON schema live in `schema/`. They are written from Kotlin by `ContractTest` (`KZ_WRITE_CONTRACT=1 ./gradlew :fuel:test`), and that same test fails if the two copies drift apart. Training uses those exact files, so the model learns exactly what the phone asks.

## Hardware split

| Step | Where | Why |
|---|---|---|
| Database, dataset build, eval scoring | Mac | CPU only, minutes |
| Teacher distillation | Mac (MLX) or any OpenAI-compatible server | the teacher is the slow part; a llama-server on a bigger box works too |
| Gemma QLoRA | **Mac M5 Air 16 GB, MLX 4-bit**, or Colab T4 with PEFT (`train.backend=peft`) | 4-bit base plus rank-16 LoRA fits in 16 GB |
| Router training | Mac, PyTorch MPS | MobileNetV3 fine-tunes on a few thousand photos in minutes |
| Router export | Mac, in `.venv-litert` | litert-torch pins its own torch, so it gets its own environment |
| `.litertlm` export | CPU with roughly 32 GB RAM (a Colab High-RAM runtime if the Mac runs out) | litert-torch traces the whole model |

## Setup

```bash
cd ml-pipeline
uv sync --group core --group gemma --group laya      # Mac
uv pip install --python .venv/bin/python torchvision # classifier router training
uv venv --python 3.12 .venv-litert && uv pip install --python .venv-litert/bin/python litert-torch torchvision pillow pyyaml
uv tool install litert-torch-nightly                 # only on the machine that runs the .litertlm export
.venv/bin/python -I -m pytest -q tests               # 17 smoke tests, no downloads, ~2 min
```

Gemma 4 E2B and SmolVLM-256M are not gated: `hf download` works without a login. The classifier's ImageNet weights come from torchvision (BSD-3) on first use.

## Run it

```bash
# 0. the food database (already built: out/core.db)
.venv/bin/python -I db/build_db.py

# 1. datasets → records (see "Datasets" below for what goes in data/raw/)
.venv/bin/python -I dataset/build_dataset.py
TEACHER_API_KEY=… .venv/bin/python -I dataset/distill_teacher.py --set distill.http_url=… --set distill.http_model=…
#    or on the Mac:  --set distill.backend=mlx   (default teacher: Qwen2.5-VL-7B 4-bit)

# 2. Gemma: download, strip, prune (check each with --inspect first; tensor names are verified there)
hf download google/gemma-4-E2B-it --local-dir work/gemma/base
.venv/bin/python -I gemma/strip_audio.py --src work/gemma/base --inspect
.venv/bin/python -I gemma/strip_audio.py --src work/gemma/base --dst work/gemma/noaudio
.venv/bin/python -I gemma/prune_vocab_ple.py --src work/gemma/noaudio --inspect
.venv/bin/python -I gemma/prune_vocab_ple.py --src work/gemma/noaudio --dst work/gemma/pruned

# 3. train, then merge and export
.venv/bin/python -I gemma/train_gemma4_food.py
.venv/bin/python -I gemma/export_litert.py

# 4. measure: the base model first (the baseline), then yours
.venv/bin/python -I eval/eval_food.py --set eval.backends=[mlx] --mlx-model work/gemma/mlx-q4
.venv/bin/python -I eval/eval_food.py --set eval.backends=[mlx] --mlx-model work/gemma/mlx-q4 --adapter work/gemma/adapters --direct

# 5. router: photos in data/raw/router/{plated,packages,labels,blurry,not_food}/<one folder per thing>/
.venv/bin/python -I dataset/fetch_router_photos.py                    # Commons + Open Food Facts, licences in SOURCES*.csv
.venv/bin/python -I dataset/fetch_router_photos.py --only labels      # nutrition tables (Open Food Facts product API)
.venv/bin/python -I dataset/fetch_router_photos.py --only not_food    # slowly: Commons rate-limits hard
.venv/bin/python -I classifier/train_router.py --build-only    # counts per route and split
.venv/bin/python -I classifier/train_router.py
.venv-litert/bin/python -I classifier/export_router.py --install   # measure, then copy into the app
#    then on a phone: install the app and test APKs and run CnnRouterTest with `adb shell am instrument`
#    (not connectedDebugAndroidTest: it uninstalls the app, and with it the downloaded Gemma file)
```

Every script reads `configs/gemma_food.yaml`, `configs/router_cnn.yaml` or `configs/laya_router.yaml`. Any value can be overridden with `--set a.b=value`, and the training script saves the exact config it used next to its dataset.

## Datasets

`build_dataset.py` refuses to build from fewer than two training sources, or with no weighed source. One dataset alone teaches one cafeteria's plates and one camera's scale. Sources that are missing are skipped and listed.

| Source | What it gives | Adapter | Licence (check before shipping a model trained on it) |
|---|---|---|---|
| **Your weighed plates** (`data/raw/kz_plates/`) | gold grams for the dishes you actually eat | `portion_csv` | yours |
| **Benchmark plates** (`data/raw/kz_bench/`) | test-only, never trained on | `portion_csv`, `force_split: test` | yours |
| Nutrition5k | gold grams per ingredient, overhead cafeteria shots | `nutrition5k` | CC BY 4.0 |
| Food Portion Benchmark (FPB) | 14k images, lab-weighed components | convert to `portion_csv` | not stated: ask the authors |
| Indian food image sets (Kaggle and others) | Indian dish identity (weak labels; the teacher adds grams) | `imagefolder` | varies by set |
| Food-101, UEC-Food-256 | dish identity (weak) | `imagefolder` | research use only: fine for experiments, not for a shipped model |

**Weighing your own plates** is the most valuable data you can add, and the only way to measure the benchmark honestly:

1. Put an empty plate on a kitchen scale and zero it. Add each food in turn and note its weight: rajma, then rice, then dahi.
2. Take 2–3 photos the way you would in the app: from above and at an angle, in normal light.
3. Add one row per food to `portions.csv`, following `templates/portions.csv`. Use the same `entity` for every photo of one plate, so a plate never lands in both train and test. `plate_cm` is optional; measure across the plate rim.
4. Put roughly 80% of plates in `kz_plates/` (train) and keep about 20 plates in `kz_bench/` (test only).

## What has been checked, and what hasn't

Checked by the tests, on tiny synthetic checkpoints and data:
- audio stripping
- vocabulary pruning: in-domain text encodes identically, other text round-trips through byte tokens, and table rows follow the id map
- LoRA merging for both the PEFT and MLX adapter formats
- the dataset → teacher → chat set → eval chain, including the single-source refusal and the resumable teacher
- the classifier router: training from scratch on synthetic photos (beats chance by 3×), one split per entity, the
  baked phone graph against the net, and the LiteRT export agreeing with PyTorch
- the SmolVLM router training, calibration, save/load and ONNX fp32/INT8/INT4 export

Run on the real weights (2026-12-05):
- **Audio strip:** removes 752 tensors (307M params, the whole USM encoder and its projector); nothing named audio is left.
- **Vocabulary prune:** 262,144 → 15,488 tokens, 5.1B → 2.21B params, 9.6 GB → 4.1 GB (bf16). The app's prompt, the
  chat template and the food corpus encode identically, and on the app's real 472-token prompt the pruned model's
  logits match the original's exactly (max difference 0.0) and it generates the same answer token for token.
  Gemma lists every split of a token as its own merge (514k merges for 262k tokens), so the pruner keeps the parents
  of all of them; `test_prune_keeps_every_merge_path` covers the case that broke the first version.
- **Router:** SmolVLM-256M loads; the phone-style preprocessing equals Hugging Face's exactly; ONNX INT8 is 127 MB and
  INT4 84 MB, both under budget. **Latency is not:** about 670 ms per photo on the Mac's CPU (INT8, 4 threads)
  against 50 ms. The SigLIP image encoder is ~350 ms of it at 512 px; 256 px with 6 of its 12 layers is still
  ~57 ms plus ~40 ms for the text layers. So the classifier below replaced it.
- **Classifier router** (ImageNet MobileNetV3, heads untrained, so size and speed only), Mac CPU via LiteRT:

  | model | file | MB | ms, 4 threads | ms, 1 thread |
  |---|---|---|---|---|
  | MobileNetV3-Large | fp32 | 16.2 | 4.7 | 7.1 |
  | MobileNetV3-Large | dynamic INT8 (default) | 4.4 | 10.9 | 15.1 |
  | MobileNetV3-Small | fp32 | 5.9 | 2.3 | 2.5 |
  | MobileNetV3-Small | dynamic INT8 | 1.7 | 4.4 | 6.4 |

  On the Android emulator (4 cores, under load) the app's `CnnRouter` ran the Large INT8 file in 16–130 ms, plus
  40–390 ms to shrink a 12 MP photo to 224 px. The full-integer INT8 export builds but LiteRT's CPU engine (XNNPACK)
  can't prepare it, so it's off by default. LiteRT 2.4.1 was already in the app (via LiteRT-LM): no APK growth.

- **Classifier router, trained** (2026-12-05) on 1,914 openly licensed photos: 296 plated meals (Wikimedia Commons),
  443 pack fronts and 793 nutrition tables / ingredient lists (Open Food Facts), 382 not-food scenes (Commons), and
  blurry / dark copies made at training time. MobileNetV3-Large, 12 epochs on MPS, temperature 0.77.

  | test split (231 photos) | accuracy | plated recall | barcode | label | blurry | not food | plated precision at 0.85 |
  |---|---|---|---|---|---|---|---|
  | PyTorch fp32 | 0.935 | 0.85 | 0.90 | 0.91 | 1.00 | 1.00 | 1.00 |
  | LiteRT dynamic INT8 (installed) | 0.939 | | | | | | |

  Most mistakes are packs read as labels and back; in the app a barcode or a nutrition table that ML Kit actually
  reads overrides the classifier, so those cost little. Three plates went to NOT_FOOD (the safe side: the user is
  told, and the 2.6 GB model isn't woken for nothing). Only 296 plates: more, especially phone photos of Indian
  meals, is the first thing to add.
- **Gemma 4 E2B, untuned, on 10 online Indian plates** (app androidTest `PlatePipelineTest`, emulator CPU, 25–85 s a
  photo). The prompt's own examples once made it answer "rajma, rice, dahi" for nearly every plate; with no dish
  names in the rules and a "how it looks" glossary it names paneer butter masala, poha, chole, palak paneer and dal,
  and rajma on 2–3 of 4 rajma-chawal photos. It still confuses rajma with chole or a generic "curry", and grams
  cluster on round numbers. Fine-tuning on weighed plates (step 2) is what's meant to fix that.
- **Speed** (2026-12-06, `VisionSpeedTest`, emulator CPU; a tester waited longer than the meal took on v0.2.0). Of
  ~95 s a photo, the image encoder took 16–26 s at the default 280 visual tokens, prefilling ~920 prompt tokens ~11 s,
  and decoding ~450 tokens of pretty-printed JSON at 5–9 tokens/s the rest. Changes, now the contract:
  - the answer is one `food | grams | prep | kcal | protein | carbs | fat` line per item and a last `meal:` line
    (`Vision.render`, `contract.render`): ~20 tokens a food instead of ~110;
  - `visualTokenBudget` 140: image encoding 17 s → 4–8 s, and identification no worse than at 280 on the 11 test
    plates (70 is 2.5 s but starts dropping foods);
  - a shorter prompt (~630 tokens prefilled with the image), the output cap at 256, no constrained-JSON second pass,
    and the answer streamed so each food shows the moment its line is done.

  Result on a quiet emulator: 4–14 s a photo, the first food at ~4–7 s. Speculative decoding (MTP) gave +13% decode
  but a slower first token; YNNPACK failed to start. Identification with the line prompt is about the same as
  before: rajma is still often called dal, and a white lump on dal was read as paneer. A plain item name now
  grounds to the hand-written Indian row of exactly that name (paneer → Paneer, not Paneer butter masala).

Not run yet:
- **mlx-vlm and litert-torch flags.** The scripts read `--help` and pass only flags that exist. A flag that's missing is reported, never silently dropped.
- **The MLX LoRA scale.** The merge assumes `alpha / rank`. If your mlx-vlm version scales differently, pass `export_litert.py --scale`, then compare the merged model with the adapter in `eval_food.py`.
- **A pruned tokenizer inside the `.litertlm`.** If the converter rejects it, set `prune_vocab.enabled: false`. You lose the size win but nothing else.
- **Router latency on a real phone.** `CnnRouterTest` logs it; the emulator numbers above are only a rough guide.
