from __future__ import annotations

import csv
from pathlib import Path

import numpy as np
import pytest

from music_intelligence.mtat_similarity.metadata import (
    MetadataValidationError,
    aggregate_triplets,
    validate_similarity_tables,
)
from music_intelligence.mtat_similarity.score import (
    accuracy_from_rows,
    component_bootstrap_interval,
    human_agreement,
    predict_odd_clip,
    score_triplets,
    select_layer,
)
from music_intelligence.mtat_similarity.split import assert_clip_disjoint, assign_component_splits
from music_intelligence.mtat_similarity.windows import clip_windows


def _write_tsv(path: Path, fieldnames: list[str], rows: list[dict[str, str]]) -> None:
    with path.open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=fieldnames, delimiter="\t")
        writer.writeheader()
        writer.writerows(rows)


def test_aggregate_triplets_sums_permuted_rows() -> None:
    rows = [
        {
            "clip1_id": "3",
            "clip2_id": "1",
            "clip3_id": "2",
            "clip1_numvotes": "2",
            "clip2_numvotes": "0",
            "clip3_numvotes": "1",
            "clip1_mp3_path": "a.mp3",
            "clip2_mp3_path": "b.mp3",
            "clip3_mp3_path": "c.mp3",
        },
        {
            "clip1_id": "1",
            "clip2_id": "2",
            "clip3_id": "3",
            "clip1_numvotes": "1",
            "clip2_numvotes": "0",
            "clip3_numvotes": "4",
            "clip1_mp3_path": "b.mp3",
            "clip2_mp3_path": "c.mp3",
            "clip3_mp3_path": "a.mp3",
        },
    ]
    triplets = aggregate_triplets(rows)
    assert len(triplets) == 1
    assert triplets[0].clip_ids == ("1", "2", "3")
    assert triplets[0].votes == (1, 1, 6)
    assert triplets[0].majority_clip_id == "3"
    assert triplets[0].source_rows == 2


def test_validation_rejects_path_mismatch(tmp_path: Path) -> None:
    comparisons = tmp_path / "comparisons_final.csv"
    clip_info = tmp_path / "clip_info_final.csv"
    _write_tsv(
        comparisons,
        [
            "clip1_id",
            "clip2_id",
            "clip3_id",
            "clip1_numvotes",
            "clip2_numvotes",
            "clip3_numvotes",
            "clip1_mp3_path",
            "clip2_mp3_path",
            "clip3_mp3_path",
        ],
        [
            {
                "clip1_id": "1",
                "clip2_id": "2",
                "clip3_id": "3",
                "clip1_numvotes": "1",
                "clip2_numvotes": "0",
                "clip3_numvotes": "0",
                "clip1_mp3_path": "wrong.mp3",
                "clip2_mp3_path": "2.mp3",
                "clip3_mp3_path": "3.mp3",
            }
        ],
    )
    _write_tsv(
        clip_info,
        [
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
        ],
        [
            {
                "clip_id": clip_id,
                "track_number": "01",
                "title": "t",
                "artist": f"artist-{clip_id}",
                "album": "a",
                "url": "u",
                "segmentStart": "0",
                "segmentEnd": "29",
                "original_url": "o",
                "mp3_path": f"{clip_id}.mp3",
            }
            for clip_id in ("1", "2", "3")
        ],
    )
    with pytest.raises(MetadataValidationError, match="paths disagree"):
        validate_similarity_tables(comparisons, clip_info)


def test_split_is_clip_disjoint_and_seeded() -> None:
    rows = []
    for index in range(12):
        base = index * 3
        rows.append(
            {
                "clip1_id": str(base + 1),
                "clip2_id": str(base + 2),
                "clip3_id": str(base + 3),
                "clip1_numvotes": "2",
                "clip2_numvotes": "0",
                "clip3_numvotes": "0",
                "clip1_mp3_path": "a",
                "clip2_mp3_path": "b",
                "clip3_mp3_path": "c",
            }
        )
    # One shared clip joins two triplets into one component.
    rows.append(
        {
            "clip1_id": "1",
            "clip2_id": "40",
            "clip3_id": "41",
            "clip1_numvotes": "3",
            "clip2_numvotes": "0",
            "clip3_numvotes": "0",
            "clip1_mp3_path": "a",
            "clip2_mp3_path": "b",
            "clip3_mp3_path": "c",
        }
    )
    triplets = aggregate_triplets(rows)
    first = assign_component_splits(triplets, seed=7)
    second = assign_component_splits(triplets, seed=7)
    assert first["clip_split"] == second["clip_split"]
    assert_clip_disjoint(first, triplets)
    assert first["clip_split"]["1"] == first["clip_split"]["40"]
    assert sum(
        first["counts"][name]["triplets"] for name in ("train", "validation", "test")
    ) == len(triplets)


def test_odd_clip_is_excluded_from_the_closest_pair() -> None:
    vectors = {
        "a": np.array([1.0, 0.0]),
        "b": np.array([0.9, 0.1]),
        "c": np.array([0.0, 1.0]),
    }
    assert predict_odd_clip(("a", "b", "c"), vectors) == "c"


def test_layer_selection_uses_validation_rows_only() -> None:
    validation = {
        layer: [
            {
                "triplet_id": "t",
                "clip_ids": ["1", "2", "3"],
                "majority_clip_id": "1",
                "predicted_clip_id": "1" if layer == 4 else "2",
                "tied_human_majority": False,
                "correct": layer == 4,
                "total_votes": 3,
                "majority_votes": 3,
            }
        ]
        for layer in range(13)
    }
    selection = select_layer(validation)
    assert selection["selected_layer"] == 4
    assert selection["selection_split"] == "validation"


def test_tied_human_majority_is_excluded_from_accuracy() -> None:
    rows = [
        {"correct": True, "tied_human_majority": False},
        {"correct": None, "tied_human_majority": True},
        {"correct": False, "tied_human_majority": False},
    ]
    summary = accuracy_from_rows(rows)
    assert summary["n_scored"] == 2
    assert summary["n_tied_excluded"] == 1
    assert summary["accuracy"] == 0.5


def test_human_agreement_uses_majority_votes() -> None:
    from music_intelligence.mtat_similarity.metadata import TripletRecord

    triplets = [
        TripletRecord("1-2-3", ("1", "2", "3"), (3, 1, 0), 1),
        TripletRecord("4-5-6", ("4", "5", "6"), (1, 1, 0), 1),
    ]
    summary = human_agreement(triplets)
    assert summary["n_with_unique_majority"] == 1
    assert summary["agreement"] == 0.75


def test_component_bootstrap_keeps_shared_clips_together() -> None:
    rows = [
        {
            "clip_ids": ["1", "2", "3"],
            "correct": True,
        },
        {
            "clip_ids": ["1", "4", "5"],
            "correct": False,
        },
        {
            "clip_ids": ["6", "7", "8"],
            "correct": True,
        },
    ]
    clip_to_component = {
        "1": "1",
        "2": "1",
        "3": "1",
        "4": "1",
        "5": "1",
        "6": "6",
        "7": "6",
        "8": "6",
    }
    interval = component_bootstrap_interval(rows, clip_to_component, seed=1, samples=50)
    assert interval["n_components"] == 2
    assert interval["low"] is not None
    assert interval["high"] >= interval["low"]


def test_declared_windows_cover_a_29_second_clip() -> None:
    waveform = np.zeros(int(29.0 * 24000), dtype=np.float32)
    windows = clip_windows(waveform)
    assert len(windows) == 6
    assert windows[-1].padded is True
    assert windows[0].end_sample - windows[0].start_sample == 120000


def test_score_triplets_marks_the_human_majority() -> None:
    from music_intelligence.mtat_similarity.metadata import TripletRecord

    triplet = TripletRecord("a-b-c", ("a", "b", "c"), (0, 0, 4), 1)
    vectors = {
        layer: {
            "a": np.array([1.0, 0.0]),
            "b": np.array([0.95, 0.05]),
            "c": np.array([0.0, 1.0]),
        }
        for layer in range(13)
    }
    rows = score_triplets([triplet], vectors)
    assert rows[0][0]["predicted_clip_id"] == "c"
    assert rows[0][0]["correct"] is True
