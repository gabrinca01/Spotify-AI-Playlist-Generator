"""Load and slice audio with the Untitled0.ipynb preprocessing path."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

import librosa
import numpy as np

from music_intelligence.recovery.segments import (
    SAMPLE_RATE,
    SEGMENT_DURATION_SECONDS,
    SegmentWindow,
    notebook_segment_windows,
)
from music_intelligence.utils.hashing import sha256_file

TRACKS = (
    {
        "track_id": "tame_impala",
        "label": "Tame Impala",
        "filename": "Tame Impala - Let It Happen (Official Video).mp3",
        "notebook_name": "Tame Impala - Let It Happen (Official Video).mp3",
    },
    {
        "track_id": "john_denver",
        "label": "John Denver",
        "filename": "John Denver - Take Me Home, Country Roads (Lyrics).mp3",
        "notebook_name": "John Denver - Take Me Home, Country Roads (Lyrics).mp3",
    },
    {
        "track_id": "einaudi",
        "label": "Einaudi",
        "filename": (
            "Ludovico Einaudi - Einaudi Nuvole Bianche "
            "(Live From The Steve Jobs Theatre 2019).mp3"
        ),
        "notebook_name": (
            "Ludovico Einaudi - Einaudi Nuvole Bianche "
            "(Live From The Steve Jobs Theatre 2019).mp3"
        ),
    },
    {
        "track_id": "skrillex",
        "label": "Skrillex",
        "filename": "SKRILLEX - Bangarang.mp3",
        "notebook_name": "SKRILLEX - Bangarang.mp3",
    },
    {
        "track_id": "acdc",
        "label": "AC/DC",
        "filename": "ACDC_TNT.mp3",
        "notebook_name": "ACDC_TNT (1).mp3",
    },
)


@dataclass(frozen=True)
class LoadedTrack:
    track_id: str
    label: str
    path: Path
    sha256: str
    original_sample_rate: int
    original_samples: int
    duration_seconds: float
    waveform_24k: np.ndarray
    windows: tuple[SegmentWindow, ...]


def load_notebook_track(path: Path, track_id: str, label: str) -> LoadedTrack:
    """Decode with librosa mono at the native rate, then resample to 24 kHz.

    This matches Untitled0.ipynb: ``librosa.load(..., sr=None, mono=True)`` and
    ``librosa.resample`` with the library default resampler. It does not use the
    foundation pipeline's soundfile-first loader or ``soxr_hq`` resampler.
    """
    audio, original_sr = librosa.load(path, sr=None, mono=True)
    original_samples = int(audio.shape[0])
    if original_sr != SAMPLE_RATE:
        audio = librosa.resample(audio, orig_sr=original_sr, target_sr=SAMPLE_RATE)
    waveform = np.asarray(audio, dtype=np.float32)
    duration = float(waveform.shape[0]) / float(SAMPLE_RATE)
    windows = tuple(notebook_segment_windows(track_id, duration))
    return LoadedTrack(
        track_id=track_id,
        label=label,
        path=path,
        sha256=sha256_file(path),
        original_sample_rate=int(original_sr),
        original_samples=original_samples,
        duration_seconds=duration,
        waveform_24k=waveform,
        windows=windows,
    )


def slice_segment(waveform_24k: np.ndarray, window: SegmentWindow) -> np.ndarray:
    segment_samples = int(SEGMENT_DURATION_SECONDS * SAMPLE_RATE)
    segment = waveform_24k[window.start_sample : window.end_sample]
    if int(segment.shape[0]) != segment_samples:
        raise ValueError(
            f"{window.track_id} {window.segment_id}: expected {segment_samples} samples, "
            f"got {segment.shape[0]}"
        )
    return np.asarray(segment, dtype=np.float32)


def resolve_track_paths(audio_dir: Path) -> list[tuple[dict[str, str], Path]]:
    resolved: list[tuple[dict[str, str], Path]] = []
    missing: list[str] = []
    for spec in TRACKS:
        path = audio_dir / spec["filename"]
        if not path.is_file():
            missing.append(str(path))
        else:
            resolved.append((spec, path))
    if missing:
        raise FileNotFoundError("Missing baseline audio files:\n" + "\n".join(missing))
    return resolved
