"""Device selection for encoder inference."""

from __future__ import annotations

import torch

from music_intelligence.exceptions import ConfigurationError


def resolve_device(requested: str) -> torch.device:
    """Resolve ``auto``, ``cpu``, or ``cuda`` to a concrete torch device."""
    choice = requested.strip().lower()
    if choice == "cpu":
        return torch.device("cpu")
    if choice == "cuda":
        if not torch.cuda.is_available():
            raise ConfigurationError("device is cuda, but CUDA is not available")
        return torch.device("cuda")
    if choice == "auto":
        return torch.device("cuda" if torch.cuda.is_available() else "cpu")
    raise ConfigurationError(f"device must be auto, cpu, or cuda, got {requested!r}")
