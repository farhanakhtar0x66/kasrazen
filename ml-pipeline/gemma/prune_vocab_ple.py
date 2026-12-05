"""Shrinks Gemma 4 E2B's 262k-token vocabulary to the food domain and slices every vocab-indexed table with it:
the token embedding, the LM head (if untied) and the per-layer embedding (PLE) tables. Those tables are ~2.8B of
E2B's ~5.1B parameters, so keeping ~32k rows removes most of them. Decoder layers are never dropped: that would break
the 4:1 local/global attention pattern and the shared-KV layer indices.

    .venv/bin/python -I gemma/prune_vocab_ple.py --src work/gemma/noaudio --inspect
    .venv/bin/python -I gemma/prune_vocab_ple.py --src work/gemma/noaudio --dst work/gemma/pruned

How tokens are chosen: every special/control token and all 256 byte-fallback tokens; the top `keep` tokens by
frequency over the food corpus (database names and aliases, Hinglish synonyms, the app's prompts and JSON answers);
then the BPE merge parents of everything kept, so in-domain text still encodes to the same sequence. Text outside the
domain still encodes, just into more (byte-level) pieces. Token ids are renumbered in old order and every id the
configs mention (bos/eos/pad/image/…) is remapped. A report and old→new id map are written next to the weights.
If the exporter rejects the pruned tokenizer, set prune_vocab.enabled=false and keep the full vocabulary.
"""
from __future__ import annotations

import json
import re
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from kz import ckpt, config, corpus  # noqa: E402
from kz.taxonomy import Taxonomy  # noqa: E402

BYTE = re.compile(r"<0x[0-9A-Fa-f]{2}>")
UNUSED = re.compile(r"<unused\d+>")
ID_KEY = re.compile(r"(^|_)(token_id|token_ids|token_index|id)s?$")
TEXT_CONFIGS = ["config.json", "generation_config.json", "tokenizer_config.json", "special_tokens_map.json",
                "processor_config.json", "preprocessor_config.json"]


# ---------------------------------------------------------------- choosing tokens

def merges_of(model: dict) -> list[tuple[str, str]]:
    out = []
    for m in model.get("merges", []):
        a, b = (m.split(" ", 1) if isinstance(m, str) else m)
        out.append((a, b))
    return out


def plan(tok: dict, counts: Counter, keep_n: int, pad_to: int, config_ids: set[int]) -> tuple[list[int], dict]:
    model = tok["model"]
    if model.get("type") != "BPE":
        raise SystemExit(f"tokenizer model is {model.get('type')}, this script handles BPE (Gemma's tokenizer.json)")
    vocab: dict[str, int] = model["vocab"]
    id2tok = {i: t for t, i in vocab.items()}
    added = {a["id"]: a["content"] for a in tok.get("added_tokens", [])}
    keep: set[int] = {i for i, c in added.items() if not UNUSED.fullmatch(c)}
    keep |= {i for t, i in vocab.items() if BYTE.fullmatch(t)}
    keep |= {i for i in config_ids if i in id2tok or i in added}
    why = {"special+bytes+config": len(keep)}
    for i, _ in counts.most_common():
        if len(keep) >= keep_n + why["special+bytes+config"]:
            break
        keep.add(i)
    why["frequent"] = len(keep) - why["special+bytes+config"]
    # BPE closure: a kept token must be buildable from kept parents. One token can come from several merges
    # (Gemma has "▁cott"+"age" and others for "▁cottage"), and which one fires depends on the word, so the
    # parents of every merge that makes a kept token are kept. The pruned merge list is then a subset that
    # still contains every merge the old tokenizer applied, in the same order, so the same merges win.
    parents: dict[str, list[str]] = {}
    for a, b in merges_of(model):
        parents.setdefault(a + b, []).extend((a, b))
    stack = [id2tok[i] for i in keep if i in id2tok]
    before = len(keep)
    while stack:
        t = stack.pop()
        if t in parents:
            for p in parents[t]:
                pid = vocab.get(p)
                if pid is not None and pid not in keep:
                    keep.add(pid)
                    stack.append(p)
    why["merge_parents"] = len(keep) - before
    order = sorted(keep)
    why["kept"] = len(order)
    why["pad"] = (-len(order)) % pad_to
    return order, why


# ---------------------------------------------------------------- rewriting the tokenizer and configs

def rebuild_tokenizer(tok: dict, order: list[int], pads: int) -> tuple[dict, dict[int, int]]:
    remap = {old: new for new, old in enumerate(order)}
    model = tok["model"]
    kept_tokens = {t for t, i in model["vocab"].items() if i in remap}
    vocab = {t: remap[i] for t, i in model["vocab"].items() if i in remap}
    n = len(order)
    for k in range(pads):
        vocab[f"<kz_pad_{k}>"] = n + k
    as_str = all(isinstance(m, str) for m in model.get("merges", []))
    merges = [(a, b) for a, b in merges_of(model) if a in kept_tokens and b in kept_tokens and a + b in kept_tokens]
    model = dict(model, vocab=vocab, merges=[f"{a} {b}" for a, b in merges] if as_str else [[a, b] for a, b in merges])
    added = [dict(a, id=remap[a["id"]]) for a in tok.get("added_tokens", []) if a["id"] in remap]
    out = dict(tok, model=model, added_tokens=added)
    out["post_processor"] = remap_ids(tok.get("post_processor"), remap, in_ids_lists=True)
    return out, remap


def remap_ids(node, remap: dict[int, int], key: str = "", in_ids_lists: bool = False):
    """Rewrites token ids inside config-like JSON: values of *_token_id(s) keys, `ids` lists in post-processors,
    and the id keys of added_tokens_decoder."""
    if isinstance(node, dict):
        out = {}
        for k, v in node.items():
            if k == "added_tokens_decoder" and isinstance(v, dict):
                out[k] = {str(remap[int(i)]): t for i, t in v.items() if int(i) in remap}
            else:
                out[k] = remap_ids(v, remap, k, in_ids_lists)
        return out
    if isinstance(node, list):
        if (in_ids_lists and key == "ids") or ID_KEY.search(key):
            return [remap_one(x, remap, key) if isinstance(x, int) else remap_ids(x, remap, key, in_ids_lists) for x in node]
        return [remap_ids(x, remap, key, in_ids_lists) for x in node]
    if isinstance(node, int) and not isinstance(node, bool) and ID_KEY.search(key) and key not in ("vocab_size",):
        return remap_one(node, remap, key)
    return node


def remap_one(i: int, remap: dict[int, int], key: str) -> int:
    if i < 0:
        return i
    if i not in remap:
        raise SystemExit(f"config key {key!r} refers to token {i}, which wasn't kept")
    return remap[i]


def config_token_ids(src: Path) -> set[int]:
    ids: set[int] = set()

    def walk(node, key=""):
        if isinstance(node, dict):
            for k, v in node.items():
                if k == "added_tokens_decoder" and isinstance(v, dict):
                    ids.update(int(i) for i in v)
                else:
                    walk(v, k)
        elif isinstance(node, list):
            for x in node:
                walk(x, key)
        elif isinstance(node, int) and not isinstance(node, bool) and ID_KEY.search(key) and node >= 0:
            ids.add(node)

    for name in TEXT_CONFIGS:
        walk(ckpt.load_json(src / name))
    return ids


def set_vocab_sizes(conf: dict, old: int, new: int) -> dict:
    def walk(node):
        if isinstance(node, dict):
            return {k: (new if k in ("vocab_size", "vocab_size_per_layer_input") and v == old else walk(v)) for k, v in node.items()}
        if isinstance(node, list):
            return [walk(x) for x in node]
        return node
    return walk(conf)


def prune_sentencepiece(src: Path, dst: Path, order: list[int], pads: int, old_vocab: int) -> str:
    sp = src / "tokenizer.model"
    if not sp.exists():
        return "no tokenizer.model"
    try:
        from sentencepiece import sentencepiece_model_pb2 as pb
    except ImportError:
        (dst / "tokenizer.model").unlink(missing_ok=True)
        return "sentencepiece not installed: removed tokenizer.model (tokenizer.json is authoritative)"
    m = pb.ModelProto()
    m.ParseFromString(sp.read_bytes())
    if len(m.pieces) != old_vocab:
        (dst / "tokenizer.model").unlink(missing_ok=True)
        return f"tokenizer.model has {len(m.pieces)} pieces vs {old_vocab}: removed it (tokenizer.json is authoritative)"
    keep = [m.pieces[i] for i in order]
    del m.pieces[:]
    m.pieces.extend(keep)
    for k in range(pads):
        p = m.pieces.add()
        p.piece, p.score, p.type = f"<kz_pad_{k}>", 0.0, pb.ModelProto.SentencePiece.USER_DEFINED
    (dst / "tokenizer.model").write_bytes(m.SerializeToString())
    return f"tokenizer.model pruned to {len(m.pieces)} pieces"


# ---------------------------------------------------------------- weights

def vocab_tensors(src: Path, patterns: list[str], ignore: list[str], vocab: int) -> list[str]:
    rx, ign = [re.compile(p) for p in patterns], [re.compile(p) for p in ignore]
    rows = ckpt.inspect(src)
    named = [n for n, s, _ in rows if any(r.search(n) for r in rx)]
    for n, s, _ in rows:
        if n in named:
            if s[0] != vocab:
                raise SystemExit(f"{n} matches vocab_tensors but its first dim is {s[0]}, not {vocab}")
        elif s and s[0] == vocab and not any(r.search(n) for r in ign):
            raise SystemExit(f"{n} {list(s)} is vocab-shaped but not listed; add it to vocab_tensors or ignore_vocab_shaped")
    if not named:
        raise SystemExit("no tensor matched vocab_tensors; run with --inspect and fix the patterns")
    return named


def chat_lines(src: Path) -> list[str]:
    """The prompt exactly as the chat template wraps it (turn markers, role words such as "user" and "model"),
    with and without an answer. Every request passes through this, so it must encode exactly as before."""
    from kz import contract
    if not (src / "chat_template.jinja").exists() and "chat_template" not in ckpt.load_json(src / "tokenizer_config.json"):
        return []
    from transformers import AutoTokenizer
    tok = AutoTokenizer.from_pretrained(str(src))
    answer = {"meal_name": "rajma with rice", "items": []}
    out = []
    for turns, gen in ((contract.chat(None), True), (contract.chat(answer), False), (contract.chat(None, 26.0), True)):
        out.append(tok.apply_chat_template(turns, tokenize=False, add_generation_prompt=gen))
    # An untuned model wraps JSON in a Markdown fence; keep those tokens so the base-model baseline isn't crippled.
    item = {"display_name": "Rajma", "canonical_search_term": "rajma", "estimated_grams": 150, "fallback_macros_per_100g": {"protein_g": 5.2}}
    for ind in (2, 4):
        for body in (json.dumps(dict(answer, items=[item]), indent=ind), json.dumps([item], indent=ind)):
            out += [f"```json\n{body}\n```", f"```\n{body}\n```", body]
    out += ["```json", "```"]
    return out


def main():
    ap = config.parser(__doc__, "gemma_food.yaml")
    ap.add_argument("--src", required=True)
    ap.add_argument("--dst")
    ap.add_argument("--inspect", action="store_true", help="show vocab-indexed tensors and the token plan, write nothing")
    a = ap.parse_args()
    cfg = config.load(a.config, a.set)["prune_vocab"]
    src = config.path(a.src)

    from tokenizers import Tokenizer
    tok_json = json.loads((src / "tokenizer.json").read_text())
    old_vocab_size = ckpt.load_json(src / "config.json").get("text_config", {}).get("vocab_size") or ckpt.load_json(src / "config.json").get("vocab_size")
    if not old_vocab_size:
        raise SystemExit("couldn't find vocab_size in config.json")
    names = vocab_tensors(src, cfg["vocab_tensors"], cfg.get("ignore_vocab_shaped", []), old_vocab_size)

    old = Tokenizer.from_str(json.dumps(tok_json))
    chat = chat_lines(src)
    lines = corpus.build(Taxonomy(), [config.path(p) for p in cfg.get("corpus_extra", [])]) + chat
    counts = Counter()
    for enc in old.encode_batch(lines, add_special_tokens=False):
        counts.update(enc.ids)
    order, why = plan(tok_json, counts, cfg["keep"], cfg["pad_to"], config_token_ids(src))
    new_size = len(order) + why["pad"]
    why["in_domain_distinct"] = len(counts)
    print(f"vocab {old_vocab_size} → {new_size}: {why}")
    if cfg["keep"] < len(counts):
        print(f"warning: the food corpus uses {len(counts)} distinct tokens but keep is {cfg['keep']}; in-domain text that "
              f"needs a dropped token will encode differently (into smaller pieces). Raise prune_vocab.keep to ≥ {len(counts)} for exact encoding.")
    print("tables to slice:", *names, sep="\n  ")
    if a.inspect or not a.dst:
        return

    dst = config.path(a.dst)
    new_tok, remap = rebuild_tokenizer(tok_json, order, why["pad"])
    import torch
    index = torch.tensor(order, dtype=torch.long)
    conf = ckpt.load_json(src / "config.json")
    pad_id = conf.get("pad_token_id", conf.get("text_config", {}).get("pad_token_id", 0))
    pad_row = remap.get(pad_id, 0)

    def fn(n, t):
        if n not in names:
            return t
        rows = t.index_select(0, index)
        if why["pad"]:
            rows = torch.cat([rows, rows[pad_row:pad_row + 1].repeat(why["pad"], *[1] * (t.dim() - 1))])
        return rows

    stats = ckpt.rewrite(src, dst, fn)
    (dst / "tokenizer.json").write_text(json.dumps(new_tok, ensure_ascii=False))
    for name in TEXT_CONFIGS:
        if (src / name).exists():
            d = remap_ids(ckpt.load_json(src / name), remap)
            ckpt.save_json(dst / name, set_vocab_sizes(d, old_vocab_size, new_size) if name == "config.json" else d)
    sp_note = prune_sentencepiece(src, dst, order, why["pad"], old_vocab_size)
    (dst / "vocab_remap.json").write_text(json.dumps({"old_to_new": {str(o): n for o, n in remap.items()}, "pad": why["pad"]}))

    # Check: in-domain text must encode to the same tokens (renumbered) and decode to the same text.
    new = Tokenizer.from_str(json.dumps(new_tok))
    same = total = 0
    chat_same = True
    for line in lines[:: max(1, len(lines) // 4000)] + chat:
        o = old.encode(line, add_special_tokens=False).ids
        nw = new.encode(line, add_special_tokens=False).ids
        total += 1
        ok = [remap.get(i, -1) for i in o] == nw
        same += ok
        chat_same &= ok or line not in chat
    report = {"vocab": [old_vocab_size, new_size], **why, "tensors": names, "weights": stats, "sentencepiece": sp_note,
              "in_domain_identical_encoding": round(same / max(total, 1), 4), "chat_template_identical": chat_same if chat else None}
    ckpt.save_json(dst / "prune_report.json", report)
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
