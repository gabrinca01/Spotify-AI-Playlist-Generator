"""Documented pooling for MERT window representations.

MERT returns one hidden state per transformer layer plus the convolutional
frontend. The published usage example reduces each layer over time with a mean.
This milestone uses the last hidden state only, mean-pooled over time. That
keeps a single 768-d vector per window for MERT-v1-95M.

Limitations:
- Later layers are not always the best layer for every downstream task.
- Mean pooling discards temporal order inside the window.
- A zero-padded final window contributes padded frames unless those frames are
  excluded. The encoder therefore mean-pools only the frames that belong to the
  unpadded samples when the valid length is known.
"""

from __future__ import annotations

import numpy as np
import torch

POOLING_STRATEGY = "mean_last_hidden_state"


def mean_pool_time(hidden_states: torch.Tensor, valid_frames: int | None = None) -> np.ndarray:
    """Mean-pool ``(batch, time, dim)`` hidden states over the time axis."""
    if hidden_states.ndim != 3:
        raise ValueError("Expected hidden states shaped (batch, time, dim)")
    if valid_frames is not None:
        frames = max(1, min(valid_frames, hidden_states.shape[1]))
        hidden_states = hidden_states[:, :frames, :]
    pooled = hidden_states.mean(dim=1)
    return pooled.detach().cpu().numpy().astype(np.float32)


def mean_pool_windows(vectors: list[np.ndarray]) -> np.ndarray:
    """Average window vectors into one recording vector.

    Each window has equal weight, including a padded final window. This is the
    existing baseline. Duration weighting is a separate future experiment and
    is not applied here.
    """
    if not vectors:
        raise ValueError("Cannot pool an empty list of window embeddings")
    stacked = np.stack(vectors, axis=0)
    return stacked.mean(axis=0).astype(np.float32)
