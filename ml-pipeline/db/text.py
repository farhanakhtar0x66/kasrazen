"""Search text normalisation. The app's fuel.Text must do exactly the same (see FoldTest in :fuel)."""
import re

_WORD = re.compile(r"[a-z0-9]+")


def fold(s: str, syn: dict) -> str:
    words = _WORD.findall(s.lower())
    return " ".join(syn.get(w, w) for w in words)
