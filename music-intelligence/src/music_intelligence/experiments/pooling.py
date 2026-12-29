"""Time pooling for cached MERT frames."""

from __future__ import annotations

import numpy as np

POOLING_METHODS = ("mean", "max", "std", "mean_std")


def pool_frames(frames: np.ndarray, method: str) -> np.ndarray:
    """Pool ``(time, dim)`` frames to one vector.

    ``std`` is the population standard deviation over time (``ddof=0``).
    ``mean_std`` concatenates mean then std, so the width doubles.
    """
    array = np.asarray(frames, dtype=np.float64)
    if array.ndim != 2:
        raise ValueError("Expected frames shaped (time, dim)")
    if array.shape[0] < 1:
        raise ValueError("Cannot pool an empty frame sequence")
    if method == "mean":
        return array.mean(axis=0)
    if method == "max":
        return array.max(axis=0)
    if method == "std":
        return array.std(axis=0, ddof=0)
    if method == "mean_std":
        return np.concatenate([array.mean(axis=0), array.std(axis=0, ddof=0)], axis=0)
    raise ValueError(f"Unknown pooling method: {method}")


def pool_layer_frames(frames: np.ndarray, method: str) -> np.ndarray:
    """Pool ``(n_segments, time, dim)`` frames for one layer."""
    array = np.asarray(frames, dtype=np.float64)
    if array.ndim != 3:
        raise ValueError("Expected frames shaped (n_segments, time, dim)")
    pooled = [pool_frames(array[idx], method) for idx in range(array.shape[0])]
    return np.stack(pooled, axis=0)
