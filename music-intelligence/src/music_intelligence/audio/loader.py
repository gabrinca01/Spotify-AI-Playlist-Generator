"""Load audio without treating a metadata sample-rate change as resampling."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

import numpy as np
import soundfile as sf

from music_intelligence.exceptions import AudioProcessingError

_SUPPORTED = {".wav", ".flac", ".ogg", ".mp3", ".m4a"}


@dataclass(frozen=True)
class LoadedAudio:
    samples: np.ndarray
    sample_rate: int
    channels: int
    path: Path


def load_audio(path: Path) -> LoadedAudio:
    """Decode an audio file and return samples shaped ``(channels, frames)``."""
    if not path.is_file():
        raise AudioProcessingError(f"Audio file not found: {path}", reason="missing_file")
    if path.suffix.lower() not in _SUPPORTED:
        raise AudioProcessingError(
            f"Unsupported audio extension {path.suffix!r}: {path}",
            reason="unsupported_format",
        )
    try:
        samples, sample_rate = _read(path)
    except AudioProcessingError:
        raise
    except Exception as exc:
        raise AudioProcessingError(
            f"Could not decode audio file {path}: {exc}",
            reason="corrupt_or_unreadable",
        ) from exc

    if sample_rate <= 0:
        raise AudioProcessingError(f"Invalid sample rate in {path}", reason="invalid_sample_rate")
    if samples.size == 0:
        raise AudioProcessingError(f"Audio file is empty: {path}", reason="empty_audio")
    if not np.isfinite(samples).all():
        raise AudioProcessingError(f"Audio contains non-finite samples: {path}", reason="non_finite_samples")

    channels = 1 if samples.ndim == 1 else int(samples.shape[0])
    if samples.ndim == 1:
        samples = samples[np.newaxis, :]
    return LoadedAudio(
        samples=np.asarray(samples, dtype=np.float32),
        sample_rate=int(sample_rate),
        channels=channels,
        path=path,
    )


def _read(path: Path) -> tuple[np.ndarray, int]:
    try:
        data, sample_rate = sf.read(path, dtype="float32", always_2d=True)
        return data.T, int(sample_rate)
    except Exception:
        # MP3 and some other formats need librosa/audioread when libsndfile cannot decode them.
        import librosa

        data, sample_rate = librosa.load(path, sr=None, mono=False)
        array = np.asarray(data, dtype=np.float32)
        if array.ndim == 1:
            array = array[np.newaxis, :]
        return array, int(sample_rate)
