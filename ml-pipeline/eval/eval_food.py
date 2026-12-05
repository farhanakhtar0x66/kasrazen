"""Scores the food model the way the app uses it: photo → JSON → database lookup → calories.

    # answers from any runner (the phone's debug dump, llama-server, a notebook): JSONL {"image", "raw"[, "direct_kcal"]}
    .venv/bin/python -I eval/eval_food.py --set eval.backends=[predictions] --predictions work/eval/preds.jsonl
    # a live OpenAI-compatible endpoint (llama-server with the GGUF + mmproj, or any bridge to the .litertlm)
    .venv/bin/python -I eval/eval_food.py --set eval.backends=[http] --direct
    # MLX on the Mac, base model or with the trained adapter
    .venv/bin/python -I eval/eval_food.py --set eval.backends=[mlx] --mlx-model work/gemma/mlx-q4 --adapter work/gemma/adapters

Per source dataset (and for the Indian benchmark plates, per plate):
  valid %      answers that parse and pass the app's schema
  top1 / top3  the gold food is the matched item's database row / among its first three candidates
  gram MAE     mean absolute grams error on matched items
  kcal MAPE    two-step (model grams × database kcal, falling back to the model's own per-100 g when nothing
               grounds, exactly like the app) vs the direct guess (the model asked for one calorie number), with --direct
The gold calories are the database's kcal for the weighed grams, so the comparison isolates the model.
"""
from __future__ import annotations

import json
import math
import re
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from kz import config, contract, metrics, records  # noqa: E402
from kz.records import Record  # noqa: E402
from kz.taxonomy import Taxonomy  # noqa: E402

DIRECT = "How many calories (kcal) are in everything shown in this photo, in total? Reply with one number only."


def gold_kcal(rec: Record, tax: Taxonomy) -> float | None:
    ks = [tax.kcal(i.term, i.grams, i.prep) for i in rec.items]
    return None if any(k is None for k in ks) else sum(ks)


def two_step_kcal(ans: dict, tax: Taxonomy) -> float:
    """What the phone would log: database row × grams, or the model's fallback per-100 g when nothing grounds."""
    total = 0.0
    for i in ans["items"]:
        k = tax.kcal(i["canonical_search_term"], i["estimated_grams"], i["prep_method"])
        total += k if k is not None else i["fallback_kcal_per_100g"] / 100.0 * i["estimated_grams"]
    return total


def number(raw: str) -> float | None:
    m = re.search(r"\d+(?:\.\d+)?", raw.replace(",", ""))
    return float(m.group()) if m else None


class Runner:
    """Gets (raw JSON answer, raw direct answer) for a record."""

    def __init__(self, kind: str, a, cfg: dict, base: Path):
        self.kind, self.base = kind, base
        if kind == "predictions":
            self.pred = {}
            for l in open(a.predictions):
                d = json.loads(l)
                self.pred[d["image"]] = d
        elif kind == "http":
            sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "dataset"))
            from distill_teacher import Http
            self.http = Http({"http_url": cfg["http_url"], "http_model": cfg.get("http_model", "student"), "api_key_env": cfg.get("api_key_env"),
                              "max_tokens": 400, "temperature": 0.0, "json_schema": cfg.get("json_schema", True)})
        elif kind == "mlx":
            from mlx_vlm import load
            from mlx_vlm.utils import load_config
            self.model, self.proc = load(a.mlx_model, adapter_path=a.adapter) if a.adapter else load(a.mlx_model)
            self.conf = load_config(a.mlx_model)
        else:
            raise SystemExit(f"unknown backend {kind}")

    def _img(self, rec: Record) -> Path:
        return Path(rec.image) if Path(rec.image).is_absolute() else self.base / rec.image

    def ask(self, rec: Record, prompt: str) -> str:
        if self.kind == "http":
            return self.http(self._img(rec), prompt)
        from mlx_vlm import generate
        from mlx_vlm.prompt_utils import apply_chat_template
        text = apply_chat_template(self.proc, self.conf, contract.system() + "\n\n" + prompt, num_images=1)
        out = generate(self.model, self.proc, text, image=[str(self._img(rec))], max_tokens=400, temperature=0.0, verbose=False)
        return getattr(out, "text", out)

    def __call__(self, rec: Record, direct: bool) -> tuple[str | None, str | None]:
        if self.kind == "predictions":
            d = self.pred.get(rec.image)
            if d is None:
                return None, None
            return d.get("raw"), (str(d["direct_kcal"]) if d.get("direct_kcal") is not None else None)
        raw = self.ask(rec, contract.prompt(rec.plate_cm))
        dr = None
        if direct:   # the baseline is asked without the JSON contract, as a plain question
            if self.kind == "http":
                saved, self.http.schema = self.http.schema, False
                dr = self.http(self._img(rec), DIRECT)
                self.http.schema = saved
            else:
                dr = self.ask(rec, DIRECT)
        return raw, dr


def evaluate(recs: list[Record], run, tax: Taxonomy, direct: bool) -> tuple[dict, list[dict]]:
    groups: dict[str, dict] = defaultdict(lambda: {"n": 0, "valid": 0, "pairs": [], "k2": [], "kd": [], "kg": [], "kgd": []})
    rows = []
    for rec in recs:
        raw, dr = run(rec, direct)
        if raw is None:
            continue
        g = groups[rec.source]
        g["n"] += 1
        ans = contract.parse(raw)
        ok = ans is not None and not contract.validate(ans)
        gk = gold_kcal(rec, tax)
        row = {"image": rec.image, "source": rec.source, "valid": ok, "gold": [(i.term, i.grams) for i in rec.items], "gold_kcal": gk}
        if ok:
            g["valid"] += 1
            pred = [{"term": i["canonical_search_term"], "grams": i["estimated_grams"], "prep": i["prep_method"]} for i in ans["items"]]
            gold = [{"term": i.term, "grams": i.grams, "prep": i.prep} for i in rec.items]
            g["pairs"] += metrics.match_items(gold, pred, tax)
            k2 = two_step_kcal(ans, tax)
            row.update(pred=[(p["term"], p["grams"]) for p in pred], kcal=round(k2))
            if gk:
                g["k2"].append(k2); g["kg"].append(gk)
        d = number(dr) if dr else None
        if d is not None and gk:
            g["kd"].append(d); g["kgd"].append(gk)
            row["direct_kcal"] = d
        rows.append(row)
    out = {}
    for src, g in sorted(groups.items()):
        p = g["pairs"]
        out[src] = {"n": g["n"], "valid": g["valid"] / g["n"] if g["n"] else math.nan,
                    "top1": metrics.top_k(p, 1), "top3": metrics.top_k(p, 3), "gram_mae": metrics.gram_mae(p),
                    "kcal_mape_two_step": metrics.mape(g["k2"], g["kg"]), "kcal_mape_direct": metrics.mape(g["kd"], g["kgd"])}
    return out, rows


def report(res: dict, rows: list[dict], bench: str) -> str:
    f = lambda v, pct=False: "—" if v is None or (isinstance(v, float) and math.isnan(v)) else (f"{v:.1%}" if pct else f"{v:.1f}")
    lines = ["# Food model evaluation", "", "| source | n | valid | top-1 | top-3 | gram MAE | kcal MAPE two-step | kcal MAPE direct |", "|---|---|---|---|---|---|---|---|"]
    for s, r in res.items():
        lines.append(f"| {s} | {r['n']} | {f(r['valid'], 1)} | {f(r['top1'], 1)} | {f(r['top3'], 1)} | {f(r['gram_mae'])} g | "
                     f"{f(r['kcal_mape_two_step'])}% | {f(r['kcal_mape_direct'])}% |")
    b = [r for r in rows if r["source"] == bench]
    if b:
        lines += ["", f"## Benchmark plates ({bench})", "", "| photo | weighed | model said | kcal (weighed → logged) |", "|---|---|---|---|"]
        for r in b:
            gold = ", ".join(f"{t} {g:.0f} g" for t, g in r["gold"])
            pred = ", ".join(f"{t} {g:.0f} g" for t, g in r.get("pred", [])) or "invalid answer"
            lines.append(f"| {Path(r['image']).name} | {gold} | {pred} | {f(r['gold_kcal'])} → {r.get('kcal', '—')} |")
    return "\n".join(lines) + "\n"


def main():
    ap = config.parser(__doc__, "gemma_food.yaml")
    ap.add_argument("--predictions", help="JSONL of {image, raw[, direct_kcal]} for the predictions backend")
    ap.add_argument("--mlx-model")
    ap.add_argument("--adapter")
    ap.add_argument("--direct", action="store_true", help="also ask for one calorie number (the direct-guess baseline)")
    ap.add_argument("--bench", default="kz_bench", help="source whose plates get a per-plate table")
    a = ap.parse_args()
    full = config.load(a.config, a.set)
    cfg = full["eval"]
    base = config.path(full["dataset"]["images"])
    tax = Taxonomy()
    recs = [r for r in records.merged(*[config.path(p) for p in full["train"]["sets"]])
            if r.split in cfg["splits"] and all(i.grams is not None for i in r.items)]
    # Gold and silver are reported apart: silver grams are the teacher's guesses, not measurements.
    for r in recs:
        if r.label == "silver":
            r.source += " (silver)"
    out_dir = config.path(cfg["report"]).parent
    out_dir.mkdir(parents=True, exist_ok=True)
    md = []
    for kind in cfg["backends"]:
        res, rows = evaluate(recs, Runner(kind, a, cfg, base), tax, a.direct)
        for s, r in res.items():
            print(metrics.summary(f"{kind}:{s}", {k: v for k, v in r.items() if k != "n"}))
        md.append(f"<!-- backend: {kind} -->\n" + report(res, rows, a.bench))
        (out_dir / f"rows_{kind}.jsonl").write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows))
        (out_dir / f"metrics_{kind}.json").write_text(json.dumps({s: {k: (None if isinstance(v, float) and math.isnan(v) else v) for k, v in r.items()} for s, r in res.items()}, indent=1))
    config.path(cfg["report"]).write_text("\n".join(md))
    print(f"report → {config.path(cfg['report'])}")


if __name__ == "__main__":
    main()
