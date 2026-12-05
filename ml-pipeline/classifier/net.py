"""The photo router as a small image classifier: a MobileNetV3 backbone (ImageNet-pretrained, torchvision, BSD-3)
with two heads, the route (5 logits, fuel/Route.kt order) and photo quality (one logit: 1 = sharp, 0 = unusable).

`Baked` is what ships: it takes the photo the way the phone has it (NHWC, RGB, 0..1, already stretched to size×size),
normalises inside the graph, and returns calibrated route probabilities and a quality probability. The app then
needs no mean/std tables and no softmax of its own."""
from __future__ import annotations

import torch
import torch.nn as nn
import torch.nn.functional as F

IMAGENET_MEAN = [0.485, 0.456, 0.406]
IMAGENET_STD = [0.229, 0.224, 0.225]


def _arch(name: str):
    import torchvision.models as tv
    table = {
        "mobilenet_v3_small": (tv.mobilenet_v3_small, tv.MobileNet_V3_Small_Weights.IMAGENET1K_V1),
        "mobilenet_v3_large": (tv.mobilenet_v3_large, tv.MobileNet_V3_Large_Weights.IMAGENET1K_V2),
    }
    if name not in table:
        raise SystemExit(f"unknown arch {name}; pick one of {sorted(table)}")
    return table[name]


class RouterNet(nn.Module):
    def __init__(self, arch: str, n_routes: int, pretrained: bool = True, dropout: float = 0.2, bn_momentum: float | None = None):
        super().__init__()
        fn, weights = _arch(arch)
        m = fn(weights=weights if pretrained else None)
        if bn_momentum is not None:   # torchvision uses 0.01: fine from ImageNet stats, far too slow from scratch
            for mod in m.modules():
                if isinstance(mod, nn.BatchNorm2d):
                    mod.momentum = bn_momentum
        self.features = m.features
        self.pool = nn.AdaptiveAvgPool2d(1)
        first = m.classifier[0]                      # pretrained 576/960 → 1024/1280 layer, kept
        self.hidden = nn.Sequential(first, nn.Hardswish(), nn.Dropout(dropout))
        self.route = nn.Linear(first.out_features, n_routes)
        self.quality = nn.Linear(first.out_features, 1)
        self.register_buffer("log_t", torch.zeros(()))   # temperature, fitted after training
        self.n = n_routes

    def forward(self, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        """x: normalised NCHW. Returns route logits (B, n) and the quality logit (B,)."""
        h = self.hidden(self.pool(self.features(x)).flatten(1))
        return self.route(h), self.quality(h).squeeze(-1)

    def backbone_params(self):
        return list(self.features.parameters())

    def head_params(self):
        return list(self.hidden.parameters()) + list(self.route.parameters()) + list(self.quality.parameters())


class Baked(nn.Module):
    """Phone graph: (1, S, S, 3) RGB in 0..1 → probs (1, n) calibrated, quality (1, 1) in 0..1."""

    def __init__(self, net: RouterNet):
        super().__init__()
        self.net = net.eval()
        self.register_buffer("mean", torch.tensor(IMAGENET_MEAN).view(1, 3, 1, 1))
        self.register_buffer("std", torch.tensor(IMAGENET_STD).view(1, 3, 1, 1))
        self.register_buffer("inv_t", torch.exp(-net.log_t.detach().clone()))

    def forward(self, rgb: torch.Tensor):
        x = (rgb.permute(0, 3, 1, 2) - self.mean) / self.std
        logits, q = self.net(x)
        return F.softmax(logits * self.inv_t, dim=-1), torch.sigmoid(q).unsqueeze(-1)
