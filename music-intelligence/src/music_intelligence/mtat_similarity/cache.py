"""Validate and atomically write the MagnaTagATune pooled embedding cache."""

from __future__ import annotations

import json
import os
from pathlib import Path
from typing import Any

import numpy as np

from music_intelligence.mtat_similarity.windows import window_declaration
from music_intelligence.recovery.extract import DEFAULT_MODEL_ID, DEFAULT_REVISION
from music_intelligence.recovery.segments import HIDDEN_SIZE, N_LAYERS
from music_intelligence.utils.hashing import sha256_file

POOLED_NAME = "pooled.npz"
METADATA_NAME = "metadata.json"
WINDOWS_NAME = "windows.jsonl"
SHA256_HEX_LENGTH = 64


class CacheValidationError(RuntimeError):
    """Raised when a pooled cache is missing, inconsistent, or incompatible."""


def clip_id_index(clip_ids: list[str]) -> dict[str, int]:
    """Map clip ids to rows. Duplicate or empty ids are rejected."""
    index: dict[str, int] = {}
    for position, clip_id in enumerate(clip_ids):
        if not clip_id:
            raise CacheValidationError("Cache contains an empty clip id")
        if clip_id in index:
            raise CacheValidationError(f"Cache contains duplicate clip id {clip_id}")
        index[clip_id] = position
    return index


def _require_sha256(value: Any, label: str) -> str:
    text = str(value)
    if len(text) != SHA256_HEX_LENGTH or any(char not in "0123456789abcdef" for char in text):
        raise CacheValidationError(f"{label} is not a SHA-256 hex digest")
    return text


def validate_pooled_arrays(
    clip_ids: list[str],
    pooled: np.ndarray,
    expected_clip_ids: list[str],
) -> dict[str, int]:
    expected = [str(clip_id) for clip_id in expected_clip_ids]
    if len(expected) != len(set(expected)):
        raise CacheValidationError("Expected clip ids are not unique")
    if any(not clip_id for clip_id in expected):
        raise CacheValidationError("Expected clip ids contain an empty id")
    index = clip_id_index(clip_ids)
    missing = sorted(set(expected) - set(index))
    extra = sorted(set(index) - set(expected))
    if missing:
        raise CacheValidationError(f"Cache is missing clip ids: {missing[:8]}")
    if extra:
        raise CacheValidationError(f"Cache has unexpected clip ids: {extra[:8]}")
    if pooled.ndim != 3:
        raise CacheValidationError(f"Pooled cache must be 3-d, got shape {pooled.shape}")
    expected_shape = (len(expected), N_LAYERS, HIDDEN_SIZE)
    if tuple(pooled.shape) != expected_shape:
        raise CacheValidationError(
            f"Pooled cache shape {tuple(pooled.shape)} does not match {expected_shape}"
        )
    if not np.issubdtype(pooled.dtype, np.number):
        raise CacheValidationError(f"Pooled cache dtype {pooled.dtype} is not numeric")
    numeric = np.asarray(pooled, dtype=np.float64)
    if not np.isfinite(numeric).all():
        raise CacheValidationError("Pooled cache contains NaN or infinite values")
    norms = np.linalg.norm(numeric, axis=2)
    if np.any(norms == 0.0):
        raise CacheValidationError("Pooled cache contains a zero vector")
    return index


def validate_cache_metadata(
    metadata: dict[str, Any],
    expected_clip_ids: list[str],
    *,
    audio_root: Path | None = None,
    audio_paths: dict[str, str] | None = None,
) -> None:
    required = (
        "model_id",
        "revision",
        "windowing",
        "n_clips",
        "pooled_shape",
        "audio",
    )
    missing = [key for key in required if key not in metadata]
    if missing:
        raise CacheValidationError(f"Cache metadata is missing fields: {missing}")
    if metadata["model_id"] != DEFAULT_MODEL_ID:
        raise CacheValidationError(
            f"Cache model_id {metadata['model_id']!r} does not match {DEFAULT_MODEL_ID}"
        )
    if metadata["revision"] != DEFAULT_REVISION:
        raise CacheValidationError(
            f"Cache revision {metadata['revision']!r} does not match {DEFAULT_REVISION}"
        )
    declared = window_declaration()
    windowing = metadata["windowing"]
    if not isinstance(windowing, dict):
        raise CacheValidationError("Cache metadata windowing must be an object")
    for key, value in declared.items():
        if windowing.get(key) != value:
            raise CacheValidationError(
                f"Cache windowing {key}={windowing.get(key)!r} does not match {value!r}"
            )
    expected = [str(clip_id) for clip_id in expected_clip_ids]
    if int(metadata["n_clips"]) != len(expected):
        raise CacheValidationError("Cache metadata n_clips does not match the expected clip count")
    shape = list(metadata["pooled_shape"])
    if shape != [len(expected), N_LAYERS, HIDDEN_SIZE]:
        raise CacheValidationError(f"Cache metadata pooled_shape {shape} is incompatible")
    if "n_layers" in metadata and int(metadata["n_layers"]) != N_LAYERS:
        raise CacheValidationError("Cache metadata n_layers is incompatible")
    if "embedding_dim" in metadata and int(metadata["embedding_dim"]) != HIDDEN_SIZE:
        raise CacheValidationError("Cache metadata embedding_dim is incompatible")
    audio_rows = metadata["audio"]
    if not isinstance(audio_rows, list):
        raise CacheValidationError("Cache metadata audio must be a list")
    checksums: dict[str, str] = {}
    for row in audio_rows:
        if not isinstance(row, dict) or "clip_id" not in row:
            raise CacheValidationError("Cache metadata audio row is missing clip_id")
        clip_id = str(row["clip_id"])
        if not clip_id:
            raise CacheValidationError("Cache metadata contains an empty clip id")
        if clip_id in checksums:
            raise CacheValidationError(f"Cache metadata repeats clip id {clip_id}")
        checksums[clip_id] = _require_sha256(row.get("sha256"), f"Audio checksum for {clip_id}")
    missing_audio = sorted(set(expected) - set(checksums))
    extra_audio = sorted(set(checksums) - set(expected))
    if missing_audio:
        raise CacheValidationError(f"Cache metadata is missing clips: {missing_audio[:8]}")
    if extra_audio:
        raise CacheValidationError(f"Cache metadata has unexpected clips: {extra_audio[:8]}")
    if audio_root is None:
        return
    if audio_paths is None:
        raise CacheValidationError("Audio checksum verification requires clip audio paths")
    for clip_id in expected:
        relative = audio_paths.get(clip_id)
        if not relative:
            raise CacheValidationError(f"No audio path recorded for clip {clip_id}")
        path = audio_root / relative
        if not path.is_file():
            raise CacheValidationError(f"Audio file is missing for clip {clip_id}")
        actual = sha256_file(path)
        if actual != checksums[clip_id]:
            raise CacheValidationError(f"Audio checksum mismatch for clip {clip_id}")


def load_cache_arrays(cache_dir: Path) -> tuple[list[str], np.ndarray]:
    pooled_path = cache_dir / POOLED_NAME
    if not pooled_path.is_file():
        raise CacheValidationError(f"Pooled cache is missing: {pooled_path}")
    payload = np.load(pooled_path, allow_pickle=False)
    if "clip_ids" not in payload or "pooled" not in payload:
        raise CacheValidationError("Pooled cache must contain clip_ids and pooled arrays")
    clip_ids = [str(value) for value in payload["clip_ids"].tolist()]
    pooled = np.asarray(payload["pooled"])
    return clip_ids, pooled


def load_cache_metadata(cache_dir: Path) -> dict[str, Any]:
    metadata_path = cache_dir / METADATA_NAME
    if not metadata_path.is_file():
        raise CacheValidationError(f"Cache metadata is missing: {metadata_path}")
    payload = json.loads(metadata_path.read_text(encoding="utf-8"))
    if not isinstance(payload, dict):
        raise CacheValidationError("Cache metadata must be a JSON object")
    return payload


def validate_similarity_cache(
    cache_dir: Path,
    expected_clip_ids: list[str],
    *,
    audio_root: Path | None = None,
    audio_paths: dict[str, str] | None = None,
) -> tuple[list[str], np.ndarray, dict[str, Any], dict[str, int]]:
    clip_ids, pooled = load_cache_arrays(cache_dir)
    metadata = load_cache_metadata(cache_dir)
    index = validate_pooled_arrays(clip_ids, pooled, expected_clip_ids)
    validate_cache_metadata(
        metadata,
        expected_clip_ids,
        audio_root=audio_root,
        audio_paths=audio_paths,
    )
    return clip_ids, np.asarray(pooled, dtype=np.float32), metadata, index


def _write_npz(path: Path, clip_ids: list[str], pooled: np.ndarray) -> None:
    with path.open("wb") as handle:
        np.savez_compressed(handle, clip_ids=np.asarray(clip_ids), pooled=pooled)
        handle.flush()
        os.fsync(handle.fileno())


def _write_text(path: Path, text: str) -> None:
    with path.open("w", encoding="utf-8", newline="\n") as handle:
        handle.write(text)
        handle.flush()
        os.fsync(handle.fileno())


def _cleanup(paths: list[Path]) -> None:
    for path in paths:
        if path.exists():
            path.unlink()


def write_similarity_cache(
    cache_dir: Path,
    *,
    clip_ids: list[str],
    pooled: np.ndarray,
    metadata: dict[str, Any],
    window_rows: list[dict[str, Any]],
    expected_clip_ids: list[str],
) -> dict[str, Any]:
    """Write a validated cache through temporary files, then replace the finals."""
    cache_dir.mkdir(parents=True, exist_ok=True)
    temporary = [
        cache_dir / f".{POOLED_NAME}.partial",
        cache_dir / f".{METADATA_NAME}.partial",
        cache_dir / f".{WINDOWS_NAME}.partial",
    ]
    pooled_tmp, metadata_tmp, windows_tmp = temporary
    try:
        _write_npz(pooled_tmp, clip_ids, pooled)
        _write_text(metadata_tmp, json.dumps(metadata, indent=2) + "\n")
        windows_text = "".join(json.dumps(row) + "\n" for row in window_rows)
        _write_text(windows_tmp, windows_text)
        loaded_ids, loaded_pooled = load_cache_arrays_from_path(pooled_tmp)
        loaded_metadata = json.loads(metadata_tmp.read_text(encoding="utf-8"))
        validate_pooled_arrays(loaded_ids, loaded_pooled, expected_clip_ids)
        validate_cache_metadata(loaded_metadata, expected_clip_ids)
        os.replace(pooled_tmp, cache_dir / POOLED_NAME)
        os.replace(windows_tmp, cache_dir / WINDOWS_NAME)
        os.replace(metadata_tmp, cache_dir / METADATA_NAME)
    finally:
        _cleanup(temporary)
    return metadata


def load_cache_arrays_from_path(pooled_path: Path) -> tuple[list[str], np.ndarray]:
    payload = np.load(pooled_path, allow_pickle=False)
    if "clip_ids" not in payload or "pooled" not in payload:
        raise CacheValidationError("Pooled cache must contain clip_ids and pooled arrays")
    clip_ids = [str(value) for value in payload["clip_ids"].tolist()]
    pooled = np.asarray(payload["pooled"])
    return clip_ids, pooled
