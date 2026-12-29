"""Track-level bootstrap. Segments of one track are not independent units."""

from __future__ import annotations

from typing import Any

import numpy as np


def track_bootstrap_interval(
    per_track_values: list[float],
    *,
    n_bootstrap: int = 10000,
    seed: int = 0,
    alpha: float = 0.05,
) -> dict[str, Any]:
    """Percentile interval for the mean of track-level scores.

    Each bootstrap draw resamples tracks with replacement. Query excerpts
    stay attached to their source track.
    """
    values = np.asarray(per_track_values, dtype=np.float64)
    if values.ndim != 1 or values.size < 1:
        raise ValueError("Need at least one track-level value")
    if n_bootstrap < 1:
        raise ValueError("n_bootstrap must be positive")
    rng = np.random.default_rng(seed)
    n_tracks = values.size
    draws = np.empty(n_bootstrap, dtype=np.float64)
    for draw_idx in range(n_bootstrap):
        sample = rng.choice(values, size=n_tracks, replace=True)
        draws[draw_idx] = float(np.mean(sample))
    lower = float(np.quantile(draws, alpha / 2.0))
    upper = float(np.quantile(draws, 1.0 - alpha / 2.0))
    return {
        "unit": "track",
        "n_tracks": int(n_tracks),
        "n_bootstrap": n_bootstrap,
        "seed": seed,
        "alpha": alpha,
        "mean": float(np.mean(values)),
        "ci_low": lower,
        "ci_high": upper,
        "note": (
            "Track-level bootstrap. Five tracks are insufficient for strong "
            "statistical conclusions. The interval is coarse and is not a "
            "musical-similarity confidence statement. The bootstrap iteration "
            "count does not increase the sample size."
        ),
    }
