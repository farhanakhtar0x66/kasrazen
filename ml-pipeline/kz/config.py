"""YAML config with `--set a.b=c` overrides, so every script is reproducible from one file plus a command line."""
from __future__ import annotations

import argparse
from pathlib import Path

import yaml

from . import ROOT


def load(path: str | Path, overrides: list[str] | None = None) -> dict:
    cfg = yaml.safe_load(Path(path).read_text()) or {}
    for o in overrides or []:
        key, _, raw = o.partition("=")
        node = cfg
        *parents, leaf = key.split(".")
        for k in parents:
            node = node.setdefault(k, {})
        node[leaf] = yaml.safe_load(raw)
    return cfg


def parser(desc: str, default_config: str) -> argparse.ArgumentParser:
    ap = argparse.ArgumentParser(description=desc)
    ap.add_argument("--config", default=str(ROOT / "configs" / default_config))
    ap.add_argument("--set", action="append", default=[], metavar="KEY=VALUE", help="override a config value")
    return ap


def path(p: str | Path) -> Path:
    """Config paths are relative to ml-pipeline/."""
    p = Path(p).expanduser()
    return p if p.is_absolute() else ROOT / p
