"""Typed experiment configuration."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class DatasetConfig:
    manifest_path: Path
    audio_root: Path


@dataclass(frozen=True)
class AudioConfig:
    sample_rate: int
    channels: str
    segment_duration_seconds: float
    segment_overlap_seconds: float
    incomplete_window: str
    min_duration_seconds: float
    max_duration_seconds: float


@dataclass(frozen=True)
class EncoderConfig:
    name: str
    revision: str
    trust_remote_code: bool
    pooling: str
    local_files_only: bool


@dataclass(frozen=True)
class RuntimeConfig:
    batch_size: int
    device: str
    seed: int
    log_level: str


@dataclass(frozen=True)
class OutputConfig:
    directory: Path


@dataclass(frozen=True)
class ExperimentConfig:
    dataset: DatasetConfig
    audio: AudioConfig
    encoder: EncoderConfig
    runtime: RuntimeConfig
    output: OutputConfig
    source_path: Path
    project_root: Path
