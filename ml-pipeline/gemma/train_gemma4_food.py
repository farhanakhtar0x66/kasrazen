"""LoRA fine-tune of Gemma 4 E2B on food photos → the app's JSON.

    .venv/bin/python -I gemma/train_gemma4_food.py --prepare-only        # write the chat dataset, print counts
    .venv/bin/python -I gemma/train_gemma4_food.py                       # Mac: MLX 4-bit QLoRA (train.backend: mlx)
    python gemma/train_gemma4_food.py --set train.backend=peft           # Colab T4 / CUDA: PEFT QLoRA

Both backends train the same thing: LoRA (rank 16–32, alpha 32) on q/k/v/o/gate/up/down of the language model and
the vision→text projector, with the vision tower frozen. The loss covers only the assistant's JSON, never the
prompt. With `train.stage2_unfreeze_vocab` the surviving embedding / PLE rows also train (PEFT backend, after
pruning only: the unpruned tables are ~2.3B parameters).

Every example is the app's exact system text and prompt (from schema/, pinned by ContractTest), so what the model
learns is what the phone asks. Weak (identity-only) records are skipped: run distill_teacher.py first.
"""
from __future__ import annotations

import json
import random
import re
import subprocess
import sys
from pathlib import Path

import yaml

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from kz import config, records  # noqa: E402
from kz.taxonomy import Taxonomy  # noqa: E402
from kz import contract  # noqa: E402


# ---------------------------------------------------------------- dataset

def examples(full: dict, tax: Taxonomy) -> dict[str, list[dict]]:
    """split → [{"images": [abs path], "messages": chat turns}] for every record with grams."""
    t, base = full["train"], config.path(full["dataset"]["images"])
    out: dict[str, list[dict]] = {s: [] for s in records.SPLITS}
    skipped = 0
    for r in records.merged(*[config.path(p) for p in t["sets"]]):
        tgt = records.target(r, tax, r.meta.get("teacher_meal", ""))
        if tgt is None or contract.validate(tgt):
            skipped += 1
            continue
        img = Path(r.image) if Path(r.image).is_absolute() else base / r.image
        out[r.split].append({"images": [str(img)], "messages": contract.chat(tgt, r.plate_cm), "source": r.source})
    random.Random(t.get("seed", 17)).shuffle(out["train"])
    out["_skipped"] = skipped  # type: ignore[assignment]
    return out


def write_hf_dataset(ex: dict, dst: Path) -> Path:
    """A local dataset folder `datasets.load_dataset(dst)` can read: train/validation JSONL with images + messages."""
    dst.mkdir(parents=True, exist_ok=True)
    for split, name in (("train", "train"), ("val", "validation")):
        with open(dst / f"{name}.jsonl", "w") as f:
            for e in ex[split]:
                f.write(json.dumps({"images": e["images"], "messages": e["messages"]}, ensure_ascii=False) + "\n")
    return dst


# ---------------------------------------------------------------- MLX (Mac)

def _flags(module: str) -> set[str]:
    """Flags this mlx-vlm version actually accepts, read from --help, so we never pass one it doesn't know."""
    h = subprocess.run([sys.executable, "-m", module, "--help"], capture_output=True, text=True)
    if h.returncode != 0:
        raise SystemExit(f"{module} not available ({h.stderr.strip()[-300:]}). Install the gemma group: uv sync --group gemma")
    return set(re.findall(r"(--[a-z][a-z0-9-]*)", h.stdout))


def train_mlx(full: dict, ds: Path):
    t = full["train"]
    mlx_dir = config.path(t["mlx_dir"])
    if not (mlx_dir / "config.json").exists():
        conv = _flags("mlx_vlm.convert")
        cmd = [sys.executable, "-m", "mlx_vlm.convert", "--hf-path", str(config.path(t["base_dir"])) if config.path(t["base_dir"]).exists() else t["base_dir"],
               "--mlx-path", str(mlx_dir), "-q"]
        if "--q-bits" in conv:
            cmd += ["--q-bits", str(t.get("quant_bits", 4))]
        print("+", " ".join(cmd)); subprocess.run(cmd, check=True)
    have = _flags("mlx_vlm.lora")
    want = {
        "--model-path": str(mlx_dir), "--dataset": str(ds), "--output-path": str(config.path(t["out"]) / "adapters.safetensors"),
        "--lora-rank": t["lora_rank"], "--lora-alpha": t["lora_alpha"], "--lora-dropout": t.get("lora_dropout", 0.05),
        "--learning-rate": t["learning_rate"], "--batch-size": t["batch_size"], "--epochs": t["epochs"],
        "--gradient-accumulation-steps": t.get("grad_accum", 1), "--max-seq-length": t.get("max_seq_len", 1024),
        "--image-resize-shape": [t.get("image_size", 768)] * 2, "--seed": t.get("seed", 17),
    }
    cmd = [sys.executable, "-m", "mlx_vlm.lora"]
    for k, v in want.items():
        if k not in have:
            print(f"  (this mlx-vlm has no {k}; skipped)")
            continue
        cmd += [k, *map(str, v if isinstance(v, list) else [v])]
    if t.get("train_vision") and "--train-vision" in have:
        cmd.append("--train-vision")
    if "--apply-chat-template" in have:
        cmd.append("--apply-chat-template")
    # mlx-vlm's LoRA targets the language model's linear layers; the projector is covered when the version applies
    # LoRA to it, otherwise it stays at the base weights (the PEFT backend always trains it).
    config.path(t["out"]).mkdir(parents=True, exist_ok=True)
    print("+", " ".join(cmd)); subprocess.run(cmd, check=True)
    (config.path(t["out"]) / "kz_train.json").write_text(json.dumps({"backend": "mlx", "base_dir": t["base_dir"], "rank": t["lora_rank"], "alpha": t["lora_alpha"]}))


# ---------------------------------------------------------------- PEFT (Colab T4 / CUDA)

def lora_targets(model, t: dict) -> list[str]:
    """Full module names to wrap: the text decoder's projections and the vision→text projector; never the vision
    tower (unless train_vision) and never the audio tower."""
    import torch.nn as nn
    ends = tuple("." + m for m in t["target_modules"])
    names = []
    for n, m in model.named_modules():
        if not isinstance(m, nn.Linear) or "audio" in n:
            continue
        in_vision = re.search(r"vision_tower|vision_model", n) is not None
        projector = re.search(r"embed_vision|multi_modal_projector|mm_projector", n) is not None
        if projector and t.get("train_projector", True):
            names.append(n)
        elif n.endswith(ends) and (not in_vision or t.get("train_vision")):
            names.append(n)
    return names


def train_peft(full: dict, ex: dict):
    import torch
    from peft import LoraConfig, get_peft_model, prepare_model_for_kbit_training
    from PIL import Image
    from transformers import AutoModelForImageTextToText, AutoProcessor, BitsAndBytesConfig

    t = full["train"]
    src = str(config.path(t["base_dir"])) if config.path(t["base_dir"]).exists() else t["base_dir"]
    bf16 = torch.cuda.is_available() and torch.cuda.is_bf16_supported()
    dtype = torch.bfloat16 if bf16 else torch.float16           # a T4 has no bf16
    q = BitsAndBytesConfig(load_in_4bit=True, bnb_4bit_quant_type="nf4", bnb_4bit_use_double_quant=True, bnb_4bit_compute_dtype=dtype) \
        if t.get("quant_bits", 4) == 4 else None
    proc = AutoProcessor.from_pretrained(src)
    model = AutoModelForImageTextToText.from_pretrained(src, quantization_config=q, torch_dtype=dtype, device_map="auto")
    if q:
        model = prepare_model_for_kbit_training(model, use_gradient_checkpointing=True)
    save = ["embed_tokens", "embed_tokens_per_layer"] if t.get("stage2_unfreeze_vocab") else None
    if save and model.config.get_text_config().vocab_size > 100_000:
        print("warning: unfreezing an unpruned vocabulary trains ~2.3B extra parameters; prune first")
    peft_cfg = LoraConfig(r=t["lora_rank"], lora_alpha=t["lora_alpha"], lora_dropout=t.get("lora_dropout", 0.05),
                          target_modules=lora_targets(model, t), modules_to_save=save, task_type="CAUSAL_LM")
    model = get_peft_model(model, peft_cfg)
    model.print_trainable_parameters()

    size = t.get("image_size", 768)

    def encode(e: dict):
        img = Image.open(e["images"][0]).convert("RGB")
        img.thumbnail((size, size))
        msgs = [dict(m, content=[dict(c, image=img) if c["type"] == "image" else c for c in m["content"]]) for m in e["messages"]]
        full_ = proc.apply_chat_template(msgs, tokenize=True, return_dict=True, return_tensors="pt")
        prompt = proc.apply_chat_template(msgs[:-1], tokenize=True, return_dict=True, return_tensors="pt", add_generation_prompt=True)
        labels = full_["input_ids"].clone()
        labels[:, : prompt["input_ids"].shape[1]] = -100          # loss on the answer only
        full_["labels"] = labels
        return {k: v.to(model.device) for k, v in full_.items()}

    opt = torch.optim.AdamW([p for p in model.parameters() if p.requires_grad], lr=t["learning_rate"], weight_decay=0.0)
    steps = len(ex["train"]) * t["epochs"] // t.get("grad_accum", 1)
    sched = torch.optim.lr_scheduler.LambdaLR(opt, lambda s: min(1.0, (s + 1) / max(1, steps // 20)) * max(0.0, 1 - s / max(1, steps)))
    scaler = torch.amp.GradScaler(enabled=not bf16 and torch.cuda.is_available())
    model.train()
    out = config.path(t["out"]) / "peft"
    step = 0
    for epoch in range(t["epochs"]):
        for i, e in enumerate(ex["train"]):
            batch = encode(e)
            if batch["input_ids"].shape[1] > t.get("max_seq_len", 1024):
                continue
            with torch.autocast("cuda", dtype=dtype, enabled=torch.cuda.is_available()):
                loss = model(**batch).loss / t.get("grad_accum", 1)
            scaler.scale(loss).backward()
            if (i + 1) % t.get("grad_accum", 1) == 0:
                scaler.unscale_(opt)
                torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
                scaler.step(opt); scaler.update(); opt.zero_grad(); sched.step(); step += 1
                if step % 10 == 0:
                    print(f"epoch {epoch} step {step}/{steps} loss {loss.item() * t.get('grad_accum', 1):.4f}")
        model.eval()
        with torch.no_grad():
            vl = [model(**encode(e)).loss.item() for e in ex["val"][:200]]
        print(f"epoch {epoch}: val loss {sum(vl) / max(1, len(vl)):.4f}")
        model.train()
        model.save_pretrained(out)
    proc.save_pretrained(out)
    (config.path(t["out"]) / "kz_train.json").write_text(json.dumps({"backend": "peft", "base_dir": t["base_dir"], "rank": t["lora_rank"], "alpha": t["lora_alpha"]}))


def main():
    ap = config.parser(__doc__, "gemma_food.yaml")
    ap.add_argument("--prepare-only", action="store_true", help="write the chat dataset and stop")
    a = ap.parse_args()
    full = config.load(a.config, a.set)
    t = full["train"]
    ex = examples(full, Taxonomy())
    counts = {k: len(v) for k, v in ex.items() if not k.startswith("_")}
    print(f"examples {counts}  (skipped {ex['_skipped']} without grams: run distill_teacher.py for those)")
    if not ex["train"]:
        raise SystemExit("nothing to train on")
    ds = write_hf_dataset(ex, config.path(full["work"]) / "chat_ds")
    (ds / "config_used.yaml").write_text(yaml.safe_dump(full, sort_keys=False))   # overrides included
    print(f"dataset → {ds}")
    if a.prepare_only:
        return
    if t["backend"] == "mlx":
        train_mlx(full, ds)
    elif t["backend"] == "peft":
        train_peft(full, ex)
    else:
        raise SystemExit(f"unknown train.backend {t['backend']}")


if __name__ == "__main__":
    main()
