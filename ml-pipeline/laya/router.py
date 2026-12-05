"""The router model: SmolVLM's vision tower + connector + a sliced text decoder, reading the photo and the option
lines in one pass and scoring each option at its last token (a cross-encoder, like Laya's choice head).

Sequence: [prefix with the 64 image tokens and the question] [option line] [option line] … The option order is
shuffled in training, so the model can't learn "the answer is usually the first line"; at export the canonical order
is baked in. A second head scores photo quality (0 = unusable, 1 = sharp) from the final token.

The text side never changes between photos, so the export bakes its embeddings in and drops the 28M-row embedding
table: the phone only sends pixels."""
from __future__ import annotations

import math
import random
from dataclasses import dataclass

import torch
import torch.nn as nn
import torch.nn.functional as F


@dataclass
class Layout:
    prefix_ids: list[int]          # chat prefix incl. image placeholder tokens and the question
    image_span: tuple[int, int]    # [start, end) of the image placeholder tokens in prefix_ids
    option_ids: list[list[int]]    # one token list per route, canonical order


def slice_layers(backbone, keep: int, pick: str = "first"):
    """Keeps `keep` of the text decoder's layers; nothing else is touched."""
    layers = backbone.text_model.layers
    n = len(layers)
    if keep >= n:
        return list(range(n))
    idx = list(range(keep)) if pick == "first" else sorted({round(i * (n - 1) / (keep - 1)) for i in range(keep)})
    backbone.text_model.layers = nn.ModuleList([layers[i] for i in idx])
    for j, layer in enumerate(backbone.text_model.layers):
        if hasattr(layer, "self_attn") and hasattr(layer.self_attn, "layer_idx"):
            layer.self_attn.layer_idx = j
    tc = backbone.config.text_config
    tc.num_hidden_layers = len(idx)
    if getattr(tc, "layer_types", None):
        tc.layer_types = [tc.layer_types[i] for i in idx]
    return idx


class Router(nn.Module):
    def __init__(self, backbone, layout: Layout, n_routes: int):
        super().__init__()
        self.backbone = backbone
        self.layout = layout
        h = backbone.config.text_config.hidden_size
        self.choice = nn.Sequential(nn.Linear(h, h), nn.GELU(), nn.Linear(h, 1))
        self.quality = nn.Linear(h, 1)
        self.register_buffer("log_t", torch.zeros(()))   # temperature, fitted after training
        self.n = n_routes

    # ---- pieces ----
    def image_features(self, pixel_values: torch.Tensor) -> torch.Tensor:
        """(B, 3, S, S) → (B, 64, h): frozen SigLIP + pixel-shuffle connector."""
        v = self.backbone.vision_model(pixel_values=pixel_values.to(self.backbone.dtype)).last_hidden_state
        return self.backbone.connector(v)

    def embed(self, ids: list[int], device) -> torch.Tensor:
        return self.backbone.text_model.embed_tokens(torch.tensor(ids, device=device))

    def sequence(self, feats: torch.Tensor, order: list[int]) -> tuple[torch.Tensor, list[int]]:
        """Embeddings for [prefix with image][options in `order`] and each option's last-token position."""
        L, dev = self.layout, feats.device
        a, b = L.image_span
        pre = self.embed(L.prefix_ids, dev)
        opts, pos, cur = [], [], len(L.prefix_ids)
        for k in order:
            opts.append(self.embed(L.option_ids[k], dev))
            cur += len(L.option_ids[k])
            pos.append(cur - 1)
        B = feats.shape[0]
        seq = torch.cat([pre[:a].expand(B, -1, -1), feats, pre[b:].expand(B, -1, -1), torch.cat(opts).expand(B, -1, -1)], dim=1)
        return seq, pos

    def decode(self, seq: torch.Tensor) -> torch.Tensor:
        return self.backbone.text_model(inputs_embeds=seq, use_cache=False).last_hidden_state

    # ---- full pass ----
    def forward(self, feats: torch.Tensor, order: list[int] | None = None) -> tuple[torch.Tensor, torch.Tensor]:
        """Logits in canonical route order (whatever order the options were shown in) and the quality logit."""
        order = order or list(range(self.n))
        seq, pos = self.sequence(feats, order)
        hid = self.decode(seq)
        shown = self.choice(hid[:, pos, :]).squeeze(-1)          # (B, n) in shown order
        logits = torch.empty_like(shown)
        logits[:, order] = shown                                  # back to canonical order
        return logits, self.quality(hid[:, -1, :]).squeeze(-1)

    def probs(self, feats: torch.Tensor) -> torch.Tensor:
        logits, _ = self(feats)
        return F.softmax(logits / self.log_t.exp(), dim=-1)


def soft_ce(logits: torch.Tensor, target: torch.Tensor) -> torch.Tensor:
    return -(target * F.log_softmax(logits, dim=-1)).sum(-1).mean()


def shuffled(n: int, rng: random.Random) -> list[int]:
    o = list(range(n))
    rng.shuffle(o)
    return o


def fit_temperature(logits: torch.Tensor, labels: torch.Tensor) -> float:
    """One temperature by LBFGS on log T, clamped to [0.1, 10] (as Laya's calibration does per question type)."""
    log_t = torch.zeros((), requires_grad=True)
    opt = torch.optim.LBFGS([log_t], lr=0.1, max_iter=200)

    def step():
        opt.zero_grad()
        loss = F.cross_entropy(logits / log_t.clamp(math.log(0.1), math.log(10)).exp(), labels)
        loss.backward()
        return loss

    opt.step(step)
    return float(log_t.detach().clamp(math.log(0.1), math.log(10)))


class Baked(nn.Module):
    """Export graph: pixels in, calibrated route probabilities and quality out. Text embeddings are constants."""

    def __init__(self, r: Router):
        super().__init__()
        self.r = r
        with torch.no_grad():
            dev = next(r.parameters()).device
            L = r.layout
            a, b = L.image_span
            pre = r.embed(L.prefix_ids, dev)
            opts = torch.cat([r.embed(o, dev) for o in L.option_ids])
            self.register_buffer("head", pre[:a].clone())
            self.register_buffer("tail", torch.cat([pre[b:], opts]).clone())
        pos, cur = [], len(L.prefix_ids)
        for o in L.option_ids:
            cur += len(o)
            pos.append(cur - 1)
        self.register_buffer("pos", torch.tensor(pos))

    def forward(self, pixel_values: torch.Tensor):
        feats = self.r.image_features(pixel_values)
        B = feats.shape[0]
        seq = torch.cat([self.head.expand(B, -1, -1), feats, self.tail.expand(B, -1, -1)], dim=1)
        hid = self.r.decode(seq)
        logits = self.r.choice(hid.index_select(1, self.pos)).squeeze(-1)
        return F.softmax(logits / self.r.log_t.exp(), dim=-1), torch.sigmoid(self.r.quality(hid[:, -1, :]).squeeze(-1))
