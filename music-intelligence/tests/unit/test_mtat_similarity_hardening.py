from __future__ import annotations

import json
import zipfile
from pathlib import Path

import numpy as np
import pytest

from music_intelligence.mtat_similarity.archives import ArchiveSafetyError, extract_required_clips
from music_intelligence.mtat_similarity.cache import (
    CacheValidationError,
    clip_id_index,
    validate_similarity_cache,
    write_similarity_cache,
)
from music_intelligence.mtat_similarity.score import (
    component_bootstrap_interval,
    cosine_similarity,
    predict_odd_clip,
    select_layer,
)
from music_intelligence.mtat_similarity.validate import (
    SplitValidationError,
    classify_artist_names,
    validate_frozen_split,
)
from music_intelligence.mtat_similarity.windows import window_declaration
from music_intelligence.recovery.extract import DEFAULT_MODEL_ID, DEFAULT_REVISION
from music_intelligence.utils.hashing import sha256_file


def _metadata(clip_ids: list[str], checksums: dict[str, str]) -> dict:
    return {
        "model_id": DEFAULT_MODEL_ID,
        "revision": DEFAULT_REVISION,
        "windowing": window_declaration(),
        "n_clips": len(clip_ids),
        "n_layers": 13,
        "embedding_dim": 768,
        "pooled_shape": [len(clip_ids), 13, 768],
        "audio": [{"clip_id": clip_id, "sha256": checksums[clip_id]} for clip_id in clip_ids],
    }


def _write_cache(cache_dir: Path, clip_ids: list[str], pooled: np.ndarray) -> dict[str, str]:
    checksums = {clip_id: "a" * 64 for clip_id in clip_ids}
    write_similarity_cache(
        cache_dir,
        clip_ids=clip_ids,
        pooled=pooled,
        metadata=_metadata(clip_ids, checksums),
        window_rows=[{"clip_id": clip_id} for clip_id in clip_ids],
        expected_clip_ids=clip_ids,
    )
    return checksums


def test_clip_id_index_rejects_duplicates_and_empty_ids() -> None:
    with pytest.raises(CacheValidationError, match="duplicate"):
        clip_id_index(["1", "1"])
    with pytest.raises(CacheValidationError, match="empty"):
        clip_id_index(["1", ""])


def test_cache_validator_rejects_bad_shape_values_and_coverage(tmp_path: Path) -> None:
    cache_dir = tmp_path / "cache"
    clip_ids = ["1", "2"]
    pooled = np.ones((2, 13, 768), dtype=np.float32)
    _write_cache(cache_dir, clip_ids, pooled)
    validate_similarity_cache(cache_dir, clip_ids)

    bad = cache_dir / "bad"
    bad.mkdir()
    np.savez_compressed(bad / "pooled.npz", clip_ids=np.array(["1"]), pooled=pooled[:1])
    (bad / "metadata.json").write_text(
        json.dumps(_metadata(["1"], {"1": "a" * 64})),
        encoding="utf-8",
    )
    with pytest.raises(CacheValidationError, match="missing clip ids"):
        validate_similarity_cache(bad, clip_ids)

    extra = cache_dir / "extra"
    extra.mkdir()
    np.savez_compressed(
        extra / "pooled.npz",
        clip_ids=np.array(["1", "2", "3"]),
        pooled=np.ones((3, 13, 768), dtype=np.float32),
    )
    (extra / "metadata.json").write_text(
        json.dumps(_metadata(["1", "2", "3"], {"1": "a" * 64, "2": "a" * 64, "3": "a" * 64})),
        encoding="utf-8",
    )
    with pytest.raises(CacheValidationError, match="unexpected clip ids"):
        validate_similarity_cache(extra, clip_ids)

    nan_cache = tmp_path / "nan"
    nan_pooled = pooled.copy()
    nan_pooled[0, 0, 0] = np.nan
    with pytest.raises(CacheValidationError, match="NaN"):
        write_similarity_cache(
            nan_cache,
            clip_ids=clip_ids,
            pooled=nan_pooled,
            metadata=_metadata(clip_ids, {"1": "a" * 64, "2": "a" * 64}),
            window_rows=[],
            expected_clip_ids=clip_ids,
        )

    zero_cache = tmp_path / "zero"
    zero_pooled = pooled.copy()
    zero_pooled[0, 0] = 0
    with pytest.raises(CacheValidationError, match="zero vector"):
        write_similarity_cache(
            zero_cache,
            clip_ids=clip_ids,
            pooled=zero_pooled,
            metadata=_metadata(clip_ids, {"1": "a" * 64, "2": "a" * 64}),
            window_rows=[],
            expected_clip_ids=clip_ids,
        )


def test_cache_validator_rejects_incompatible_metadata(tmp_path: Path) -> None:
    cache_dir = tmp_path / "cache"
    clip_ids = ["1"]
    pooled = np.ones((1, 13, 768), dtype=np.float32)
    _write_cache(cache_dir, clip_ids, pooled)
    metadata = json.loads((cache_dir / "metadata.json").read_text(encoding="utf-8"))
    metadata["revision"] = "0" * 40
    (cache_dir / "metadata.json").write_text(json.dumps(metadata), encoding="utf-8")
    with pytest.raises(CacheValidationError, match="revision"):
        validate_similarity_cache(cache_dir, clip_ids)


def test_invalid_cache_write_keeps_the_previous_cache(tmp_path: Path) -> None:
    cache_dir = tmp_path / "cache"
    clip_ids = ["1", "2"]
    pooled = np.ones((2, 13, 768), dtype=np.float32)
    _write_cache(cache_dir, clip_ids, pooled)
    original = sha256_file(cache_dir / "pooled.npz")
    broken = pooled.copy()
    broken[1, 2, 3] = np.inf
    with pytest.raises(CacheValidationError, match="NaN or infinite"):
        write_similarity_cache(
            cache_dir,
            clip_ids=clip_ids,
            pooled=broken,
            metadata=_metadata(clip_ids, {"1": "a" * 64, "2": "a" * 64}),
            window_rows=[],
            expected_clip_ids=clip_ids,
        )
    assert sha256_file(cache_dir / "pooled.npz") == original
    assert not list(cache_dir.glob("*.partial"))
    validate_similarity_cache(cache_dir, clip_ids)


def _frozen_fixture(tmp_path: Path) -> dict:
    comparisons = tmp_path / "comparisons_final.csv"
    clip_info = tmp_path / "clip_info_final.csv"
    comparisons.write_text("comparisons\n", encoding="utf-8")
    clip_info.write_text("clip-info\n", encoding="utf-8")
    triplets = [
        {
            "triplet_id": "1-2-3",
            "clip_ids": ["1", "2", "3"],
            "votes": [2, 0, 0],
            "source_rows": 1,
            "majority_clip_id": "1",
            "split": "train",
        },
        {
            "triplet_id": "4-5-6",
            "clip_ids": ["4", "5", "6"],
            "votes": [0, 2, 0],
            "source_rows": 1,
            "majority_clip_id": "5",
            "split": "validation",
        },
        {
            "triplet_id": "7-8-9",
            "clip_ids": ["7", "8", "9"],
            "votes": [0, 0, 2],
            "source_rows": 1,
            "majority_clip_id": "9",
            "split": "test",
        },
    ]
    clip_split = {
        "1": "train",
        "2": "train",
        "3": "train",
        "4": "validation",
        "5": "validation",
        "6": "validation",
        "7": "test",
        "8": "test",
        "9": "test",
    }
    frozen = {
        "frozen_before_scoring": True,
        "comparisons_sha256": sha256_file(comparisons),
        "clip_info_sha256": sha256_file(clip_info),
        "clip_split": clip_split,
        "triplet_split": {row["triplet_id"]: row["split"] for row in triplets},
        "triplets": triplets,
        "split": {
            "n_components": 3,
            "component_split": {"1": "train", "4": "validation", "7": "test"},
        },
    }
    manifest = tmp_path / "manifest.jsonl"
    with manifest.open("w", encoding="utf-8") as handle:
        for clip_id, split_name in clip_split.items():
            handle.write(
                json.dumps(
                    {
                        "track_id": clip_id,
                        "audio_path": f"{clip_id}.mp3",
                        "split": split_name,
                        "artist_name": f"artist-{clip_id}",
                    }
                )
                + "\n"
            )
    split_path = tmp_path / "split.json"
    split_path.write_text(json.dumps(frozen), encoding="utf-8")
    return {
        "comparisons": comparisons,
        "clip_info": clip_info,
        "manifest": manifest,
        "frozen": frozen,
        "split_path": split_path,
    }


def test_frozen_split_validation_accepts_a_consistent_fixture(tmp_path: Path) -> None:
    fixture = _frozen_fixture(tmp_path)
    checked = validate_frozen_split(
        fixture["frozen"],
        comparisons_path=fixture["comparisons"],
        clip_info_path=fixture["clip_info"],
        manifest_path=fixture["manifest"],
        cache_clip_ids=["1", "2", "3", "4", "5", "6", "7", "8", "9"],
    )
    assert checked["clip_ids"] == ["1", "2", "3", "4", "5", "6", "7", "8", "9"]


def test_frozen_split_rejects_modified_metadata(tmp_path: Path) -> None:
    fixture = _frozen_fixture(tmp_path)
    fixture["comparisons"].write_text("changed\n", encoding="utf-8")
    with pytest.raises(SplitValidationError, match="checksum"):
        validate_frozen_split(
            fixture["frozen"],
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
        )


def test_frozen_split_rejects_missing_duplicate_and_unknown_triplets(tmp_path: Path) -> None:
    fixture = _frozen_fixture(tmp_path)
    missing = json.loads(json.dumps(fixture["frozen"]))
    del missing["triplet_split"]["7-8-9"]
    with pytest.raises(SplitValidationError, match="Triplet assignment mismatch"):
        validate_frozen_split(
            missing,
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
        )

    duplicate = json.loads(json.dumps(fixture["frozen"]))
    duplicate["triplets"].append(duplicate["triplets"][0])
    with pytest.raises(SplitValidationError, match="Duplicate triplet"):
        validate_frozen_split(
            duplicate,
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
        )

    unknown = json.loads(json.dumps(fixture["frozen"]))
    unknown["triplet_split"]["unknown"] = "test"
    with pytest.raises(SplitValidationError, match="Triplet assignment mismatch"):
        validate_frozen_split(
            unknown,
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
        )


def test_frozen_split_rejects_inconsistent_partitions_and_components(tmp_path: Path) -> None:
    fixture = _frozen_fixture(tmp_path)
    crossed = json.loads(json.dumps(fixture["frozen"]))
    crossed["clip_split"]["3"] = "test"
    with pytest.raises(SplitValidationError, match="not in one split"):
        validate_frozen_split(
            crossed,
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
        )

    components = json.loads(json.dumps(fixture["frozen"]))
    components["split"]["component_split"]["1"] = "test"
    with pytest.raises(SplitValidationError, match="inconsistent clip partitions"):
        validate_frozen_split(
            components,
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
        )


def test_frozen_split_rejects_cache_and_manifest_disagreement(tmp_path: Path) -> None:
    fixture = _frozen_fixture(tmp_path)
    with pytest.raises(SplitValidationError, match="missing clips"):
        validate_frozen_split(
            fixture["frozen"],
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
            cache_clip_ids=["1", "2", "3"],
        )
    with pytest.raises(SplitValidationError, match="unexpected clips"):
        validate_frozen_split(
            fixture["frozen"],
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
            cache_clip_ids=["1", "2", "3", "4", "5", "6", "7", "8", "9", "10"],
        )

    rows = fixture["manifest"].read_text(encoding="utf-8").splitlines()
    fixture["manifest"].write_text("\n".join(rows[:-1]) + "\n", encoding="utf-8")
    with pytest.raises(SplitValidationError, match="same clip set"):
        validate_frozen_split(
            fixture["frozen"],
            comparisons_path=fixture["comparisons"],
            clip_info_path=fixture["clip_info"],
            manifest_path=fixture["manifest"],
        )


def test_artist_name_categories_are_explicit() -> None:
    assert classify_artist_names(["A", "A", "A"]) == "all_same_artist_name"
    assert classify_artist_names(["A", "A", "B"]) == "at_least_two_share_artist_name"
    assert classify_artist_names(["A", "B", "C"]) == "all_distinct_artist_names"


def test_bootstrap_reports_tied_only_components_and_keeps_groups_intact() -> None:
    rows = [
        {"clip_ids": ["1", "2", "3"], "correct": True},
        {"clip_ids": ["1", "4", "5"], "correct": False},
        {"clip_ids": ["6", "7", "8"], "correct": True},
        {"clip_ids": ["9", "10", "11"], "correct": None},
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
        "9": "9",
        "10": "9",
        "11": "9",
    }
    interval = component_bootstrap_interval(
        rows,
        clip_to_component,
        seed=1,
        samples=40,
        test_component_ids=["1", "6", "9"],
    )
    assert interval["n_test_components"] == 3
    assert interval["n_components_with_scored_triplets"] == 2
    assert interval["n_tied_only_components"] == 1
    assert interval["n_scored_triplets"] == 3
    assert interval["n_tied_excluded_triplets"] == 1
    assert interval["resampling_unit"] == "clip_connected_component"
    assert interval["low"] is not None
    assert interval["high"] >= interval["low"]


def test_scoring_rejects_invalid_vectors_and_empty_validation() -> None:
    with pytest.raises(ValueError, match="zero vector"):
        cosine_similarity(np.array([0.0, 0.0]), np.array([1.0, 0.0]))
    with pytest.raises(ValueError, match="non-finite"):
        cosine_similarity(np.array([np.nan, 1.0]), np.array([1.0, 0.0]))
    vectors = {
        "a": np.array([1.0, 0.0]),
        "b": np.array([1.0, 0.0]),
        "c": np.array([1.0, 0.0]),
    }
    assert predict_odd_clip(("c", "a", "b"), vectors) == "a"
    empty = {layer: [] for layer in range(13)}
    with pytest.raises(ValueError, match="no scored triplets"):
        select_layer(empty)


def _write_zip(path: Path, members: dict[str, bytes], symlink: str | None = None) -> None:
    with zipfile.ZipFile(path, "w") as archive:
        for name, payload in members.items():
            archive.writestr(name, payload)
        if symlink is not None:
            info = zipfile.ZipInfo(symlink)
            info.create_system = 3
            info.external_attr = 0o120000 << 16
            archive.writestr(info, b"target")


def test_zip_extraction_rejects_unsafe_members(tmp_path: Path) -> None:
    audio_root = tmp_path / "audio"
    traversal = tmp_path / "traversal.zip"
    _write_zip(traversal, {"../escape.mp3": b"nope", "ok.mp3": b"ok"})
    with pytest.raises(ArchiveSafetyError, match="escapes"):
        extract_required_clips(traversal, ["ok.mp3"], audio_root)

    absolute = tmp_path / "absolute.zip"
    _write_zip(absolute, {"/tmp/abs.mp3": b"nope"})
    with pytest.raises(ArchiveSafetyError, match="absolute"):
        extract_required_clips(absolute, ["abs.mp3"], audio_root)

    duplicate = tmp_path / "duplicate.zip"
    with zipfile.ZipFile(duplicate, "w") as archive:
        archive.writestr("clip.mp3", b"one")
        archive.writestr("./clip.mp3", b"two")
    with pytest.raises(ArchiveSafetyError, match="duplicate"):
        extract_required_clips(duplicate, ["clip.mp3"], audio_root)

    linked = tmp_path / "symlink.zip"
    _write_zip(linked, {"ok.mp3": b"ok"}, symlink="link.mp3")
    with pytest.raises(ArchiveSafetyError, match="symlink"):
        extract_required_clips(linked, ["ok.mp3"], audio_root)

    safe = tmp_path / "safe.zip"
    _write_zip(safe, {"folder/clip.mp3": b"abc", "unused.mp3": b"no"})
    summary = extract_required_clips(safe, ["folder/clip.mp3"], audio_root)
    assert summary["extracted_clips"] == 1
    assert (audio_root / "folder" / "clip.mp3").read_bytes() == b"abc"
    assert not (audio_root / "unused.mp3").exists()
    again = extract_required_clips(safe, ["folder/clip.mp3"], audio_root)
    assert again["skipped_existing"] == 1
    assert (audio_root / "folder" / "clip.mp3").read_bytes() == b"abc"

    with pytest.raises(ArchiveSafetyError, match="escapes"):
        extract_required_clips(safe, ["../outside.mp3"], audio_root)
