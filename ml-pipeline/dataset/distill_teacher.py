"""Teacher distillation: a large vision model labels the photos that have no weights, producing "silver" records
in exactly the app's JSON, aligned to the app's food database.

    # any OpenAI-compatible server (llama-server -m qwen2.5-vl…, vLLM, LM Studio, or a cloud API):
    TEACHER_API_KEY=… .venv/bin/python -I dataset/distill_teacher.py --set distill.http_url=… --set distill.http_model=…
    # on the Mac, through mlx-vlm:
    .venv/bin/python -I dataset/distill_teacher.py --set distill.backend=mlx

Every answer is checked before it's kept, and rejects are logged with a reason:
  * valid against the app's schema (contract.parse + contract.validate)
  * identity: for a class-labelled photo, one item must ground to the same food as the label
  * grams: each item within `grams_ratio` × the database's typical serving, the plate under `max_plate_grams`
For gold records (when `labels` includes gold) the measured grams and terms are kept and only prep, hidden fats and
display names are taken from the teacher.

Resumable: images already in the output or the reject log are skipped. Only the public dataset photos you point
it at are sent, and only to the URL you configure.
"""
from __future__ import annotations

import base64
import io
import json
import os
import sys
import time
import urllib.error
import urllib.request
from dataclasses import asdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from kz import config, contract, records  # noqa: E402
from kz.records import Item, Record  # noqa: E402
from kz.taxonomy import Taxonomy  # noqa: E402

UA = "Kasrazen-dbbuild/0.1 (offline food database builder)"


def jpeg(path: Path, max_side: int = 768) -> bytes:
    """The photo as the phone would send it: longest side 768, JPEG."""
    from PIL import Image
    im = Image.open(path).convert("RGB")
    im.thumbnail((max_side, max_side))
    buf = io.BytesIO()
    im.save(buf, "JPEG", quality=90)
    return buf.getvalue()


def teacher_prompt(rec: Record, tax: Taxonomy) -> str:
    """The student's exact prompt plus what we already know (the class label and its usual serving).
    The student never sees these extras; it has to learn them from the photo."""
    p = contract.prompt(rec.plate_cm)
    known = [i.term for i in rec.items]
    if known:
        p += "\n\nThis photo is labelled: " + ", ".join(known) + ". Use these names as canonical_search_term where they fit."
        hints = [f"{t}: {s[0]} ≈ {s[1]:.0f} g" for t in known if (s := tax.serving(t))]
        if hints:
            p += " Typical servings: " + "; ".join(hints) + ". Judge the actual amount from the photo."
    return p


class Http:
    def __init__(self, cfg: dict):
        self.url, self.model = cfg["http_url"], cfg.get("http_model", "teacher")
        self.key = os.environ.get(cfg.get("api_key_env") or "", "")
        self.max_tokens, self.temp = cfg.get("max_tokens", 700), cfg.get("temperature", 0.0)
        self.schema = cfg.get("json_schema", True)

    def __call__(self, image: Path, prompt: str) -> str:
        url = "data:image/jpeg;base64," + base64.b64encode(jpeg(image)).decode()
        body = {"model": self.model, "temperature": self.temp, "max_tokens": self.max_tokens, "messages": [
            {"role": "system", "content": contract.system()},
            {"role": "user", "content": [{"type": "image_url", "image_url": {"url": url}}, {"type": "text", "text": prompt}]}]}
        if self.schema:
            body["response_format"] = {"type": "json_schema", "json_schema": {"name": "food_vision", "schema": contract.schema(), "strict": True}}
        headers = {"Content-Type": "application/json", "User-Agent": UA}
        if self.key:
            headers["Authorization"] = f"Bearer {self.key}"
        for attempt in range(4):
            req = urllib.request.Request(self.url, data=json.dumps(body).encode(), headers=headers)
            try:
                with urllib.request.urlopen(req, timeout=180) as r:
                    return json.loads(r.read())["choices"][0]["message"]["content"] or ""
            except urllib.error.HTTPError as e:
                if e.code == 400 and self.schema:     # server without structured output: ask plainly, the parser copes
                    self.schema = False
                    body.pop("response_format", None)
                    continue
                if e.code in (429, 500, 502, 503) and attempt < 3:
                    time.sleep(2 ** attempt * 5)
                    continue
                raise
        return ""


class Mlx:
    def __init__(self, cfg: dict):
        from mlx_vlm import load
        from mlx_vlm.utils import load_config
        self.model, self.proc = load(cfg["mlx_model"])
        self.conf = load_config(cfg["mlx_model"])
        self.max_tokens, self.temp = cfg.get("max_tokens", 700), cfg.get("temperature", 0.0)

    def __call__(self, image: Path, prompt: str) -> str:
        from mlx_vlm import generate
        from mlx_vlm.prompt_utils import apply_chat_template
        text = apply_chat_template(self.proc, self.conf, contract.system() + "\n\n" + prompt, num_images=1)
        out = generate(self.model, self.proc, text, image=[str(image)], max_tokens=self.max_tokens, temperature=self.temp, verbose=False)
        return getattr(out, "text", out)


def check(rec: Record, ans: dict, tax: Taxonomy, cfg: dict) -> tuple[Record | None, str]:
    """Turns a parsed teacher answer into a record, or says why it was rejected."""
    lo, hi = cfg.get("grams_ratio", [0.25, 4.0])
    items = ans.get("items") or []
    if not items:
        return None, "no items"
    if sum(i["estimated_grams"] for i in items) > cfg.get("max_plate_grams", 2500):
        return None, "plate too heavy"
    snapped = [tax.snap(i["canonical_search_term"], i["prep_method"]) for i in items]
    ids = [s.id if s else None for s in snapped]

    if rec.label == "gold":
        # Keep measured grams and terms; borrow only what the source didn't record.
        out = []
        for it in rec.items:
            row = tax.snap(it.term, it.prep)
            j = next((k for k, x in enumerate(ids) if row and x == row.id), None)
            if j is None:
                words = set(tax.words(it.term))
                j = next((k for k, i in enumerate(items) if words & set(tax.words(i["canonical_search_term"]))), None)
            t = items[j] if j is not None else None
            out.append(Item(term=it.term, grams=it.grams, display=it.display or (t["display_name"] if t else ""),
                            prep=it.prep if it.prep != "other" or not t else t["prep_method"],
                            hidden_fat=it.hidden_fat or bool(t and t["likely_hidden_fats"])))
        return Record(**{**asdict(rec), "items": out, "meta": {**rec.meta, "enriched": True}}), "ok"

    for it in rec.items:   # weak: the label must survive
        want = tax.snap(it.term)
        words = set(tax.words(it.term))
        if not any((want and x == want.id) or words <= set(tax.words(i["canonical_search_term"])) for x, i in zip(ids, items)):
            return None, f"label '{it.term}' not among items"
    out = []
    for i, s in zip(items, snapped):
        g = float(i["estimated_grams"])
        sv = tax.serving(i["canonical_search_term"], i["prep_method"]) if s else None
        if sv and not (lo * sv[1] <= g <= hi * sv[1]):
            return None, f"{i['canonical_search_term']} {g:.0f} g vs serving {sv[1]:.0f} g"
        out.append(Item(term=i["canonical_search_term"].strip().lower(), grams=g, display=i["display_name"],
                        prep=i["prep_method"], hidden_fat=bool(i["likely_hidden_fats"])))
    meta = {**rec.meta, "teacher_meal": ans.get("meal_name", ""), "grounded": ids}
    return Record(**{**asdict(rec), "items": out, "label": "silver", "meta": meta}), "ok"


def done_images(*paths: Path) -> set[str]:
    seen = set()
    for p in paths:
        if p.exists():
            seen |= {json.loads(l)["image"] for l in open(p) if l.strip()}
    return seen


def main():
    ap = config.parser(__doc__, "gemma_food.yaml")
    a = ap.parse_args()
    full = config.load(a.config, a.set)
    cfg, base = full["distill"], config.path(full["dataset"]["images"])
    src, out = config.path(cfg["in"]), config.path(cfg["out"])
    rej = out.with_suffix(".rejects.jsonl")
    tax = Taxonomy()
    skip = done_images(out, rej)
    todo = [r for r in records.read(src) if r.label in cfg.get("labels", ["weak"]) and r.image not in skip]
    if cfg.get("limit"):
        todo = todo[: int(cfg["limit"])]
    print(f"{len(todo)} photos to label ({len(skip)} already done)")
    if not todo:
        return
    teacher = Mlx(cfg) if cfg["backend"] == "mlx" else Http(cfg)
    kept = bad = 0
    with open(out, "a") as fo, open(rej, "a") as fr:
        for n, rec in enumerate(todo, 1):
            img = Path(rec.image) if Path(rec.image).is_absolute() else base / rec.image
            try:
                raw = teacher(img, teacher_prompt(rec, tax))
            except Exception as e:  # one bad photo or a dropped connection shouldn't end a long run
                fr.write(json.dumps({"image": rec.image, "reason": f"error: {e}"[:300]}) + "\n")
                bad += 1
                continue
            ans = contract.parse(raw)
            errs = contract.validate(ans) if ans else ["unparseable"]
            new, why = (check(rec, ans, tax, cfg) if not errs else (None, "schema: " + "; ".join(errs)[:200]))
            if new is None:
                fr.write(json.dumps({"image": rec.image, "reason": why, "raw": raw[:2000]}, ensure_ascii=False) + "\n")
                bad += 1
            else:
                fo.write(json.dumps(asdict(new), ensure_ascii=False) + "\n")
                kept += 1
            if n % 25 == 0:
                fo.flush(); fr.flush()
                print(f"  {n}/{len(todo)}  kept {kept}  rejected {bad}")
    print(f"kept {kept}, rejected {bad} (reasons in {rej})")


if __name__ == "__main__":
    main()
