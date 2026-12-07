"""Collects the dish recognizer's photos (configs/dish.yaml), with attribution.

    .venv/bin/python -I dataset/fetch_dish_data.py commons          # Commons photos for each class's `commons:` phrases
    .venv/bin/python -I dataset/fetch_dish_data.py khana            # unpack the Khana zip(s) gdown fetched
    .venv/bin/python -I dataset/fetch_dish_data.py fpb              # crop FPB's boxes into per-class photos (keeps grams)
    .venv/bin/python -I dataset/fetch_dish_data.py fixes kasrazen-fixes-2026-12-07.zip   # the app's "Export for retraining"
    SUPABASE_URL=… SUPABASE_SERVICE_KEY=… .venv/bin/python -I dataset/fetch_dish_data.py shared   # opted-in beta plates

Downloads themselves:
- Khana (non-commercial research use): gdown --folder <Drive folder from khana.omkarprabhu.in> -O data/raw/dish/khana
- FPB (CC BY-NC 4.0):  hf download issai/Food_Portion_Benchmark --repo-type dataset --include "FPB_Dataset/RGB/train/*"
  "FPB_Dataset/RGB/val/*" --local-dir data/raw/dish/fpb
- IIIT-H Indian Thali ITD/WED: cvit.iiit.ac.in/images/datasets/food_nutrition/{ITD,WED}.tar.gz (host down 2026-12-06)

Every photo used ends up in data/raw/dish/SOURCES.csv with its source and licence.
"""
from __future__ import annotations

import argparse
import csv
import sys
import time
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
sys.path.insert(0, str(ROOT / "dataset"))

from kz.config import load  # noqa: E402
import fetch_router_photos as frp  # noqa: E402

RAW = ROOT / "data" / "raw" / "dish"


def commons(cfg) -> None:
    frp.CACHE = RAW / ".cache"
    frp.PAUSE = 1.0
    jobs, seen = [], set()
    for c in cfg["classes"]:
        for q in c.get("commons", []):
            for it in frp.commons(q, cfg["data"]["commons_per_query"]):
                if it["entity"] in seen:
                    continue
                seen.add(it["entity"])
                jobs.append(({**it, "source": "commons", "cls": c["key"], "term": q},
                             RAW / "commons" / c["key"] / (frp.slug(it["entity"]) + ".jpg")))
            print(f"  {c['key']}: '{q}' → {sum(1 for j in jobs if j[0]['cls'] == c['key'])} so far", flush=True)
            time.sleep(1.0)
    print(f"downloading {len(jobs)} Commons photos …", flush=True)
    with ThreadPoolExecutor(2) as ex:
        rows = [r for r in ex.map(lambda j: frp.save(*j), jobs) if r]
    write_sources("commons", [{"source": "commons", "cls": r["cls"], "file": r["file"], "licence": r["licence"],
                               "author": r["author"], "page": r["page"]} for r in rows])
    print(f"saved {len(rows)}")


def khana(cfg) -> None:
    """Unpacks whatever gdown left in data/raw/dish/khana (dataset.tar.gz, or zips) into khana/images/<label>/."""
    src = RAW / "khana"
    out = src / "images"
    for z in sorted(src.glob("*.zip")):
        print("unzipping", z.name, flush=True)
        with zipfile.ZipFile(z) as f:
            f.extractall(out)
    for t in sorted(src.glob("*.tar.gz")):
        if (out / f".unpacked_{t.name}").exists():
            continue
        print("unpacking", t.name, flush=True)
        import tarfile
        with tarfile.open(t) as f:
            f.extractall(out, filter="data")      # refuses absolute paths, links out of the folder, device files
        (out / f".unpacked_{t.name}").touch()
    labels = {l for c in cfg["classes"] for l in c.get("khana", [])}
    found = {}
    for d in out.rglob("*"):
        if d.is_dir() and d.name.replace("_", " ").lower() in labels:
            found[d.name.replace("_", " ").lower()] = sum(1 for f in d.glob("*") if not f.name.startswith("."))
    print("Khana folders:", len(found), "of", len(labels), "| missing:", sorted(labels - set(found)))
    print("photos:", sum(found.values()))


def fpb(cfg) -> None:
    """Crops each FPB box (with a margin) into fpb/crops/<fpb class>/, and writes fpb/boxes.csv with the grams."""
    from PIL import Image
    import yaml
    src = RAW / "fpb" / "FPB_Dataset" / "RGB"
    names = yaml.safe_load((src / "data.yaml").read_text())["names"]
    want = {n for c in cfg["classes"] for n in c.get("fpb", [])}
    rows = []
    for split in ("train", "val"):
        for lab in sorted((src / split / "labels").glob("*.txt")):
            img = src / split / "images" / (lab.stem + ".jpg")
            if not img.exists():
                continue
            lines = [l.split() for l in lab.read_text().splitlines() if l.strip()]
            boxes = [(names[int(p[0])], *map(float, p[1:6])) for p in lines if len(p) >= 6]
            if not any(b[0] in want for b in boxes):
                continue
            im = None
            for k, (n, x, y, w, h, g) in enumerate(boxes):
                rows.append({"split": split, "image": str(img.relative_to(RAW)), "cls": n, "x": x, "y": y, "w": w, "h": h, "grams": g})
                if n not in want:
                    continue
                dst = RAW / "fpb" / "crops" / n / f"{lab.stem}_{k}.jpg"
                if dst.exists():
                    continue
                im = im or Image.open(img).convert("RGB")
                W, H = im.size
                m = 0.08
                box = (max(0, (x - w / 2 - m * w) * W), max(0, (y - h / 2 - m * h) * H),
                       min(W, (x + w / 2 + m * w) * W), min(H, (y + h / 2 + m * h) * H))
                if box[2] - box[0] < 8 or box[3] - box[1] < 8:   # a few labels are degenerate boxes
                    continue
                dst.parent.mkdir(parents=True, exist_ok=True)
                c = im.crop(box)
                c.thumbnail((512, 512))
                c.save(dst, quality=90)
    with open(RAW / "fpb" / "boxes.csv", "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0]))
        w.writeheader()
        w.writerows(rows)
    from collections import Counter
    print("FPB crops per class:", dict(Counter(r["cls"] for r in rows if r["cls"] in want)))


def fixes(cfg, zips: list[str]) -> None:
    """
    Real home plates from the app's "Export for retraining" zip: each photo with its best label, what the user logged
    (else what Gemini said). Food rows are mapped to DishNet classes by their exact foods.db name; foods no class
    covers are listed (candidates for new classes). Writes data/raw/dish/fixes/<zip>/labels.jsonl.
    """
    import json
    from collections import Counter
    row_to_key = {c["food"]: c["key"] for c in cfg["classes"] if not c["food"].startswith("combo:")}
    for zpath in zips:
        z = Path(zpath)
        out = RAW / "fixes" / z.stem
        out.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(z) as f:
            for n in f.namelist():
                # Only the two JSON files and photos/<name>.jpg; never a path outside the folder.
                if n in ("readings.json", "corrections.json") or (n.startswith("photos/") and n.count("/") == 1 and n.endswith(".jpg") and ".." not in n):
                    f.extract(n, out)
        reads = json.loads((out / "readings.json").read_text()) if (out / "readings.json").exists() else []
        missing: Counter = Counter()
        n = 0
        with open(out / "labels.jsonl", "w") as w:
            for r in reads:
                label, src = (r.get("logged"), "logged") if r.get("logged") else (r.get("gemini"), "gemini")
                photo = r.get("photo")
                if not label or not photo or not (out / "photos" / photo).exists():
                    continue
                names = [part.rsplit("|", 1)[0].strip() for part in label.split(";") if part.strip()]
                keys = []
                for nm in names:
                    k = row_to_key.get(nm)
                    if k is None:
                        missing[nm] += 1
                    elif k not in keys:
                        keys.append(k)
                if keys:
                    w.write(json.dumps({"image": f"fixes/{z.stem}/photos/{photo}", "classes": keys, "label_from": src,
                                        "phone": r.get("phone"), "gemini": r.get("gemini")}) + "\n")
                    n += 1
        print(f"{z.name}: {n} labelled home plates of {len(reads)} readings → {out / 'labels.jsonl'}")
        if missing:
            print("  foods no class covers (consider adding):", missing.most_common(15))


def shared(cfg) -> None:
    """
    Plates that opted-in beta users shared (the app's "Share anonymously"), from the Supabase project: new rows since
    the last run, each photo downloaded, labelled like `fixes` (what was logged, else Gemini's reading). Appends to
    data/raw/dish/fixes/shared/labels.jsonl, so training picks them up with the other home plates.

    Needs SUPABASE_URL and SUPABASE_SERVICE_KEY in the environment: the service (secret) key reads the data and must
    never go into the app, a file in this repo, or a commit.
    """
    import json, os, urllib.parse, urllib.request
    from collections import Counter
    url, key = os.environ.get("SUPABASE_URL", "").rstrip("/"), os.environ.get("SUPABASE_SERVICE_KEY", "")
    if not url or not key:
        sys.exit("set SUPABASE_URL and SUPABASE_SERVICE_KEY (Supabase → Project Settings → API keys)")
    head = {"apikey": key, **({"Authorization": f"Bearer {key}"} if key.startswith("eyJ") else {})}

    def get(path: str) -> bytes:
        with urllib.request.urlopen(urllib.request.Request(f"{url}/{path}", headers=head), timeout=60) as r:
            return r.read()

    out = RAW / "fixes" / "shared"
    (out / "photos").mkdir(parents=True, exist_ok=True)
    state = out / "state.json"
    since = json.loads(state.read_text())["since"] if state.exists() else "1970-01-01T00:00:00Z"
    row_to_key = {c["food"]: c["key"] for c in cfg["classes"] if not c["food"].startswith("combo:")}
    missing: Counter = Counter()
    n = seen = 0
    with open(out / "labels.jsonl", "a") as w:
        while True:
            q = urllib.parse.urlencode({"select": "*", "order": "created_at.asc", "created_at": f"gt.{since}", "limit": "500"})
            rows = json.loads(get(f"rest/v1/plates?{q}"))
            if not rows:
                break
            for r in rows:
                seen += 1
                since = r["created_at"]
                label, src = (r.get("logged"), "logged") if r.get("logged") else (r.get("gemini"), "gemini")
                path = r.get("photo")
                if not label or not path or ".." in path:
                    continue
                keys = []
                for part in label:
                    nm = part.rsplit("|", 1)[0].strip()
                    k = row_to_key.get(nm)
                    if k is None:
                        missing[nm] += 1
                    elif k not in keys:
                        keys.append(k)
                if not keys:
                    continue
                name = path.replace("/", "_")
                dst = out / "photos" / name
                if not dst.exists():
                    try:
                        dst.write_bytes(get(f"storage/v1/object/plates/{urllib.parse.quote(path)}"))
                    except Exception as e:  # a photo the server lost: skip the plate
                        print("  photo missing:", path, e)
                        continue
                w.write(json.dumps({"image": f"fixes/shared/photos/{name}", "classes": keys, "label_from": src,
                                    "phone": ";".join(r.get("phone") or []), "gemini": ";".join(r.get("gemini") or []),
                                    "words": r.get("words"), "install": r.get("install"), "app": r.get("app")}) + "\n")
                n += 1
            state.write_text(json.dumps({"since": since}))
    print(f"shared: {n} labelled plates of {seen} new rows → {out / 'labels.jsonl'}")
    if missing:
        print("  foods no class covers (consider adding):", missing.most_common(15))


def write_sources(source: str, rows: list[dict]) -> None:
    f = RAW / "SOURCES.csv"
    old = []
    if f.exists():
        with open(f) as fh:
            old = [r for r in csv.DictReader(fh) if r["source"] != source]
    fields = ["source", "cls", "file", "licence", "author", "page"]
    with open(f, "w", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=fields)
        w.writeheader()
        for r in old + rows:
            w.writerow({k: r.get(k, "") for k in fields})


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("what", choices=["commons", "khana", "fpb", "fixes", "shared"])
    ap.add_argument("zips", nargs="*", help="for `fixes`: the app's export zip(s)")
    ap.add_argument("--config", default=str(ROOT / "configs" / "dish.yaml"))
    a = ap.parse_args()
    cfg = load(a.config)
    if a.what == "fixes":
        fixes(cfg, a.zips)
    elif a.what == "shared":
        shared(cfg)
    else:
        {"commons": commons, "khana": khana, "fpb": fpb}[a.what](cfg)


if __name__ == "__main__":
    main()
