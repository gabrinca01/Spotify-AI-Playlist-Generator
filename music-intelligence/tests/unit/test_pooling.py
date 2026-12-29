from __future__ import annotations

import numpy as np
import torch

from music_intelligence.encoders.pooling import mean_pool_time, mean_pool_windows


def test_mean_pool_time_can_ignore_padded_frames() -> None:
    hidden = torch.tensor([[[1.0, 1.0], [3.0, 3.0], [100.0, 100.0]]])
    pooled = mean_pool_time(hidden, valid_frames=2)
    np.testing.assert_allclose(pooled, [[2.0, 2.0]])


def test_recording_pool_averages_windows() -> None:
    pooled = mean_pool_windows(
        [np.asarray([1.0, 3.0], dtype=np.float32), np.asarray([3.0, 5.0], dtype=np.float32)]
    )
    np.testing.assert_allclose(pooled, [2.0, 4.0])
