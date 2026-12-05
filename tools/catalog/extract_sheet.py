"""Extract the r/bodyweightfitness progression chart (sheet "Version 5.4") into draft_sheet.json.

Usage: python3 -I tools/catalog/extract_sheet.py <xlsx> <out.json>
Stdlib only: the xlsx is read as a zip of XML parts.
"""
import json
import re
import sys
import zipfile
import xml.etree.ElementTree as ET
from urllib.parse import urlparse, parse_qs

M = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
R = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"
NOISE = {"|", "―", "•", "=", ""}
# Row bands split by separator rows 27 / 40 / 47 (row 47 also holds two advanced moves).
TIERS = [(8, 26, "BEGINNER"), (28, 39, "INTERMEDIATE"), (41, 47, "ADVANCED"), (48, 51, "ELITE")]
# Category headers in row 5 (start column).
CATEGORIES = [("F", "HORIZONTAL_PULL"), ("V", "VERTICAL_PULL"), ("AM", "VERTICAL_PUSH"), ("BC", "HORIZONTAL_PUSH"), ("CF", "CORE"), ("CY", "LEGS")]


def col_num(letters):
    n = 0
    for ch in letters:
        n = n * 26 + ord(ch) - 64
    return n


def split_ref(ref):
    m = re.match(r"([A-Z]+)(\d+)", ref)
    return m.group(1), int(m.group(2))


def youtube(url):
    if not url:
        return None
    u = urlparse(url)
    vid = None
    if "youtu.be" in u.netloc:
        vid = u.path.strip("/")
    elif "youtube.com" in u.netloc:
        vid = (parse_qs(u.query).get("v") or [None])[0]
    if not vid:
        return None
    t = (parse_qs(u.query).get("t") or ["0"])[0]
    m = re.match(r"(?:(\d+)m)?(\d+)s?$", t)
    start = (int(m.group(1) or 0) * 60 + int(m.group(2))) if m else 0
    return {"youtubeId": vid, "startSec": start}


def main(xlsx, out):
    z = zipfile.ZipFile(xlsx)
    ss = ET.fromstring(z.read("xl/sharedStrings.xml"))
    strings = ["".join(t.text or "" for t in si.iter(M + "t")) for si in ss.findall(M + "si")]
    st = ET.fromstring(z.read("xl/styles.xml"))
    fills = []
    for f in st.find(M + "fills"):
        pf = f.find(M + "patternFill")
        fg = pf.find(M + "fgColor") if pf is not None else None
        fills.append(fg.get("rgb") if fg is not None else None)
    fonts = [f.find(M + "b") is not None for f in st.find(M + "fonts")]
    xfs = list(st.find(M + "cellXfs"))

    sh = ET.fromstring(z.read("xl/worksheets/sheet1.xml"))
    rels = ET.fromstring(z.read("xl/worksheets/_rels/sheet1.xml.rels"))
    relmap = {r.get("Id"): r.get("Target") for r in rels}
    links = {h.get("ref"): relmap.get(h.get(R + "id")) for h in sh.find(M + "hyperlinks")}

    cells = []
    for row in sh.find(M + "sheetData"):
        r = int(row.get("r"))
        if r < 8 or r > 51:
            continue
        for c in row:
            v = c.find(M + "v")
            if v is None:
                continue
            text = (strings[int(v.text)] if c.get("t") == "s" else v.text).strip()
            if text in NOISE:
                continue
            ref = c.get("r")
            col, _ = split_ref(ref)
            xf = xfs[int(c.get("s", "0"))]
            tier = next((t for a, b, t in TIERS if a <= r <= b), None)
            cat = None
            for start, name in CATEGORIES:
                if col_num(col) >= col_num(start) - 3:
                    cat = name
            url = links.get(ref)
            cells.append({
                "name": text, "cell": ref, "row": r, "col": col_num(col), "category": cat, "tier": tier,
                "milestone": fonts[int(xf.get("fontId"))],
                "ironCrossPrereq": fills[int(xf.get("fillId"))] == "FFFFFF00",
                "url": url, "video": youtube(url),
            })
    cells = [c for c in cells if c["tier"] and not c["name"].lower().startswith(("for some", "straddle is", "than one", "front & back", "progressions below"))]
    json.dump(cells, open(out, "w"), indent=1, ensure_ascii=False)
    print(f"{len(cells)} exercises, {sum(1 for c in cells if c['video'])} with YouTube video, {sum(c['milestone'] for c in cells)} milestones")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
