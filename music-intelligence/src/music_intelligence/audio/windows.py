"""Fixed-duration windowing for encoders with a short audio context."""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np

from music_intelligence.exceptions import AudioProcessingError


@dataclass(frozen=True)
class AudioWindow:
    index: int
    start_sample: int
    end_sample: int
    valid_samples: int
    padded: bool
    samples: np.ndarray


def segment_windows(
    waveform: np.ndarray,
    sample_rate: int,
    duration_seconds: float,
    overlap_seconds: float,
    incomplete_window: str,
) -> list[AudioWindow]:
    """Split a mono waveform into fixed windows.

    The final incomplete window is either zero-padded to the configured duration
    or dropped. A recording shorter than one window is kept and padded when the
    policy is ``pad``, and also kept when it is the only window under ``drop``.
    """
    if waveform.ndim != 1:
        raise AudioProcessingError("Windowing expects a mono waveform", reason="invalid_waveform")
    window_size = int(round(duration_seconds * sample_rate))
    hop = int(round((duration_seconds - overlap_seconds) * sample_rate))
    if window_size < 1 or hop < 1:
        raise AudioProcessingError("Window size and hop must be positive", reason="invalid_window")

    windows: list[AudioWindow] = []
    start = 0
    index = 0
    total = int(waveform.shape[0])
    while start < total:
        end = min(start + window_size, total)
        chunk = waveform[start:end]
        valid = int(chunk.shape[0])
        padded = valid < window_size
        if padded and incomplete_window == "drop" and windows:
            break
        if padded:
            chunk = np.pad(chunk, (0, window_size - valid))
        windows.append(
            AudioWindow(
                index=index,
                start_sample=start,
                end_sample=end,
                valid_samples=valid,
                padded=padded,
                samples=np.asarray(chunk, dtype=np.float32),
            )
        )
        index += 1
        if end >= total:
            break
        start += hop
    if not windows:
        raise AudioProcessingError("No audio windows were produced", reason="no_windows")
    return windows
