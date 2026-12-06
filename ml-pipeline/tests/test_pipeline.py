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
sys.path[:0] = [str(ROOT), str(ROOT / "dataset")]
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

# ---------------------------------------------------------------- dataset → teacher → eval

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
