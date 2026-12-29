"""Load and validate YAML experiment configuration."""

from __future__ import annotations

from pathlib import Path
from typing import Any

import yaml

from music_intelligence.config.models import (
    AudioConfig,
    DatasetConfig,
    EncoderConfig,
    ExperimentConfig,
    OutputConfig,
    RuntimeConfig,
)
from music_intelligence.exceptions import ConfigurationError

_DEVICES = {"auto", "cpu", "cuda"}
_CHANNELS = {"mono"}
_INCOMPLETE = {"pad", "drop"}
_POOLING = {"mean_last_hidden_state"}
_LOG_LEVELS = {"DEBUG", "INFO", "WARNING", "ERROR"}


def project_root_from(config_path: Path) -> Path:
    """Return the music-intelligence root that owns ``configs/``."""
    resolved = config_path.resolve()
    if resolved.parent.name == "experiments" and resolved.parent.parent.name == "configs":
        return resolved.parent.parent.parent
    if resolved.parent.name == "configs":
        return resolved.parent.parent
    return resolved.parent


def load_config(path: str | Path) -> ExperimentConfig:
    """Load a YAML config and resolve dataset and output paths."""
    config_path = Path(path)
    if not config_path.is_file():
        raise ConfigurationError(f"Configuration file not found: {config_path}")
    try:
        raw = yaml.safe_load(config_path.read_text(encoding="utf-8"))
    except yaml.YAMLError as exc:
        raise ConfigurationError(f"Configuration is not valid YAML: {config_path}") from exc
    if not isinstance(raw, dict):
        raise ConfigurationError("Configuration root must be a mapping")

    root = project_root_from(config_path)
    dataset = _mapping(raw, "dataset")
    audio = _mapping(raw, "audio")
    encoder = _mapping(raw, "encoder")
    runtime = _mapping(raw, "runtime")
    output = _mapping(raw, "output")

    sample_rate = _positive_int(audio, "sample_rate")
    duration = _positive_float(audio, "segment_duration_seconds")
    overlap = _non_negative_float(audio, "segment_overlap_seconds")
    if overlap >= duration:
        raise ConfigurationError("segment_overlap_seconds must be smaller than segment_duration_seconds")

    channels = _choice(audio, "channels", _CHANNELS)
    incomplete = _choice(audio, "incomplete_window", _INCOMPLETE)
    min_duration = _positive_float(audio, "min_duration_seconds")
    max_duration = _positive_float(audio, "max_duration_seconds")
    if min_duration > max_duration:
        raise ConfigurationError("min_duration_seconds cannot exceed max_duration_seconds")

    device = _choice(runtime, "device", _DEVICES)
    log_level = str(runtime.get("log_level", "")).upper()
    if log_level not in _LOG_LEVELS:
        raise ConfigurationError(f"log_level must be one of {sorted(_LOG_LEVELS)}")

    pooling = _choice(encoder, "pooling", _POOLING)
    batch_size = _positive_int(runtime, "batch_size")

    return ExperimentConfig(
        dataset=DatasetConfig(
            manifest_path=_resolve(root, _required_str(dataset, "manifest_path")),
            audio_root=_resolve(root, _required_str(dataset, "audio_root")),
        ),
        audio=AudioConfig(
            sample_rate=sample_rate,
            channels=channels,
            segment_duration_seconds=duration,
            segment_overlap_seconds=overlap,
            incomplete_window=incomplete,
            min_duration_seconds=min_duration,
            max_duration_seconds=max_duration,
        ),
        encoder=EncoderConfig(
            name=_required_str(encoder, "name"),
            revision=_required_str(encoder, "revision"),
            trust_remote_code=bool(encoder.get("trust_remote_code", False)),
            pooling=pooling,
            local_files_only=bool(encoder.get("local_files_only", False)),
        ),
        runtime=RuntimeConfig(
            batch_size=batch_size,
            device=device,
            seed=_int(runtime, "seed"),
            log_level=log_level,
        ),
        output=OutputConfig(directory=_resolve(root, _required_str(output, "directory"))),
        source_path=config_path.resolve(),
        project_root=root,
    )


def _mapping(raw: dict[str, Any], key: str) -> dict[str, Any]:
    value = raw.get(key)
    if not isinstance(value, dict):
        raise ConfigurationError(f"Configuration section {key!r} must be a mapping")
    return value


def _required_str(section: dict[str, Any], key: str) -> str:
    value = section.get(key)
    if not isinstance(value, str) or not value.strip():
        raise ConfigurationError(f"{key} must be a non-empty string")
    return value.strip()


def _choice(section: dict[str, Any], key: str, allowed: set[str]) -> str:
    value = _required_str(section, key).lower()
    if value not in allowed:
        raise ConfigurationError(f"{key} must be one of {sorted(allowed)}, got {value!r}")
    return value


def _int(section: dict[str, Any], key: str) -> int:
    value = section.get(key)
    if isinstance(value, bool) or not isinstance(value, int):
        raise ConfigurationError(f"{key} must be an integer")
    return value


def _positive_int(section: dict[str, Any], key: str) -> int:
    value = _int(section, key)
    if value < 1:
        raise ConfigurationError(f"{key} must be at least 1")
    return value


def _float(section: dict[str, Any], key: str) -> float:
    value = section.get(key)
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ConfigurationError(f"{key} must be a number")
    return float(value)


def _positive_float(section: dict[str, Any], key: str) -> float:
    value = _float(section, key)
    if value <= 0:
        raise ConfigurationError(f"{key} must be positive")
    return value


def _non_negative_float(section: dict[str, Any], key: str) -> float:
    value = _float(section, key)
    if value < 0:
        raise ConfigurationError(f"{key} must be zero or positive")
    return value


def _resolve(root: Path, value: str) -> Path:
    path = Path(value)
    if path.is_absolute():
        return path
    return (root / path).resolve()
