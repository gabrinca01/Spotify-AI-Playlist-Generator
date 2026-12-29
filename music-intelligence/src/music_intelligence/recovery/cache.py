"""Save and reload frame-level and pooled baseline representations."""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import numpy as np

from music_intelligence.recovery.metrics import mean_pool_frames

FRAMES_NAME = "frames.npz"
POOLED_NAME = "pooled.npz"
METADATA_NAME = "metadata.json"
SEGMENTS_NAME = "segments.jsonl"


@dataclass(frozen=True)
class BaselineCache:
    directory: Path
    frames: np.ndarray
    pooled: np.ndarray
    metadata: dict[str, Any]
    segments: list[dict[str, Any]]

    @property
    def track_ids(self) -> list[str]:
        return [str(row["track_id"]) for row in self.segments]

    @property
    def segment_ids(self) -> list[str]:
        return [str(row["segment_id"]) for row in self.segments]


def save_cache(
    directory: Path,
    *,
    frames: np.ndarray,
    pooled: np.ndarray,
    metadata: dict[str, Any],
    segments: list[dict[str, Any]],
) -> None:
    directory.mkdir(parents=True, exist_ok=True)
    np.savez_compressed(directory / FRAMES_NAME, frames=np.asarray(frames, dtype=np.float32))
    np.savez_compressed(directory / POOLED_NAME, pooled=np.asarray(pooled, dtype=np.float32))
    (directory / METADATA_NAME).write_text(
        json.dumps(metadata, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    with (directory / SEGMENTS_NAME).open("w", encoding="utf-8") as handle:
        for row in segments:
            handle.write(json.dumps(row, sort_keys=True) + "\n")


def load_cache(directory: Path) -> BaselineCache:
    frames_path = directory / FRAMES_NAME
    pooled_path = directory / POOLED_NAME
    metadata_path = directory / METADATA_NAME
    segments_path = directory / SEGMENTS_NAME
    for path in (frames_path, pooled_path, metadata_path, segments_path):
        if not path.is_file():
            raise FileNotFoundError(f"Missing cache file: {path}")
    with np.load(frames_path, allow_pickle=False) as payload:
        frames = np.asarray(payload["frames"], dtype=np.float32)
    with np.load(pooled_path, allow_pickle=False) as payload:
        pooled = np.asarray(payload["pooled"], dtype=np.float32)
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    segments = [
        json.loads(line)
        for line in segments_path.read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]
    return BaselineCache(
        directory=directory,
        frames=frames,
        pooled=pooled,
        metadata=metadata,
        segments=segments,
    )


def repool_cache(cache: BaselineCache) -> np.ndarray:
    """Rebuild mean-pooled vectors from saved frames without another encoder run."""
    n_segments, n_layers = cache.frames.shape[:2]
    pooled = np.empty((n_segments, n_layers, cache.frames.shape[-1]), dtype=np.float32)
    for segment_idx in range(n_segments):
        for layer_idx in range(n_layers):
            pooled[segment_idx, layer_idx] = mean_pool_frames(cache.frames[segment_idx, layer_idx])
    return pooled
