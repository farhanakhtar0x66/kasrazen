# Kasrazen ML pipeline

Builds the offline food database the app ships with and trains its two on-device models:

- **Food model.** Gemma 4 E2B, fine-tuned. Given a photo, it writes the app's JSON: each food, its canonical name, and its grams. The phone then looks every name up in its own database, so calories come from data, not from the model.
- **Router.** SmolVLM-256M, cut down. It decides what the camera sees (a plated meal, a package, a nutrition label, a blurry shot, or not food) before the 2.6 GB model is loaded.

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
                          (drop audio tower)      (262k → ~32k tokens; slices    (LoRA: MLX on Mac /          (merge into bf16,
                                                   embeddings, LM head, PLE)      PEFT on Colab T4)            litert-torch, opt. GGUF)
                                                                                                │
                                                                                     eval/eval_food.py   (validity, top-1/3, gram MAE, kcal MAPE
                                                                                                          two-step vs direct, benchmark plates)

 SmolVLM-256M ─► laya/prune_and_train_laya.py ─► router.pt ─► laya/export_laya.py ─► ONNX INT8 / INT4, LiteRT INT8 + report
                 (slice to 10 text layers, frozen vision, soft-CE, option shuffling, temperature calibration)
```

The app's prompt, system text and JSON schema live in `schema/`. They are written from Kotlin by `ContractTest` (`KZ_WRITE_CONTRACT=1 ./gradlew :fuel:test`), and that same test fails if the two copies drift apart. Training uses those exact files, so the model learns exactly what the phone asks.

## Hardware split

| Step | Where | Why |
|---|---|---|
| Database, dataset build, eval scoring | Mac | CPU only, minutes |
| Teacher distillation | Mac (MLX) or any OpenAI-compatible server | the teacher is the slow part; a llama-server on a bigger box works too |
| Gemma QLoRA | **Mac M5 Air 16 GB, MLX 4-bit**, or Colab T4 with PEFT (`train.backend=peft`) | 4-bit base plus rank-16 LoRA fits in 16 GB |
| Router training | Mac, PyTorch MPS | image features are cached once, so each epoch takes seconds |
| `.litertlm` export | CPU with roughly 32 GB RAM (a Colab High-RAM runtime if the Mac runs out) | litert-torch traces the whole model |

## Setup

```bash
cd ml-pipeline
uv sync --group core --group gemma --group laya      # Mac
uv tool install litert-torch-nightly                 # only on the machine that runs the export
.venv/bin/python -I -m pytest -q tests               # 14 smoke tests, no downloads, ~10 s
```

Gemma 4 is gated on Hugging Face. Accept its licence on the model page, then run `hf auth login`. SmolVLM-256M is Apache 2.0 and needs no login.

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

# 5. router
.venv/bin/python -I laya/prune_and_train_laya.py
.venv/bin/python -I laya/export_laya.py
```

Every script reads `configs/gemma_food.yaml` or `configs/laya_router.yaml`. Any value can be overridden with `--set a.b=value`, and the training script saves the exact config it used next to its dataset.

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
- the router training, calibration, save/load and ONNX fp32/INT8/INT4 export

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
  ~57 ms plus ~40 ms for the text layers. Hitting 50 ms needs a phone GPU/NPU delegate, a looser budget, or a
  small dedicated image classifier instead of a VLM.

Not run yet:
- **mlx-vlm and litert-torch flags.** The scripts read `--help` and pass only flags that exist. A flag that's missing is reported, never silently dropped.
- **The MLX LoRA scale.** The merge assumes `alpha / rank`. If your mlx-vlm version scales differently, pass `export_litert.py --scale`, then compare the merged model with the adapter in `eval_food.py`.
- **A pruned tokenizer inside the `.litertlm`.** If the converter rejects it, set `prune_vocab.enabled: false`. You lose the size win but nothing else.
- **Router latency on a phone.** `export_laya.py` measures on the Mac's CPU, which is faster than a phone's.
