"""Integrity checks for the frozen MagnaTagATune split, manifest, and cache."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

from music_intelligence.mtat_similarity.metadata import TripletRecord
from music_intelligence.mtat_similarity.split import SPLIT_NAMES, connected_components
from music_intelligence.utils.hashing import sha256_file


class SplitValidationError(RuntimeError):
    """Raised when the frozen split cannot be evaluated as recorded."""


def load_manifest_rows(manifest_path: Path) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    with manifest_path.open(encoding="utf-8") as handle:
        for line_number, line in enumerate(handle, start=1):
            if not line.strip():
                continue
            payload = json.loads(line)
            if not isinstance(payload, dict):
                raise SplitValidationError(f"Manifest line {line_number} is not an object")
            rows.append(payload)
    if not rows:
        raise SplitValidationError("Manifest is empty")
    return rows


def artist_name_from_manifest_row(row: dict[str, Any]) -> str:
    """Return the artist name. The original frozen manifest stored it as artist_id."""
    artist_name = row.get("artist_name")
    legacy_name = row.get("artist_id")
    if artist_name and legacy_name and str(artist_name) != str(legacy_name):
        raise SplitValidationError(
            f"Manifest clip {row.get('track_id')} has conflicting artist_name and artist_id"
        )
    value = artist_name if artist_name else legacy_name
    if not value:
        raise SplitValidationError(f"Manifest clip {row.get('track_id')} has no artist name")
    return str(value)


def classify_artist_names(names: tuple[str, str, str] | list[str]) -> str:
    unique = set(names)
    if len(names) != 3:
        raise SplitValidationError("Artist classification requires three clips")
    if len(unique) == 1:
        return "all_same_artist_name"
    if len(unique) == 3:
        return "all_distinct_artist_names"
    return "at_least_two_share_artist_name"


def _triplets_from_frozen(frozen: dict[str, Any]) -> list[TripletRecord]:
    rows = frozen.get("triplets")
    if not isinstance(rows, list) or not rows:
        raise SplitValidationError("Frozen split has no triplets")
    triplets: list[TripletRecord] = []
    seen: set[str] = set()
    for row in rows:
        triplet_id = str(row["triplet_id"])
        if triplet_id in seen:
            raise SplitValidationError(f"Duplicate triplet id {triplet_id}")
        seen.add(triplet_id)
        clip_ids = tuple(str(clip_id) for clip_id in row["clip_ids"])
        if len(clip_ids) != 3 or len(set(clip_ids)) != 3:
            raise SplitValidationError(
                f"Triplet {triplet_id} does not contain three distinct clips"
            )
        triplets.append(
            TripletRecord(
                triplet_id=triplet_id,
                clip_ids=clip_ids,  # type: ignore[arg-type]
                votes=tuple(int(vote) for vote in row["votes"]),  # type: ignore[arg-type]
                source_rows=int(row["source_rows"]),
            )
        )
    return triplets


def validate_frozen_split(
    frozen: dict[str, Any],
    *,
    comparisons_path: Path,
    clip_info_path: Path,
    manifest_path: Path,
    cache_clip_ids: list[str] | None = None,
) -> dict[str, Any]:
    if not frozen.get("frozen_before_scoring"):
        raise SplitValidationError("Split file is not marked as frozen before scoring")
    if not comparisons_path.is_file() or not clip_info_path.is_file():
        raise SplitValidationError("Metadata files required to verify the frozen split are missing")
    if sha256_file(comparisons_path) != frozen.get("comparisons_sha256"):
        raise SplitValidationError(
            "comparisons_final.csv checksum does not match the frozen split. "
            "The split was not regenerated."
        )
    if sha256_file(clip_info_path) != frozen.get("clip_info_sha256"):
        raise SplitValidationError(
            "clip_info_final.csv checksum does not match the frozen split. "
            "The split was not regenerated."
        )

    split_info = frozen.get("split")
    if not isinstance(split_info, dict):
        raise SplitValidationError("Frozen split is missing the split summary")
    clip_split = frozen.get("clip_split")
    triplet_split = frozen.get("triplet_split")
    component_split = split_info.get("component_split")
    if not isinstance(clip_split, dict) or not isinstance(triplet_split, dict):
        raise SplitValidationError("Frozen split is missing clip or triplet assignments")
    if not isinstance(component_split, dict):
        raise SplitValidationError("Frozen split is missing component assignments")

    unexpected_splits = sorted(
        {
            str(name)
            for name in list(clip_split.values())
            + list(triplet_split.values())
            + list(component_split.values())
            if str(name) not in SPLIT_NAMES
        }
    )
    if unexpected_splits:
        raise SplitValidationError(f"Unexpected split names: {unexpected_splits}")
    missing_splits = [name for name in SPLIT_NAMES if name not in set(clip_split.values())]
    if missing_splits:
        raise SplitValidationError(f"Frozen split is missing partitions: {missing_splits}")

    triplets = _triplets_from_frozen(frozen)
    triplet_ids = [triplet.triplet_id for triplet in triplets]
    if set(triplet_split) != set(triplet_ids):
        missing = sorted(set(triplet_ids) - set(triplet_split))
        extra = sorted(set(triplet_split) - set(triplet_ids))
        raise SplitValidationError(
            f"Triplet assignment mismatch. missing={missing[:8]} extra={extra[:8]}"
        )

    clip_ids = [clip_id for triplet in triplets for clip_id in triplet.clip_ids]
    expected_clips = set(clip_ids)
    if set(clip_split) != expected_clips:
        raise SplitValidationError("Clip assignments do not cover exactly the triplet clips")

    seen_clip_split: dict[str, str] = {}
    for triplet, row in zip(triplets, frozen["triplets"], strict=True):
        assigned = str(triplet_split[triplet.triplet_id])
        if str(row.get("split")) != assigned:
            raise SplitValidationError(
                f"Triplet {triplet.triplet_id} split field disagrees with triplet_split"
            )
        clip_partitions = {str(clip_split[clip_id]) for clip_id in triplet.clip_ids}
        if clip_partitions != {assigned}:
            raise SplitValidationError(
                "Triplet "
                f"{triplet.triplet_id} clips are not in one split: {sorted(clip_partitions)}"
            )
        for clip_id in triplet.clip_ids:
            previous = seen_clip_split.get(clip_id)
            if previous is not None and previous != str(clip_split[clip_id]):
                raise SplitValidationError(f"Clip {clip_id} is assigned to two splits")
            seen_clip_split[clip_id] = str(clip_split[clip_id])

    components = connected_components(triplets)
    expected_components = {members[0]: members for members in components}
    if set(component_split) != set(expected_components):
        raise SplitValidationError("Component assignments do not match the triplet graph")
    if int(split_info.get("n_components", -1)) != len(components):
        raise SplitValidationError("Frozen component count does not match the triplet graph")
    for component_id, members in expected_components.items():
        recorded = str(component_split[component_id])
        member_splits = {str(clip_split[clip_id]) for clip_id in members}
        if member_splits != {recorded}:
            raise SplitValidationError(
                f"Component {component_id} has inconsistent clip partitions {sorted(member_splits)}"
            )

    manifest_rows = load_manifest_rows(manifest_path)
    manifest_ids: list[str] = []
    audio_paths: dict[str, str] = {}
    artist_names: dict[str, str] = {}
    for row in manifest_rows:
        clip_id = str(row.get("track_id", ""))
        if not clip_id:
            raise SplitValidationError("Manifest row is missing track_id")
        if clip_id in audio_paths:
            raise SplitValidationError(f"Manifest repeats clip id {clip_id}")
        manifest_ids.append(clip_id)
        audio_paths[clip_id] = str(row.get("audio_path", ""))
        artist_names[clip_id] = artist_name_from_manifest_row(row)
        if str(row.get("split")) != str(clip_split.get(clip_id)):
            raise SplitValidationError(
                f"Manifest split disagrees with the frozen split for {clip_id}"
            )
    if set(manifest_ids) != expected_clips:
        raise SplitValidationError("Manifest and split do not refer to the same clip set")

    if cache_clip_ids is not None:
        cache_set = set(cache_clip_ids)
        if len(cache_clip_ids) != len(cache_set):
            raise SplitValidationError("Cache clip ids are not unique")
        missing_cache = sorted(expected_clips - cache_set)
        extra_cache = sorted(cache_set - expected_clips)
        if missing_cache:
            raise SplitValidationError(f"Cache is missing clips: {missing_cache[:8]}")
        if extra_cache:
            raise SplitValidationError(f"Cache has unexpected clips: {extra_cache[:8]}")

    clip_to_component = {
        clip_id: members[0] for members in components for clip_id in members
    }
    return {
        "triplets": triplets,
        "clip_ids": sorted(expected_clips),
        "audio_paths": audio_paths,
        "artist_names": artist_names,
        "clip_to_component": clip_to_component,
        "component_ids_by_split": {
            name: sorted(
                component_id
                for component_id, split_name in component_split.items()
                if str(split_name) == name
            )
            for name in SPLIT_NAMES
        },
    }
