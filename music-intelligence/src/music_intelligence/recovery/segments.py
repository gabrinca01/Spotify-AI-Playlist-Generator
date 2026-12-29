"""Segment placement matching Untitled0.ipynb."""

from __future__ import annotations

from dataclasses import dataclass

SAMPLE_RATE = 24000
SEGMENT_DURATION_SECONDS = 5.0
RELATIVE_POSITIONS = (0.1, 0.3, 0.5, 0.7, 0.9)
N_LAYERS = 13
HIDDEN_SIZE = 768
EXPECTED_FRAMES = 374


@dataclass(frozen=True)
class SegmentWindow:
    track_id: str
    segment_id: str
    position: float
    start_seconds: float
    end_seconds: float
    start_sample: int
    end_sample: int


def notebook_segment_starts(
    duration_seconds: float,
    *,
    positions: tuple[float, ...] = RELATIVE_POSITIONS,
    segment_duration: float = SEGMENT_DURATION_SECONDS,
) -> list[float]:
    """Return start times using the notebook rule ``p * (duration - 5)``."""
    if duration_seconds < segment_duration:
        raise ValueError(
            f"Duration {duration_seconds}s is shorter than the {segment_duration}s segment"
        )
    return [position * (duration_seconds - segment_duration) for position in positions]


def notebook_segment_windows(
    track_id: str,
    duration_seconds: float,
    *,
    sample_rate: int = SAMPLE_RATE,
    positions: tuple[float, ...] = RELATIVE_POSITIONS,
    segment_duration: float = SEGMENT_DURATION_SECONDS,
) -> list[SegmentWindow]:
    """Build the five notebook windows, truncating the start sample toward zero."""
    starts = notebook_segment_starts(
        duration_seconds,
        positions=positions,
        segment_duration=segment_duration,
    )
    segment_samples = int(segment_duration * sample_rate)
    windows: list[SegmentWindow] = []
    for index, (position, start_seconds) in enumerate(zip(positions, starts, strict=True), start=1):
        start_sample = int(start_seconds * sample_rate)
        end_sample = start_sample + segment_samples
        windows.append(
            SegmentWindow(
                track_id=track_id,
                segment_id=f"S{index}",
                position=position,
                start_seconds=start_seconds,
                end_seconds=start_seconds + segment_duration,
                start_sample=start_sample,
                end_sample=end_sample,
            )
        )
    return windows
