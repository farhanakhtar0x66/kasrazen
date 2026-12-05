"""Smoke tests for the food-model pipeline on tiny synthetic inputs: no model downloads, a few seconds in total.

    .venv/bin/python -I -m pytest -q tests
"""
import csv
import json
import subprocess
import sys
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

import pytest
import torch

ROOT = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(ROOT), str(ROOT / "gemma"), str(ROOT / "dataset")]
PY = [sys.executable, "-I"]
from kz import contract, metrics, records  # noqa: E402
from kz.records import Item, Record  # noqa: E402
from kz.taxonomy import Taxonomy  # noqa: E402

needs_db = pytest.mark.skipif(not (ROOT / "out" / "core.db").exists(), reason="build the food database first (db/build_db.py)")


@pytest.fixture(scope="module")
def tax():
    return Taxonomy()


def answer(*items):
    """A schema-valid model answer for (term, grams) pairs."""
    return {"meal_name": "Test", "items": [{
        "display_name": t.capitalize(), "canonical_search_term": t, "prep_method": "other", "estimated_grams": g,
        "likely_hidden_fats": False, "confidence": 0.8, "fallback_kcal_per_100g": 150,
        "fallback_macros_per_100g": {"protein_g": 5, "carbs_g": 20, "fat_g": 5}} for t, g in items]}


# ---------------------------------------------------------------- contract, taxonomy, records, metrics

def test_contract_parses_like_the_app():
    a = answer(("rajma", 150), ("rice", 200))
    assert contract.validate(a) == []
    assert contract.parse("Sure, here you go:\n```json\n" + json.dumps(a) + "\n```")["items"][1]["estimated_grams"] == 200
    assert contract.parse("no json here") is None
    assert contract.validate({"meal_name": "x"})                    # items missing
    assert "26" in contract.prompt(25.6) and "{plate_cm}" not in contract.prompt(25.6)
    turns = contract.chat(a, None)
    assert [t["role"] for t in turns] == ["system", "user", "assistant"] and turns[1]["content"][0] == {"type": "image"}
    # The model is trained on the app's line format, byte for byte (VisionTest checks the same string on the Kotlin side).
    plate = {"meal_name": "Rajma chawal", "items": [
        {"canonical_search_term": "rajma", "estimated_grams": 150, "prep_method": "curry", "fallback_kcal_per_100g": 144,
         "fallback_macros_per_100g": {"protein_g": 6, "carbs_g": 16.4, "fat_g": 5.8}},
        {"canonical_search_term": "rice", "estimated_grams": 200, "prep_method": "boiled", "fallback_kcal_per_100g": 130,
         "fallback_macros_per_100g": {"protein_g": 2.7, "carbs_g": 28, "fat_g": 0.3}}]}
    text = contract.render(plate)
    assert text == "rajma | 150 | curry | 144 | 6 | 16.4 | 5.8\nrice | 200 | boiled | 130 | 2.7 | 28 | 0.3\nmeal: Rajma chawal"
    assert turns[2]["content"][0]["text"] == contract.render(a)
    back = contract.parse(text)
    assert [(i["canonical_search_term"], i["estimated_grams"]) for i in back["items"]] == [("rajma", 150), ("rice", 200)]
    assert back["items"][0]["fallback_macros_per_100g"]["carbs_g"] == 16.4
    assert contract.parse("- dal | 200 g | curry\nmeal: none")["items"][0]["estimated_grams"] == 200


@needs_db
def test_snap_matches_the_app_on_the_benchmark_plate(tax):
    assert "rajma" in tax.snap("rajma").name.lower()
    assert not tax.snap("rice").is_combo                            # a plain staple never becomes a plate
    assert tax.snap("rajma chawal").name.lower().startswith("rajma chawal")
    assert tax.snap("dahi").kcal > 0
    total = sum(tax.kcal(t, g) for t, g in (("rajma", 150), ("rice", 200), ("dahi", 100)))
    assert 400 < total < 800
    assert tax.serving("dahi")[1] == 150


def test_splits_are_stable_and_leak_free(tmp_path):
    ents = [f"dish{i}" for i in range(4000)]
    s = [records.split_of(e) for e in ents]
    assert s == [records.split_of(e) for e in ents]
    assert 0.76 < s.count("train") / len(s) < 0.84 and s.count("calib") > 100
    recs = [Record(image=f"{i}.jpg", source="x", entity=f"e{i // 2}", items=[], split=records.split_of(f"e{i // 2}")) for i in range(200)]
    assert records.leaks(recs) == {}
    recs[0].split = "test" if recs[1].split != "test" else "train"
    assert list(records.leaks(recs)) == ["e0"]
    a, b = tmp_path / "a.jsonl", tmp_path / "b.jsonl"
    records.write(a, [Record("1.jpg", "s", "e1", [Item("idli", None)], label="weak"), Record("2.jpg", "s", "e2", [Item("dal", 150)])])
    records.write(b, [Record("1.jpg", "s", "e1", [Item("idli", 80)], label="silver")])
    m = records.merged(a, b, tmp_path / "missing.jsonl")
    assert [(r.image, r.label) for r in m] == [("1.jpg", "silver"), ("2.jpg", "gold")]


@needs_db
def test_metrics(tax):
    gold = [{"term": "rajma", "grams": 150}, {"term": "rice", "grams": 200}]
    pred = [{"term": "rice", "grams": 180}, {"term": "rajma", "grams": 170, "alts": []}]
    pairs = metrics.match_items(gold, pred, tax)
    assert metrics.top_k(pairs, 1) == 1.0 and metrics.gram_mae(pairs) == 20.0
    missed = metrics.match_items(gold, [{"term": "idli", "grams": 50}], tax)
    assert metrics.top_k(missed, 3) == 0.0
    assert metrics.mape([110, 90], [100, 100]) == pytest.approx(10.0)
    assert metrics.ece([[0.9, 0.1]] * 10, [0] * 9 + [1]) == pytest.approx(0.0)
    assert metrics.ece([[0.9, 0.1]] * 10, [1] * 10) == pytest.approx(0.9)


# ---------------------------------------------------------------- checkpoints: strip, prune, merge

def tiny_tokenizer(corpus: list[str]) -> dict:
    """A small Gemma-like BPE with byte fallback and the 256 <0xNN> tokens."""
    from tokenizers import Tokenizer, decoders, models, pre_tokenizers, trainers
    t = Tokenizer(models.BPE(byte_fallback=True))
    t.pre_tokenizer = pre_tokenizers.Metaspace()
    t.decoder = decoders.Sequence([decoders.ByteFallback(), decoders.Metaspace()])
    t.train_from_iterator(corpus, trainers.BpeTrainer(vocab_size=700, special_tokens=["<pad>", "<eos>", "<bos>", "<image_soft_token>"] + [f"<unused{i}>" for i in range(5)]))
    d = json.loads(t.to_str())
    for b in range(256):
        d["model"]["vocab"].setdefault(f"<0x{b:02X}>", len(d["model"]["vocab"]))
    return d


def tiny_checkpoint(dst: Path, vocab: int, audio: bool = True):
    from safetensors.torch import save_file
    torch.manual_seed(0)
    w = {"model.language_model.embed_tokens.weight": torch.randn(vocab, 8),
         "model.language_model.embed_tokens_per_layer.weight": torch.randn(vocab, 3 * 4),
         "model.language_model.layers.0.self_attn.q_proj.weight": torch.randn(8, 8),
         "model.language_model.layers.1.mlp.down_proj.weight": torch.randn(8, 8),
         "model.embed_vision.embedding_projection.weight": torch.randn(8, 6),
         "model.vision_tower.encoder.layers.0.attn.q_proj.weight": torch.randn(6, 6)}
    if audio:
        w |= {"model.audio_tower.conformer.0.ffw.weight": torch.randn(16, 16), "model.embed_audio.embedding_projection.weight": torch.randn(8, 16)}
    dst.mkdir(parents=True, exist_ok=True)
    save_file(w, str(dst / "model.safetensors"), metadata={"format": "pt"})
    (dst / "config.json").write_text(json.dumps({"model_type": "gemma4", "audio_config": {"x": 1} if audio else None, "image_token_id": 3,
                                                 "text_config": {"vocab_size": vocab, "vocab_size_per_layer_input": vocab, "pad_token_id": 0, "eos_token_id": 1, "bos_token_id": 2}}))
    return w


def test_strip_audio_drops_only_audio(tmp_path):
    import strip_audio
    import yaml
    from kz import ckpt
    tiny_checkpoint(tmp_path / "src", 50)
    cfg = yaml.safe_load((ROOT / "configs" / "gemma_food.yaml").read_text())["strip_audio"]
    st = strip_audio.strip(tmp_path / "src", tmp_path / "dst", cfg)
    left = ckpt.shards(tmp_path / "dst")
    assert st["dropped"] == 2 and not any("audio" in n for n in left) and len(left) == 6
    assert json.loads((tmp_path / "dst" / "config.json").read_text())["audio_config"] is None


@needs_db
def test_prune_vocab_end_to_end(tmp_path, tax):
    from kz import corpus
    from tokenizers import Tokenizer
    lines = corpus.build(tax, [ROOT / "configs" / "corpus_extra.txt"], samples=200)
    other = ["Quarterly revenue forecasts depend on semiconductor supply, logistics and geopolitical volatility."] * 30 + \
            ["Photosynthesis converts sunlight, water and carbon dioxide into glucose within chloroplast membranes."] * 30 + \
            ["Съешь же ещё этих мягких французских булок да выпей чаю", "Ξεσκεπάζω την ψυχοφθόρα βδελυγμία σου"] * 40
    tok = tiny_tokenizer(lines[::3] + other)               # some tokens the food domain never uses
    vocab = len(tok["model"]["vocab"])
    src = tmp_path / "src"
    w = tiny_checkpoint(src, vocab, audio=False)
    (src / "tokenizer.json").write_text(json.dumps(tok))
    p = subprocess.run(PY + [str(ROOT / "gemma" / "prune_vocab_ple.py"), "--src", str(src), "--dst", str(tmp_path / "dst"),
                             "--set", "prune_vocab.keep=5000", "--set", "prune_vocab.pad_to=16"], capture_output=True, text=True, cwd=ROOT)
    assert p.returncode == 0, p.stdout + p.stderr
    dst = tmp_path / "dst"
    rep = json.loads((dst / "prune_report.json").read_text())
    new_size = rep["vocab"][1]
    assert new_size < vocab and new_size % 16 == 0
    assert rep["in_domain_identical_encoding"] == 1.0      # every token the food corpus uses is kept
    conf = json.loads((dst / "config.json").read_text())["text_config"]
    assert conf["vocab_size"] == new_size == conf["vocab_size_per_layer_input"]
    from safetensors.torch import load_file
    nw = load_file(str(dst / "model.safetensors"))
    remap = {int(k): v for k, v in json.loads((dst / "vocab_remap.json").read_text())["old_to_new"].items()}
    emb_old, emb_new = w["model.language_model.embed_tokens.weight"], nw["model.language_model.embed_tokens.weight"]
    assert emb_new.shape == (new_size, 8) and nw["model.language_model.embed_tokens_per_layer.weight"].shape == (new_size, 12)
    assert all(torch.equal(emb_old[o], emb_new[n]) for o, n in list(remap.items())[:50])
    assert torch.equal(nw["model.language_model.layers.0.self_attn.q_proj.weight"], w["model.language_model.layers.0.self_attn.q_proj.weight"])
    old, new = Tokenizer.from_str(json.dumps(tok)), Tokenizer.from_file(str(dst / "tokenizer.json"))
    for s in ("rajma rice dahi", "paneer butter masala 150 g", '{"estimated_grams":200}'):
        assert [remap[i] for i in old.encode(s).ids] == new.encode(s).ids
    weird = "Quixotic jazz ✓"                               # out of domain: still encodes (bytes) and round-trips
    assert new.decode(new.encode(weird).ids).strip() == weird


def test_merge_peft_and_mlx_adapters(tmp_path):
    import export_litert
    from safetensors.torch import load_file, save_file
    w = tiny_checkpoint(tmp_path / "base", 40, audio=False)
    torch.manual_seed(1)
    A, B = torch.randn(4, 8), torch.randn(8, 4)              # rank 4, q_proj is 8×8
    Ap, Bp = torch.randn(4, 6), torch.randn(8, 4)            # projector 8×6
    peft = tmp_path / "peft_run" / "peft"
    peft.mkdir(parents=True)
    save_file({"base_model.model.model.language_model.layers.0.self_attn.q_proj.lora_A.weight": A,
               "base_model.model.model.language_model.layers.0.self_attn.q_proj.lora_B.weight": B,
               "base_model.model.model.embed_vision.embedding_projection.lora_A.weight": Ap,
               "base_model.model.model.embed_vision.embedding_projection.lora_B.weight": Bp}, str(peft / "adapter_model.safetensors"))
    (peft / "adapter_config.json").write_text(json.dumps({"r": 4, "lora_alpha": 8}))
    export_litert.merge(tmp_path / "base", tmp_path / "peft_run", tmp_path / "m1")
    m = load_file(str(tmp_path / "m1" / "model.safetensors"))
    q = "model.language_model.layers.0.self_attn.q_proj.weight"
    assert torch.allclose(m[q], w[q] + 2.0 * B @ A, atol=1e-5)
    pj = "model.embed_vision.embedding_projection.weight"
    assert torch.allclose(m[pj], w[pj] + 2.0 * Bp @ Ap, atol=1e-5)
    assert torch.equal(m["model.language_model.layers.1.mlp.down_proj.weight"], w["model.language_model.layers.1.mlp.down_proj.weight"])

    mlx = tmp_path / "mlx_run"
    mlx.mkdir()
    save_file({"language_model.model.layers.0.self_attn.q_proj.lora_a": A.T.contiguous(),
               "language_model.model.layers.0.self_attn.q_proj.lora_b": B.T.contiguous()}, str(mlx / "adapters.safetensors"))
    (mlx / "adapter_config.json").write_text(json.dumps({"rank": 4, "alpha": 8}))
    export_litert.merge(tmp_path / "base", mlx, tmp_path / "m2")
    assert torch.allclose(load_file(str(tmp_path / "m2" / "model.safetensors"))[q], w[q] + 2.0 * B @ A, atol=1e-5)

    save_file({"language_model.model.layers.9.self_attn.q_proj.lora_a": A.T.contiguous(),
               "language_model.model.layers.9.self_attn.q_proj.lora_b": B.T.contiguous()}, str(mlx / "adapters.safetensors"))
    with pytest.raises(SystemExit, match="found no weight"):
        export_litert.merge(tmp_path / "base", mlx, tmp_path / "m3")


# ---------------------------------------------------------------- dataset → teacher → chat set → eval

@needs_db
def test_dataset_teacher_training_set_and_eval(tmp_path):
    from PIL import Image
    S = tmp_path
    (S / "plates").mkdir(); (S / "bench").mkdir()
    for c in ("rajma", "idli"):
        (S / "cls" / c).mkdir(parents=True)
    rows, bench = [], []
    for i in range(30):
        Image.new("RGB", (64, 48), (i * 5, 80, 40)).save(S / "plates" / f"p{i}.jpg")
        rows += [dict(image=f"p{i}.jpg", entity=f"plate{i}", term="rajma", grams=150, plate_cm=""),
                 dict(image=f"p{i}.jpg", entity=f"plate{i}", term="rice", grams=200, plate_cm=26)]
    for i in range(3):
        Image.new("RGB", (64, 48), (90, 9, i * 9)).save(S / "bench" / f"b{i}.jpg")
        bench += [dict(image=f"b{i}.jpg", entity=f"b{i}", term=t, grams=g, plate_cm="") for t, g in (("rajma", 150), ("rice", 200), ("dahi", 100))]
    for name, rs in (("plates", rows), ("bench", bench)):
        with open(S / name / "portions.csv", "w", newline="") as f:
            w = csv.DictWriter(f, ["image", "entity", "term", "grams", "plate_cm"]); w.writeheader(); w.writerows(rs)
    for c in ("rajma", "idli"):
        for i in range(8):
            Image.new("RGB", (64, 48), (10, i * 20, 90)).save(S / "cls" / c / f"{i}.jpg")

    ans = answer(("rajma", 160))

    class Teacher(BaseHTTPRequestHandler):
        def do_POST(self):
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            assert body["messages"][1]["content"][0]["image_url"]["url"].startswith("data:image/jpeg;base64,")
            assert "labelled" in body["messages"][1]["content"][1]["text"]
            out = json.dumps({"choices": [{"message": {"content": json.dumps(ans)}}]}).encode()
            self.send_response(200); self.send_header("Content-Length", str(len(out))); self.end_headers(); self.wfile.write(out)

        def log_message(self, *a):
            pass

    srv = HTTPServer(("127.0.0.1", 0), Teacher)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    sources = [{"adapter": "portion_csv", "root": str(S / "plates" / "portions.csv"), "name": "plates"},
               {"adapter": "portion_csv", "root": str(S / "bench" / "portions.csv"), "name": "kz_bench", "force_split": "test"},
               {"adapter": "imagefolder", "root": str(S / "cls"), "name": "cls"}]
    common = ["--set", f"dataset.images={S}", "--set", f"dataset.jsonl={S}/records.jsonl", "--set", f"dataset.report={S}/report.json",
              "--set", f"train.sets=[{S}/records.jsonl, {S}/distilled.jsonl]", "--set", f"work={S}/work"]

    def run(script, *extra):
        p = subprocess.run(PY + [str(ROOT / script), *common, *extra], capture_output=True, text=True, cwd=ROOT)
        assert p.returncode == 0, p.stdout + p.stderr
        return p.stdout

    one = ["--set", "dataset.sources=" + json.dumps(sources[:1])]
    p = subprocess.run(PY + [str(ROOT / "dataset/build_dataset.py"), *common, *one], capture_output=True, text=True, cwd=ROOT)
    assert p.returncode != 0 and "need 2 sources" in p.stdout + p.stderr       # one dataset alone is refused

    run("dataset/build_dataset.py", "--set", "dataset.sources=" + json.dumps(sources))
    recs = list(records.read(S / "records.jsonl"))
    assert records.leaks(recs) == {}
    assert {r.split for r in recs if r.source == "kz_bench"} == {"test"}
    assert json.loads((S / "report.json").read_text())["grounding"]["rate"] == 1.0

    out = run("dataset/distill_teacher.py", "--set", f"distill.in={S}/records.jsonl", "--set", f"distill.out={S}/distilled.jsonl",
              "--set", f"distill.http_url=http://127.0.0.1:{srv.server_port}/v1/chat/completions")
    assert "kept 8, rejected 8" in out                                          # idli photos answered "rajma": rejected
    again = run("dataset/distill_teacher.py", "--set", f"distill.in={S}/records.jsonl", "--set", f"distill.out={S}/distilled.jsonl",
                "--set", f"distill.http_url=http://127.0.0.1:{srv.server_port}/v1/chat/completions")
    assert "0 photos to label" in again                                         # resumable

    out = run("gemma/train_gemma4_food.py", "--prepare-only")
    first = json.loads((S / "work" / "chat_ds" / "train.jsonl").read_text().splitlines()[0])
    assert contract.parse(first["messages"][2]["content"][0]["text"])["items"]

    tax = Taxonomy()
    with open(S / "preds.jsonl", "w") as f:
        for r in records.merged(S / "records.jsonl", S / "distilled.jsonl"):
            if r.split == "test" and all(i.grams for i in r.items):
                t = records.target(r, tax)
                t["items"][0]["estimated_grams"] += 30
                f.write(json.dumps({"image": r.image, "raw": json.dumps(t), "direct_kcal": 700}) + "\n")
    run("eval/eval_food.py", "--predictions", str(S / "preds.jsonl"), "--set", f"eval.report={S}/eval/report.md")
    res = json.loads((S / "eval" / "metrics_predictions.json").read_text())
    assert res["kz_bench"]["valid"] == 1.0 and res["kz_bench"]["top1"] == 1.0
    assert res["kz_bench"]["gram_mae"] == pytest.approx(10.0)
    assert res["kz_bench"]["kcal_mape_two_step"] < res["kz_bench"]["kcal_mape_direct"]
    assert "Benchmark plates (kz_bench)" in (S / "eval" / "report.md").read_text()


def test_prune_keeps_every_merge_path():
    """Gemma lists every split of a token as a merge ("db"+"d" and "d"+"bd" both make "dbd"). "bdbd" is encoded with
    "d b" then "db d", so pruning must keep "db" even though another merge for "dbd" comes later in the list."""
    from collections import Counter
    from tokenizers import Tokenizer
    from prune_vocab_ple import plan, rebuild_tokenizer
    vocab = {t: i for i, t in enumerate(["b", "d", "db", "bd", "dbd"])}
    tok = {"version": "1.0", "added_tokens": [], "normalizer": None, "pre_tokenizer": None, "post_processor": None, "decoder": None,
           "model": {"type": "BPE", "dropout": None, "unk_token": None, "continuing_subword_prefix": None,
                     "end_of_word_suffix": None, "fuse_unk": False, "byte_fallback": False, "ignore_merges": False,
                     "vocab": vocab, "merges": ["d b", "b d", "db d", "d bd"]}}
    old = Tokenizer.from_str(json.dumps(tok))
    assert old.encode("bdbd").tokens == ["b", "dbd"]
    order, _ = plan(tok, Counter(old.encode("bdbd").ids), keep_n=2, pad_to=1, config_ids=set())
    new_tok, remap = rebuild_tokenizer(tok, order, 0)
    assert [remap[i] for i in old.encode("bdbd").ids] == Tokenizer.from_str(json.dumps(new_tok)).encode("bdbd").ids
