from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pytest
import soundfile as sf


def write_tone(path: Path, *, sample_rate: int = 24000, seconds: float = 1.0, channels: int = 1) -> Path:
    frames = int(sample_rate * seconds)
    time = np.arange(frames, dtype=np.float32) / float(sample_rate)
    mono = 0.2 * np.sin(2 * np.pi * 440.0 * time)
    audio = mono if channels == 1 else np.stack([mono, mono * 0.5], axis=1)
    path.parent.mkdir(parents=True, exist_ok=True)
    sf.write(path, audio, sample_rate)
    return path


def write_manifest(path: Path, rows: list[dict]) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("".join(json.dumps(row) + "\n" for row in rows), encoding="utf-8")
    return path


def manifest_row(track_id: str, audio_path: str, **overrides: object) -> dict:
    row = {
        "track_id": track_id,
        "dataset": "mtg-jamendo",
        "audio_path": audio_path,
        "artist_id": "artist_1",
        "album_id": "album_1",
        "genre_tags": ["rock"],
        "mood_theme_tags": ["energetic"],
        "annotations": {"instrument_tags": ["guitar"]},
        "audio_license": "CC BY-NC-SA 3.0",
        "metadata_license": "CC BY-NC-SA 4.0",
        "source_url": "https://www.jamendo.com/track/1",
        "split": "train",
        "audio_available": True,
        "notes": "",
    }
    row.update(overrides)
    return row


@pytest.fixture
def audio_config():
    from music_intelligence.config.models import AudioConfig

    return AudioConfig(
        sample_rate=24000,
        channels="mono",
        segment_duration_seconds=5.0,
        segment_overlap_seconds=0.0,
        incomplete_window="pad",
        min_duration_seconds=1.0,
        max_duration_seconds=900.0,
    )
