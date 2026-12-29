"""Convert recordings to the encoder's mono sample rate and window them."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

import librosa
import numpy as np

from music_intelligence.audio.loader import load_audio
from music_intelligence.audio.windows import AudioWindow, segment_windows
from music_intelligence.config.models import AudioConfig
from music_intelligence.exceptions import AudioProcessingError


@dataclass(frozen=True)
class ProcessedRecording:
    path: Path
    original_sample_rate: int
    original_channels: int
    sample_rate: int
    duration_seconds: float
    resampled: bool
    windows: tuple[AudioWindow, ...]
    waveform: np.ndarray


def to_mono(samples: np.ndarray) -> np.ndarray:
    """Average channels. Input shape is ``(channels, frames)`` or ``(frames,)``."""
    array = np.asarray(samples, dtype=np.float32)
    if array.ndim == 1:
        return array
    if array.ndim != 2:
        raise AudioProcessingError("Audio must be mono or multi-channel", reason="invalid_shape")
    if array.shape[0] == 1:
        return array[0]
    return np.mean(array, axis=0, dtype=np.float32)


def resample_waveform(waveform: np.ndarray, original_rate: int, target_rate: int) -> np.ndarray:
    """Resample the waveform. This changes sample values, not only the rate label."""
    if original_rate == target_rate:
        return np.asarray(waveform, dtype=np.float32)
    resampled = librosa.resample(
        np.asarray(waveform, dtype=np.float32),
        orig_sr=original_rate,
        target_sr=target_rate,
        res_type="soxr_hq",
    )
    return np.asarray(resampled, dtype=np.float32)


def preprocess_recording(path: Path, config: AudioConfig) -> ProcessedRecording:
    """Load, downmix, resample, validate, and window one recording.

    Waveform normalisation is not applied here. MERT-v1-95M's published
    preprocessor sets ``do_normalize`` and performs that step itself.
    """
    loaded = load_audio(path)
    mono = to_mono(loaded.samples)
    resampled = loaded.sample_rate != config.sample_rate
    waveform = resample_waveform(mono, loaded.sample_rate, config.sample_rate)
    if waveform.size == 0 or not np.isfinite(waveform).all():
        raise AudioProcessingError(
            f"Preprocessed audio is empty or non-finite: {path}",
            reason="invalid_preprocessed_audio",
        )
    duration = float(waveform.shape[0]) / float(config.sample_rate)
    if duration < config.min_duration_seconds:
        raise AudioProcessingError(
            f"Recording is shorter than {config.min_duration_seconds}s: {path}",
            reason="too_short",
        )
    if duration > config.max_duration_seconds:
        raise AudioProcessingError(
            f"Recording is longer than {config.max_duration_seconds}s: {path}",
            reason="too_long",
        )
    windows = segment_windows(
        waveform,
        config.sample_rate,
        config.segment_duration_seconds,
        config.segment_overlap_seconds,
        config.incomplete_window,
    )
    return ProcessedRecording(
        path=path,
        original_sample_rate=loaded.sample_rate,
        original_channels=loaded.channels,
        sample_rate=config.sample_rate,
        duration_seconds=duration,
        resampled=resampled,
        windows=tuple(windows),
        waveform=waveform,
    )
