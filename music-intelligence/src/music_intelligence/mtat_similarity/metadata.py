"""Validate and aggregate the MagnaTagATune odd-one-out similarity tables."""

from __future__ import annotations

import csv
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path
from typing import Any

COMPARISON_FIELDS = (
    "clip1_id",
    "clip2_id",
    "clip3_id",
    "clip1_numvotes",
    "clip2_numvotes",
    "clip3_numvotes",
    "clip1_mp3_path",
    "clip2_mp3_path",
    "clip3_mp3_path",
)
CLIP_INFO_FIELDS = (
    "clip_id",
    "track_number",
    "title",
    "artist",
    "album",
    "url",
    "segmentStart",
    "segmentEnd",
    "original_url",
    "mp3_path",
)


class MetadataValidationError(ValueError):
    """Raised when the similarity tables cannot support the experiment."""


@dataclass(frozen=True)
class ClipRecord:
    clip_id: str
    mp3_path: str
    artist: str
    title: str
    album: str
    segment_start: int
    segment_end: int


@dataclass(frozen=True)
class TripletRecord:
    triplet_id: str
    clip_ids: tuple[str, str, str]
    votes: tuple[int, int, int]
    source_rows: int

    @property
    def total_votes(self) -> int:
        return int(sum(self.votes))

    @property
    def majority_clip_id(self) -> str | None:
        top = max(self.votes)
        winners = [
            clip_id for clip_id, vote in zip(self.clip_ids, self.votes, strict=True) if vote == top
        ]
        if len(winners) != 1:
            return None
        return winners[0]


def _clean(value: str) -> str:
    return value.strip().strip('"')


def _read_tsv(path: Path) -> list[dict[str, str]]:
    with path.open(encoding="utf-8", newline="") as handle:
        return list(csv.DictReader(handle, delimiter="\t"))


def load_clip_info(path: Path) -> dict[str, ClipRecord]:
    rows = _read_tsv(path)
    if not rows:
        raise MetadataValidationError("clip_info_final.csv is empty")
    missing = [field for field in CLIP_INFO_FIELDS if field not in rows[0]]
    if missing:
        raise MetadataValidationError(f"clip_info_final.csv is missing fields: {missing}")
    records: dict[str, ClipRecord] = {}
    for row in rows:
        clip_id = _clean(row["clip_id"])
        if clip_id in records:
            raise MetadataValidationError(f"Duplicate clip_id in clip_info: {clip_id}")
        records[clip_id] = ClipRecord(
            clip_id=clip_id,
            mp3_path=_clean(row["mp3_path"]),
            artist=_clean(row["artist"]),
            title=_clean(row["title"]),
            album=_clean(row["album"]),
            segment_start=int(float(_clean(row["segmentStart"]))),
            segment_end=int(float(_clean(row["segmentEnd"]))),
        )
    return records


def load_comparison_rows(path: Path) -> list[dict[str, str]]:
    rows = _read_tsv(path)
    if not rows:
        raise MetadataValidationError("comparisons_final.csv is empty")
    missing = [field for field in COMPARISON_FIELDS if field not in rows[0]]
    if missing:
        raise MetadataValidationError(f"comparisons_final.csv is missing fields: {missing}")
    return rows


def aggregate_triplets(rows: list[dict[str, str]]) -> list[TripletRecord]:
    votes: dict[tuple[str, str, str], Counter[str]] = defaultdict(Counter)
    source_rows: Counter[tuple[str, str, str]] = Counter()
    for index, row in enumerate(rows, start=1):
        clip_ids = tuple(_clean(row[f"clip{i}_id"]) for i in (1, 2, 3))
        if len(set(clip_ids)) != 3:
            raise MetadataValidationError(f"Row {index} repeats a clip id")
        try:
            row_votes = tuple(int(_clean(row[f"clip{i}_numvotes"])) for i in (1, 2, 3))
        except ValueError as exc:
            raise MetadataValidationError(f"Row {index} has non-integer votes") from exc
        if any(vote < 0 for vote in row_votes):
            raise MetadataValidationError(f"Row {index} has a negative vote count")
        if sum(row_votes) == 0:
            raise MetadataValidationError(f"Row {index} has zero votes")
        key = tuple(sorted(clip_ids))
        source_rows[key] += 1
        for clip_id, vote in zip(clip_ids, row_votes, strict=True):
            votes[key][clip_id] += vote
    triplets: list[TripletRecord] = []
    for key in sorted(votes):
        ordered = tuple(sorted(key))
        triplets.append(
            TripletRecord(
                triplet_id="-".join(ordered),
                clip_ids=ordered,  # type: ignore[arg-type]
                votes=tuple(votes[key][clip_id] for clip_id in ordered),  # type: ignore[arg-type]
                source_rows=int(source_rows[key]),
            )
        )
    return triplets


def validate_similarity_tables(
    comparisons_path: Path,
    clip_info_path: Path,
) -> dict[str, Any]:
    """Check clip mapping, votes, and artist names before any audio download."""
    clip_info = load_clip_info(clip_info_path)
    rows = load_comparison_rows(comparisons_path)
    triplets = aggregate_triplets(rows)

    missing_ids: list[str] = []
    path_mismatches: list[str] = []
    clips: dict[str, ClipRecord] = {}
    for row in rows:
        for index in (1, 2, 3):
            clip_id = _clean(row[f"clip{index}_id"])
            path = _clean(row[f"clip{index}_mp3_path"])
            record = clip_info.get(clip_id)
            if record is None:
                missing_ids.append(clip_id)
                continue
            if record.mp3_path != path:
                path_mismatches.append(clip_id)
            if not record.mp3_path:
                raise MetadataValidationError(f"Similarity clip {clip_id} has an empty mp3_path")
            clips[clip_id] = record

    if missing_ids:
        raise MetadataValidationError(
            f"Similarity clip ids missing from clip_info: {sorted(set(missing_ids))[:8]}"
        )
    if path_mismatches:
        raise MetadataValidationError(
            f"Similarity clip paths disagree with clip_info: {sorted(set(path_mismatches))[:8]}"
        )

    empty_artists = [clip_id for clip_id, record in clips.items() if not record.artist]
    casefold_groups: dict[str, set[str]] = defaultdict(set)
    for record in clips.values():
        casefold_groups[record.artist.casefold()].add(record.artist)
    collisions = {key: sorted(values) for key, values in casefold_groups.items() if len(values) > 1}
    durations = Counter(record.segment_end - record.segment_start for record in clips.values())
    same_artist_triplets = 0
    for triplet in triplets:
        artists = {clips[clip_id].artist for clip_id in triplet.clip_ids}
        if len(artists) == 1:
            same_artist_triplets += 1

    artist_ids_reliable = not empty_artists and not collisions
    report = {
        "comparison_rows": len(rows),
        "unique_triplets": len(triplets),
        "unique_clips": len(clips),
        "total_votes": int(sum(triplet.total_votes for triplet in triplets)),
        "row_majority_ties": sum(
            1
            for row in rows
            if [int(_clean(row[f"clip{i}_numvotes"])) for i in (1, 2, 3)].count(
                max(int(_clean(row[f"clip{i}_numvotes"])) for i in (1, 2, 3))
            )
            != 1
        ),
        "aggregated_majority_ties": sum(
            1 for triplet in triplets if triplet.majority_clip_id is None
        ),
        "missing_clip_ids": 0,
        "path_mismatches": 0,
        "empty_artist_clips": len(empty_artists),
        "artist_name_casefold_collisions": len(collisions),
        "unique_artist_names": len({record.artist for record in clips.values()}),
        "artist_id_field_present": False,
        "artist_names_reliable": artist_ids_reliable,
        "same_artist_triplets": same_artist_triplets,
        "segment_duration_counts": {str(key): int(value) for key, value in durations.items()},
        "clips": clips,
        "triplets": triplets,
    }
    if empty_artists:
        report["artist_reliability_note"] = (
            "One or more similarity clips have an empty artist name."
        )
    elif collisions:
        report["artist_reliability_note"] = "Artist names collide after case folding."
    else:
        report["artist_reliability_note"] = (
            "clip_info_final.csv has no artist_id field. Artist names are complete for every "
            "similarity clip and unique under case folding, so name strings are used "
            "as artist labels."
        )
    return report
