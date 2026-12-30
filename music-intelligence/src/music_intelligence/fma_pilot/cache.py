"""Validate an FMA pilot embedding cache before evaluation."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import numpy as np

EXPECTED_EXCERPTS_PER_TRACK = 3
EXPECTED_LAYERS = 13
EXPECTED_DIM = 768
EXPECTED_TRACKS = 40


class CacheValidationError(ValueError):
    """Raised when the FMA pilot cache is incomplete or inconsistent."""


def load_segments(cache_dir: Path) -> list[dict[str, Any]]:
    path = cache_dir / "segments.jsonl"
    if not path.is_file():
        raise CacheValidationError(f"Missing segment metadata: {path}")
    return [
        json.loads(line)
        for line in path.read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]


def load_pooled(cache_dir: Path) -> np.ndarray:
    path = cache_dir / "pooled.npz"
    if not path.is_file():
        raise CacheValidationError(f"Missing pooled embeddings: {path}")
    with np.load(path, allow_pickle=False) as payload:
        if "pooled" not in payload:
            raise CacheValidationError(f"{path} does not contain a pooled array")
        return np.asarray(payload["pooled"], dtype=np.float32)


def validate_pilot_cache(
    cache_dir: Path,
    subset: dict[str, Any],
    *,
    expected_excerpts: int = EXPECTED_EXCERPTS_PER_TRACK,
    expected_layers: int = EXPECTED_LAYERS,
    expected_dim: int = EXPECTED_DIM,
) -> dict[str, Any]:
    """Fail unless every selected track has a complete, aligned cache."""
    tracks = list(subset.get("tracks") or [])
    if not tracks:
        raise CacheValidationError("Subset contains no tracks")
    subset_by_id = {str(track["track_id"]): track for track in tracks}
    if len(subset_by_id) != len(tracks):
        raise CacheValidationError("Subset track IDs are not unique")

    pooled = load_pooled(cache_dir)
    segments = load_segments(cache_dir)
    if pooled.ndim != 3:
        raise CacheValidationError(
            f"Pooled embeddings must have shape (n_segments, n_layers, dim), found {pooled.shape}"
        )
    n_segments, n_layers, dim = pooled.shape
    if n_layers != expected_layers or dim != expected_dim:
        raise CacheValidationError(
            f"Expected {expected_layers} layers and {expected_dim} dimensions, "
            f"found pooled shape {pooled.shape}"
        )
    if n_segments != len(segments):
        raise CacheValidationError(
            f"Pooled rows ({n_segments}) do not align with segment metadata ({len(segments)})"
        )

    metadata_path = cache_dir / "metadata.json"
    skipped: list[Any] = []
    if metadata_path.is_file():
        metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
        skipped = list(metadata.get("skipped") or [])
        if skipped:
            skipped_ids = [row.get("track_id") for row in skipped]
            raise CacheValidationError(
                "Cache extraction skipped tracks and cannot be evaluated as the "
                f"full pilot: {skipped_ids}"
            )
        shapes = metadata.get("shapes") or {}
        pooled_shape = shapes.get("pooled")
        if pooled_shape is not None and list(pooled_shape) != list(pooled.shape):
            raise CacheValidationError(
                f"metadata pooled shape {pooled_shape} does not match array {list(pooled.shape)}"
            )

    frames_path = cache_dir / "frames.npz"
    if frames_path.is_file():
        with np.load(frames_path, allow_pickle=False) as payload:
            if "frames" not in payload:
                raise CacheValidationError(f"{frames_path} does not contain a frames array")
            frames = payload["frames"]
            if frames.shape[0] != n_segments:
                raise CacheValidationError(
                    f"frames rows ({frames.shape[0]}) do not align with pooled rows ({n_segments})"
                )
            if frames.shape[1] != expected_layers or frames.shape[-1] != expected_dim:
                raise CacheValidationError(
                    f"Expected frames with {expected_layers} layers and {expected_dim} "
                    f"dimensions, found {frames.shape}"
                )

    by_track: dict[str, list[dict[str, Any]]] = {}
    for idx, row in enumerate(segments):
        track_id = str(row.get("track_id", ""))
        if track_id not in subset_by_id:
            raise CacheValidationError(
                f"Segment {idx} maps to unknown track ID {track_id!r}"
            )
        by_track.setdefault(track_id, []).append(row)

    missing_tracks = [track_id for track_id in subset_by_id if track_id not in by_track]
    if missing_tracks:
        raise CacheValidationError(
            "Cache is missing selected tracks and cannot be evaluated as the full "
            f"pilot: {missing_tracks}"
        )

    excerpt_counts = {track_id: len(rows) for track_id, rows in by_track.items()}
    unequal = {
        track_id: count
        for track_id, count in excerpt_counts.items()
        if count != expected_excerpts
    }
    if unequal:
        raise CacheValidationError(
            f"Every selected track must have {expected_excerpts} excerpts. "
            f"Found unequal or missing counts: {unequal}"
        )

    for track_id, rows in by_track.items():
        segment_ids = [str(row.get("segment_id", "")) for row in rows]
        if any(not segment_id for segment_id in segment_ids):
            raise CacheValidationError(f"Track {track_id} has an empty segment ID")
        if len(set(segment_ids)) != len(segment_ids):
            raise CacheValidationError(
                f"Track {track_id} has duplicate segment IDs: {segment_ids}"
            )
        subset_track = subset_by_id[track_id]
        expected_artist = str(subset_track["artist_id"])
        expected_genre = str(subset_track["genre_top"])
        expected_license = str(subset_track["license"])
        expected_split = str(subset_track["pilot_split"])
        artists = {str(row.get("artist_id", "")) for row in rows}
        genres = {str(row.get("genre_top", "")) for row in rows}
        licenses = {str(row.get("license", "")) for row in rows}
        splits = {str(row.get("pilot_split", "")) for row in rows}
        if artists != {expected_artist}:
            raise CacheValidationError(
                f"Track {track_id} artist metadata is inconsistent: {sorted(artists)}"
            )
        if genres != {expected_genre}:
            raise CacheValidationError(
                f"Track {track_id} genre metadata is inconsistent: {sorted(genres)}"
            )
        if licenses != {expected_license}:
            raise CacheValidationError(
                f"Track {track_id} license metadata is inconsistent: {sorted(licenses)}"
            )
        if splits != {expected_split}:
            raise CacheValidationError(
                f"Track {track_id} split metadata is inconsistent: {sorted(splits)}"
            )

    return {
        "n_tracks": len(subset_by_id),
        "n_segments": n_segments,
        "n_excerpts_per_track": expected_excerpts,
        "n_layers": n_layers,
        "vector_dim": dim,
        "skipped": skipped,
        "complete": True,
    }
