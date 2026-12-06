"""DishNet: which dishes are on the plate. A MobileNetV3 backbone (ImageNet-pretrained, torchvision, BSD-3) with one
multi-label head (sigmoid per class, configs/dish.yaml order): a thali is rice, dal, sabzi, roti and dahi at once.

The phone runs it on five views in one call: the whole photo and its four corner tiles (each `tiles` of the side).
A katori of dahi or a banana at the plate's edge is small in the whole photo and large in a tile. A class's score is
the most confident view; `Baked` does that inside the graph, so the app gets one probability per class.
"""
from __future__ import annotations

import importlib.util
from pathlib import Path

import torch
import torch.nn as nn
import torch.nn.functional as F

# The router's classifier/net.py is loaded under its own name, so the two modules never shadow each other.
_spec = importlib.util.spec_from_file_location("router_net", Path(__file__).resolve().parent.parent / "classifier" / "net.py")
_router = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_router)
IMAGENET_MEAN, IMAGENET_STD, _arch = _router.IMAGENET_MEAN, _router.IMAGENET_STD, _router._arch

VIEWS = 5


class DishNet(nn.Module):
    def __init__(self, arch: str, n_classes: int, pretrained: bool = True, dropout: float = 0.2):
        super().__init__()
        fn, weights = _arch(arch)
        m = fn(weights=weights if pretrained else None)
        self.features = m.features
        self.pool = nn.AdaptiveAvgPool2d(1)
        first = m.classifier[0]
        self.hidden = nn.Sequential(first, nn.Hardswish(), nn.Dropout(dropout))
        self.head = nn.Linear(first.out_features, n_classes)
        self.register_buffer("log_t", torch.zeros(()))   # temperature, fitted after training
        self.n = n_classes

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        """x: normalised NCHW. Returns per-class logits (B, n)."""
        return self.head(self.hidden(self.pool(self.features(x)).flatten(1)))

    def backbone_params(self):
        return list(self.features.parameters())

    def head_params(self):
        return list(self.hidden.parameters()) + list(self.head.parameters())


def views(rgb: torch.Tensor, tile: float, size: int) -> torch.Tensor:
    """(B, 3, H, W) → (B*5, 3, size, size): the whole image and its four corner tiles, each resized to size.
    Same crops as the app's DishNet.kt (corners, `tile` of each side), so training-time eval matches the phone."""
    b, _, h, w = rgb.shape
    th, tw = int(round(h * tile)), int(round(w * tile))
    crops = [rgb, rgb[..., :th, :tw], rgb[..., :th, w - tw:], rgb[..., h - th:, :tw], rgb[..., h - th:, w - tw:]]
    out = [F.interpolate(c, size=(size, size), mode="bilinear", align_corners=False) for c in crops]
    return torch.stack(out, 1).flatten(0, 1)


class Baked(nn.Module):
    """Phone graph: (5, S, S, 3) RGB in 0..1, the five views already cut and stretched by the app, → probs (1, n):
    per class, the most confident view, temperature applied."""

    def __init__(self, net: DishNet):
        super().__init__()
        self.net = net.eval()
        self.register_buffer("mean", torch.tensor(IMAGENET_MEAN).view(1, 3, 1, 1))
        self.register_buffer("std", torch.tensor(IMAGENET_STD).view(1, 3, 1, 1))
        self.register_buffer("inv_t", torch.exp(-net.log_t.detach().clone()))

    def forward(self, rgb: torch.Tensor) -> torch.Tensor:
        x = (rgb.permute(0, 3, 1, 2) - self.mean) / self.std
        p = torch.sigmoid(self.net(x) * self.inv_t)
        return p.max(0, keepdim=True).values
