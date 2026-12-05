"""The food database as the model's vocabulary of answers. `Taxonomy.snap` is a port of the app's FoodDb.ground,
so a training label snaps to the same row the phone would pick; keep the two in step."""
from __future__ import annotations

import re
import sqlite3
from dataclasses import dataclass
from pathlib import Path

from . import ROOT

_WORD = re.compile(r"[a-z0-9]+")
FILLER = {"with", "and", "of", "plate", "thali"}
DEFAULT_DB = ROOT / "out" / "core.db"


@dataclass(frozen=True)
class Row:
    id: int                 # food id, or negative for a combo (plate)
    name: str
    kcal: float             # per 100 g (for a combo: weighted over its parts)
    protein: float
    carbs: float
    fat: float
    is_combo: bool = False


class Taxonomy:
    def __init__(self, db: Path | str = DEFAULT_DB):
        self.c = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
        self.syn = dict(self.c.execute("SELECT word, canon FROM synonym"))

    # ---- text, exactly as fuel.Text ----
    def words(self, s: str) -> list[str]:
        return [self.syn.get(w, w) for w in _WORD.findall(s.lower())]

    def fold(self, s: str) -> str:
        return " ".join(self.words(s))

    # ---- search, exactly as FoodDb.hits + Search.score ----
    def _hits(self, match: str, limit: int):
        out = []
        for rid, bm25, terms in self.c.execute(
                "SELECT rowid, bm25(food_fts), terms FROM food_fts WHERE food_fts MATCH ? ORDER BY bm25(food_fts) LIMIT ?", (match, limit)):
            if rid < 0:
                out.append((rid, bm25, terms, 100.0, 2, None))
            else:
                r = self.c.execute("SELECT rank, quality, prep FROM food WHERE id = ?", (rid,)).fetchone()
                if r:
                    out.append((rid, bm25, terms, r[0], r[1], r[2]))
        return out

    @staticmethod
    def _score(h, want):
        rid, bm25, _, rank, quality, prep = h
        s = bm25 - rank / 20.0 - quality * 0.3
        if rid < 0:
            s -= 2.0
        if want is not None and prep == want:
            s -= 1.5
        return s

    def combo_name(self, cid: int) -> str | None:
        r = self.c.execute("SELECT name FROM combo WHERE id = ?", (cid,)).fetchone()
        return r[0] if r else None

    def snap(self, term: str, prep: str | None = None) -> Row | None:
        """The database row a model term grounds to, or None (the app would fall back to the model's numbers)."""
        want = prep if prep and prep != "other" else None
        tw = set(self.words(term))
        words = list(dict.fromkeys(w for w in self.words(term) if len(w) > 1))
        if not words:
            return None

        def fits(h):
            if h[0] >= 0:
                return True
            n = self.combo_name(-h[0])
            return n is not None and all(w in tw for w in self.words(n) if w not in FILLER)

        exact = [h for h in self._hits(" ".join(f'"{w}"' for w in words), 40) if fits(h)]
        best = min(exact, key=lambda h: self._score(h, want), default=None)
        if best is None and len(words) > 1:
            need = (len(words) * 2 + 2) // 3
            seen, pool = set(), []
            for w in words:
                for h in self._hits(f'"{w}"', 30):
                    if h[0] not in seen and fits(h):
                        seen.add(h[0]); pool.append(h)
            pool.sort(key=lambda h: self._score(h, want))
            best = next((h for h in pool if sum(w in set(h[2].split()) for w in words) >= need), None)
        return None if best is None else self.row(best[0])

    def row(self, rid: int) -> Row | None:
        if rid < 0:
            name = self.combo_name(-rid)
            parts = self.c.execute(
                "SELECT ci.grams, f.kcal, f.protein, f.carbs, f.fat FROM combo_item ci JOIN food f ON f.id = ci.food WHERE ci.combo = ?", (-rid,)).fetchall()
            g = sum(p[0] for p in parts)
            if not name or g <= 0:
                return None
            per = [sum(p[0] * p[i] for p in parts) / g for i in range(1, 5)]
            return Row(rid, name, *per, is_combo=True)
        r = self.c.execute("SELECT id, name, kcal, protein, carbs, fat FROM food WHERE id = ?", (rid,)).fetchone()
        return Row(*r) if r else None

    def combo_parts(self, cid: int) -> list[tuple[Row, float]]:
        return [(self.row(fid), g) for fid, g in self.c.execute("SELECT food, grams FROM combo_item WHERE combo = ? ORDER BY rowid", (cid,))]

    # ---- vocabulary for prompts and tokenizer pruning ----
    def names(self, packs: tuple[str, ...] = ()) -> list[str]:
        q = "SELECT name FROM food" + (f" WHERE pack IN ({','.join('?' * len(packs))})" if packs else "")
        return [r[0] for r in self.c.execute(q, packs)] + [r[0] for r in self.c.execute("SELECT name FROM combo")]

    def aliases(self) -> list[str]:
        return [r[0] for r in self.c.execute("SELECT terms FROM food_fts")]

    def serving(self, term: str, prep: str | None = None) -> tuple[str, float] | None:
        """The typical serving of what a term grounds to: the row's main portion, or a plate's total weight."""
        r = self.snap(term, prep)
        if r is None:
            return None
        if r.is_combo:
            g = sum(g for _, g in self.combo_parts(-r.id))
            return ("1 plate", g) if g > 0 else None
        p = self.c.execute("SELECT label, grams FROM portion WHERE food = ? ORDER BY main DESC, grams LIMIT 1", (r.id,)).fetchone()
        return (p[0], p[1]) if p else None

    def kcal(self, term: str, grams: float, prep: str | None = None) -> float | None:
        """Two-step calories: database row × grams (None when nothing grounds)."""
        r = self.snap(term, prep)
        return None if r is None else r.kcal / 100.0 * grams
