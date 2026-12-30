"""Declared 5-second windows over a full MagnaTagATune clip."""

from __future__ import annotations

import numpy as np

from music_intelligence.audio.windows import AudioWindow, segment_windows

SAMPLE_RATE = 24000
WINDOW_SECONDS = 5.0
OVERLAP_SECONDS = 0.0
INCOMPLETE_WINDOW = "pad"


def clip_windows(waveform: np.ndarray, sample_rate: int = SAMPLE_RATE) -> list[AudioWindow]:
    if sample_rate != SAMPLE_RATE:
        raise ValueError(f"Expected {SAMPLE_RATE} Hz audio, got {sample_rate}")
    return segment_windows(
        waveform,
        sample_rate,
        WINDOW_SECONDS,
        OVERLAP_SECONDS,
        INCOMPLETE_WINDOW,
    )


def window_declaration() -> dict[str, float | str]:
    return {
        "sample_rate": SAMPLE_RATE,
        "window_seconds": WINDOW_SECONDS,
        "overlap_seconds": OVERLAP_SECONDS,
        "incomplete_window": INCOMPLETE_WINDOW,
        "coverage": "full_clip",
        "pooling": "mean_over_frames_then_mean_over_windows",
    }
