"""Build the MagnaTagATune similarity manifest, frozen split, and evaluation."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

from music_intelligence.mtat_similarity.cache import (
    METADATA_NAME,
    POOLED_NAME,
    validate_similarity_cache,
)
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
from music_intelligence.mtat_similarity.validate import (
    classify_artist_names,
    validate_frozen_split,
)
from music_intelligence.mtat_similarity.windows import window_declaration
from music_intelligence.recovery.extract import DEFAULT_REVISION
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
    replace_frozen_split: bool = False,
) -> dict[str, Any]:
    if not replace_frozen_split and (manifest_path.exists() or split_path.exists()):
        raise RuntimeError(
            "A frozen manifest or split already exists. Refusing to regenerate it. "
            "Pass replace_frozen_split only after an explicit decision."
        )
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
                "artist_name": record.artist,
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
    artist_names: dict[str, str],
    triplets: list[TripletRecord],
    test_rows: list[dict[str, Any]],
    artist_names_reliable: bool,
) -> dict[str, Any]:
    if not artist_names_reliable:
        return {
            "reported": False,
            "reason": "Artist labels failed the reliability checks, so subgroups are omitted.",
        }
    counts = {
        "all_same_artist_name": 0,
        "at_least_two_share_artist_name": 0,
        "all_distinct_artist_names": 0,
    }
    for triplet in triplets:
        category = classify_artist_names([artist_names[clip_id] for clip_id in triplet.clip_ids])
        counts[category] += 1
    scored = [row for row in test_rows if row["correct"] is not None]
    distinct_rows = [
        row
        for row in scored
        if classify_artist_names([artist_names[clip_id] for clip_id in row["clip_ids"]])
        == "all_distinct_artist_names"
    ]
    same_rows = [
        row
        for row in scored
        if classify_artist_names([artist_names[clip_id] for clip_id in row["clip_ids"]])
        == "all_same_artist_name"
    ]
    shared_rows = [
        row
        for row in scored
        if classify_artist_names([artist_names[clip_id] for clip_id in row["clip_ids"]])
        == "at_least_two_share_artist_name"
    ]
    return {
        "reported": True,
        "label_source": "clip_info artist name",
        "artist_id_available": False,
        "all_same_artist_name_triplets": counts["all_same_artist_name"],
        "at_least_two_share_artist_name_triplets": counts["at_least_two_share_artist_name"],
        "all_distinct_artist_name_triplets": counts["all_distinct_artist_names"],
        "same_artist_triplets": counts["all_same_artist_name"],
        "different_artist_triplets": counts["all_distinct_artist_names"],
        "test_same_artist": accuracy_from_rows(same_rows) if same_rows else None,
        "test_shared_artist_name": accuracy_from_rows(shared_rows) if shared_rows else None,
        "test_different_artist": accuracy_from_rows(distinct_rows) if distinct_rows else None,
        "note": (
            "Artist labels are names from clip_info. No artist identifier is available. "
            "Every similarity triplet in this subset uses three distinct artist names, "
            "so there is no same-artist test subgroup to score."
            if counts["all_same_artist_name"] == 0
            and counts["at_least_two_share_artist_name"] == 0
            else "Artist-name subgroups are scored separately. Names are not artist identifiers."
        ),
    }


def evaluate_cached_similarity(
    *,
    split_path: Path,
    cache_dir: Path,
    output_path: Path,
    manifest_path: Path,
    comparisons_path: Path,
    clip_info_path: Path,
    audio_root: Path | None = None,
) -> dict[str, Any]:
    frozen = json.loads(split_path.read_text(encoding="utf-8"))
    checked = validate_frozen_split(
        frozen,
        comparisons_path=comparisons_path,
        clip_info_path=clip_info_path,
        manifest_path=manifest_path,
    )
    clip_ids, pooled, metadata, index = validate_similarity_cache(
        cache_dir,
        checked["clip_ids"],
        audio_root=audio_root,
        audio_paths=checked["audio_paths"] if audio_root is not None else None,
    )
    validate_frozen_split(
        frozen,
        comparisons_path=comparisons_path,
        clip_info_path=clip_info_path,
        manifest_path=manifest_path,
        cache_clip_ids=clip_ids,
    )
    triplets: list[TripletRecord] = checked["triplets"]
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
    clip_to_component = checked["clip_to_component"]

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
        "test_uncertainty": component_bootstrap_interval(
            test_rows,
            clip_to_component,
            test_component_ids=checked["component_ids_by_split"]["test"],
        ),
        "n_cached_clips": len(clip_ids),
        "pooled_shape": list(pooled.shape),
        "artifact_fingerprints": {
            "pooled_cache_sha256": sha256_file(cache_dir / POOLED_NAME),
            "cache_metadata_sha256": sha256_file(cache_dir / METADATA_NAME),
            "frozen_split_sha256": sha256_file(split_path),
            "manifest_sha256": sha256_file(manifest_path),
            "model_revision": metadata["revision"],
            "expected_model_revision": DEFAULT_REVISION,
            "preprocessing": window_declaration(),
        },
        "artist_subgroup_policy": (
            "Artist subgroups are reported only when artist labels are reliable. "
            "clip_info has artist names and no artist_id field."
        ),
        "artist_subgroups": _artist_subgroups(
            artist_names=checked["artist_names"],
            triplets=triplets,
            test_rows=test_rows,
            artist_names_reliable=bool(frozen["validation"]["artist_names_reliable"]),
        ),
        "validation_summary": frozen["validation"],
        "historical_baseline": {
            "selected_layer": 2,
            "test_accuracy": "35/54",
            "note": (
                "The original frozen experiment selected H2 on validation and scored "
                "35/54 on the test set. Hardening checks do not replace that record."
            ),
        },
    }
    write_json(output_path, results)
    return results
