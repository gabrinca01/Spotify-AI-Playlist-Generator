"""Build the MagnaTagATune similarity manifest, frozen split, and evaluation."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

from music_intelligence.mtat_similarity.extract import load_pooled_cache
from music_intelligence.mtat_similarity.metadata import (
    ClipRecord,
    TripletRecord,
    validate_similarity_tables,
)
from music_intelligence.mtat_similarity.score import (
    accuracy_from_rows,
    component_bootstrap_interval,
    human_agreement,
    score_triplets,
    select_layer,
)
from music_intelligence.mtat_similarity.split import (
    SPLIT_SEED,
    assert_clip_disjoint,
    assign_component_splits,
)
from music_intelligence.mtat_similarity.windows import window_declaration
from music_intelligence.utils.hashing import sha256_file

AUDIO_LICENSE_NOTE = (
    "User decision: non-commercial research use, citing the 2009 TagATune announcement "
    "that describes the dataset and audio as CC BY-NC-SA 3.0. The City University host "
    "does not restate a license. This record is not a commercial-rights claim."
)
METADATA_LICENSE_NOTE = (
    "Similarity and clip metadata were downloaded from the City University MagnaTagATune "
    "directory. Those files contain no license field."
)


def _json_ready(value: Any) -> Any:
    if isinstance(value, dict):
        return {
            str(key): _json_ready(item)
            for key, item in value.items()
            if key not in {"clips", "triplets"}
        }
    if isinstance(value, list | tuple):
        return [_json_ready(item) for item in value]
    return value


def write_json(path: Path, payload: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(payload, indent=2), encoding="utf-8")


def build_manifest_and_split(
    *,
    comparisons_path: Path,
    clip_info_path: Path,
    manifest_path: Path,
    split_path: Path,
    audio_root: Path | None = None,
) -> dict[str, Any]:
    report = validate_similarity_tables(comparisons_path, clip_info_path)
    clips: dict[str, ClipRecord] = report["clips"]
    triplets: list[TripletRecord] = report["triplets"]
    split = assign_component_splits(triplets, seed=SPLIT_SEED)
    assert_clip_disjoint(split, triplets)

    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    with manifest_path.open("w", encoding="utf-8") as handle:
        for clip_id in sorted(clips, key=lambda value: int(value)):
            record = clips[clip_id]
            audio_available = bool(audio_root and (audio_root / record.mp3_path).is_file())
            row = {
                "track_id": clip_id,
                "dataset": "magnatagatune-similarity",
                "audio_path": record.mp3_path,
                "audio_license": "CC BY-NC-SA 3.0 (user-cited 2009 announcement; host silent)",
                "metadata_license": "unspecified by host files",
                "source_url": "https://mirg.city.ac.uk/datasets/magnatagatune/",
                "split": split["clip_split"][clip_id],
                "audio_available": audio_available,
                "artist_id": record.artist,
                "annotations": {
                    "title": record.title,
                    "album": record.album,
                    "segment_start": record.segment_start,
                    "segment_end": record.segment_end,
                },
                "notes": AUDIO_LICENSE_NOTE,
            }
            handle.write(json.dumps(row) + "\n")

    split_payload = {
        "frozen_before_scoring": True,
        "comparisons_sha256": sha256_file(comparisons_path),
        "clip_info_sha256": sha256_file(clip_info_path),
        "windowing": window_declaration(),
        "audio_license_note": AUDIO_LICENSE_NOTE,
        "metadata_license_note": METADATA_LICENSE_NOTE,
        "validation": _json_ready(report),
        "split": {
            key: value
            for key, value in split.items()
            if key in {"seed", "fractions", "unit", "n_components", "counts", "component_split"}
        },
        "clip_split": split["clip_split"],
        "triplet_split": split["triplet_split"],
        "triplets": [
            {
                "triplet_id": triplet.triplet_id,
                "clip_ids": list(triplet.clip_ids),
                "votes": list(triplet.votes),
                "source_rows": triplet.source_rows,
                "majority_clip_id": triplet.majority_clip_id,
                "split": split["triplet_split"][triplet.triplet_id],
            }
            for triplet in triplets
        ],
    }
    write_json(split_path, split_payload)
    return split_payload


def _artist_subgroups(
    *,
    manifest_path: Path,
    triplets: list[TripletRecord],
    test_rows: list[dict[str, Any]],
    artist_names_reliable: bool,
) -> dict[str, Any]:
    if not artist_names_reliable:
        return {
            "reported": False,
            "reason": "Artist labels failed the reliability checks, so subgroups are omitted.",
        }
    artists = {}
    with manifest_path.open(encoding="utf-8") as handle:
        for line in handle:
            row = json.loads(line)
            artists[str(row["track_id"])] = str(row["artist_id"])
    same_artist = 0
    different_artist = 0
    for triplet in triplets:
        names = {artists[clip_id] for clip_id in triplet.clip_ids}
        if len(names) == 1:
            same_artist += 1
        else:
            different_artist += 1
    scored = [row for row in test_rows if row["correct"] is not None]
    different_rows = [
        row
        for row in scored
        if len({artists[clip_id] for clip_id in row["clip_ids"]}) > 1
    ]
    same_rows = [
        row
        for row in scored
        if len({artists[clip_id] for clip_id in row["clip_ids"]}) == 1
    ]
    return {
        "reported": True,
        "label_source": "clip_info artist name",
        "same_artist_triplets": same_artist,
        "different_artist_triplets": different_artist,
        "test_same_artist": accuracy_from_rows(same_rows) if same_rows else None,
        "test_different_artist": accuracy_from_rows(different_rows) if different_rows else None,
        "note": (
            "Every similarity triplet in this subset uses three distinct artist names, "
            "so there is no same-artist test subgroup to score."
            if same_artist == 0
            else "Same-artist and different-artist test triplets are scored separately."
        ),
    }


def evaluate_cached_similarity(
    *,
    split_path: Path,
    cache_dir: Path,
    output_path: Path,
    manifest_path: Path,
) -> dict[str, Any]:
    frozen = json.loads(split_path.read_text(encoding="utf-8"))
    if not frozen.get("frozen_before_scoring"):
        raise RuntimeError("Split file is not marked as frozen before scoring")
    clip_ids, pooled = load_pooled_cache(cache_dir)
    index = {clip_id: position for position, clip_id in enumerate(clip_ids)}
    triplets = [
        TripletRecord(
            triplet_id=row["triplet_id"],
            clip_ids=tuple(row["clip_ids"]),  # type: ignore[arg-type]
            votes=tuple(row["votes"]),  # type: ignore[arg-type]
            source_rows=int(row["source_rows"]),
        )
        for row in frozen["triplets"]
    ]
    missing = [
        clip_id for triplet in triplets for clip_id in triplet.clip_ids if clip_id not in index
    ]
    if missing:
        raise RuntimeError(f"Cache is missing clips: {sorted(set(missing))[:8]}")

    vectors_by_layer = {
        layer: {clip_id: pooled[index[clip_id], layer] for clip_id in clip_ids}
        for layer in range(pooled.shape[1])
    }
    by_split = {
        name: [
            triplet for triplet in triplets if frozen["triplet_split"][triplet.triplet_id] == name
        ]
        for name in ("train", "validation", "test")
    }
    validation_rows = score_triplets(by_split["validation"], vectors_by_layer)
    selection = select_layer(validation_rows)
    selected = int(selection["selected_layer"])
    test_rows = score_triplets(by_split["test"], vectors_by_layer)[selected]
    train_rows = score_triplets(by_split["train"], vectors_by_layer)[selected]

    parent = {clip_id: clip_id for clip_id in frozen["clip_split"]}

    def find(clip_id: str) -> str:
        while parent[clip_id] != clip_id:
            parent[clip_id] = parent[parent[clip_id]]
            clip_id = parent[clip_id]
        return clip_id

    for triplet in triplets:
        roots = [find(clip_id) for clip_id in triplet.clip_ids]
        root = min(roots)
        for clip_id in triplet.clip_ids:
            parent[find(clip_id)] = root
    clip_to_component = {clip_id: find(clip_id) for clip_id in frozen["clip_split"]}

    results = {
        "selected_layer": selected,
        "layer_selection": selection,
        "chance": 1.0 / 3.0,
        "human_agreement": {
            name: human_agreement(by_split[name]) for name in ("train", "validation", "test")
        },
        "accuracy": {
            "train_selected_layer": accuracy_from_rows(train_rows),
            "validation_selected_layer": accuracy_from_rows(validation_rows[selected]),
            "test_selected_layer": accuracy_from_rows(test_rows),
        },
        "test_uncertainty": component_bootstrap_interval(test_rows, clip_to_component),
        "n_cached_clips": len(clip_ids),
        "pooled_shape": list(pooled.shape),
        "artist_subgroup_policy": (
            "Artist subgroups are reported only when artist labels are reliable. "
            "clip_info has artist names and no artist_id field."
        ),
        "artist_subgroups": _artist_subgroups(
            manifest_path=manifest_path,
            triplets=triplets,
            test_rows=test_rows,
            artist_names_reliable=bool(frozen["validation"]["artist_names_reliable"]),
        ),
        "validation_summary": frozen["validation"],
    }
    write_json(output_path, results)
    return results
