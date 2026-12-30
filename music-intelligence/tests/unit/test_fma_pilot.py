from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pandas as pd
import pytest

from music_intelligence.fma_pilot.cache import CacheValidationError, validate_pilot_cache
from music_intelligence.fma_pilot.evaluate import (
    artist_bootstrap_interval,
    labeled_track_retrieval,
    random_precision_at_k,
    source_track_identification,
)
from music_intelligence.fma_pilot.licenses import (
    allows_research_use,
    license_family,
    needs_license_review,
    permission_status,
)
from music_intelligence.fma_pilot.run import confirm_subset_licenses
from music_intelligence.fma_pilot.subset import select_pilot_subset


def test_license_families_are_explicit() -> None:
    assert license_family("CC0 1.0 Universal") == "cc0_public_domain"
    assert license_family("Public Domain") == "cc0_public_domain"
    assert license_family("Creative Commons Attribution") == "cc_by"
    assert license_family("Attribution") == "cc_by"
    assert license_family("CC BY 4.0") == "cc_by"
    assert license_family("Attribution-ShareAlike") == "cc_by_sa"
    assert license_family("CC BY-SA 3.0") == "cc_by_sa"
    assert license_family("Attribution-NonCommercial") == "cc_by_nc"
    assert license_family("CC BY-NC 4.0") == "cc_by_nc"
    assert license_family("Attribution-NonCommercial-ShareAlike") == "cc_by_nc_sa"
    assert (
        license_family("Attribution-Noncommercial-Share Alike 3.0 United States")
        == "cc_by_nc_sa"
    )
    assert license_family("CC BY-NC-SA 3.0") == "cc_by_nc_sa"
    assert license_family("Attribution-NoDerivatives") == "cc_by_nd"
    assert license_family("CC BY-ND 4.0") == "cc_by_nd"
    music_sharing = (
        "Attribution-NonCommercial-NoDerivatives (aka Music Sharing) 3.0 International"
    )
    assert license_family(music_sharing) == "cc_by_nc_nd"
    no_derivs = "Attribution-Noncommercial-No Derivative Works 3.0 United States"
    assert license_family(no_derivs) == "cc_by_nc_nd"
    cc_nc_nd = "Creative Commons Attribution-NonCommercial-NoDerivatives 4.0"
    assert license_family(cc_nc_nd) == "cc_by_nc_nd"
    assert license_family("CC BY-NC-ND 4.0") == "cc_by_nc_nd"
    assert license_family("Sampling Plus") == "sampling_plus"
    assert license_family("Noncommercial Sampling Plus") == "sampling_plus"
    assert license_family("") == "missing"
    assert license_family(None) == "missing"
    assert license_family("All rights reserved") == "unknown"
    assert license_family("Music Sharing") == "unknown"
    assert needs_license_review("All rights reserved")
    assert not needs_license_review("Attribution")


def test_research_license_filter_is_conservative() -> None:
    assert allows_research_use("Creative Commons Attribution")
    assert allows_research_use("Attribution-NonCommercial-ShareAlike")
    assert allows_research_use("CC0 1.0 Universal")
    assert allows_research_use("Public Domain")
    assert allows_research_use("Art Libre")
    assert allows_research_use(
        "Attribution-NonCommercial-NoDerivatives (aka Music Sharing) 3.0 International"
    )
    assert not allows_research_use("")
    assert not allows_research_use(None)
    assert not allows_research_use("Sampling Plus")
    assert not allows_research_use("Noncommercial Sampling Plus")
    assert not allows_research_use("All rights reserved")
    assert not allows_research_use("Music Sharing")
    assert not allows_research_use("custom attribution required maybe")


def _toy_tracks() -> pd.DataFrame:
    rows = []
    index = []
    genres = ("Electronic", "Folk", "Hip-Hop", "Instrumental")
    track_id = 1
    artist_id = 100
    for genre in genres:
        for _artist in range(6):
            for _track in range(3):
                index.append(track_id)
                rows.append(
                    {
                        ("set", "subset"): "small",
                        ("set", "split"): "training",
                        ("track", "genre_top"): genre,
                        ("track", "license"): "Attribution",
                        ("track", "title"): f"t{track_id}",
                        ("track", "duration"): 180.0,
                        ("artist", "id"): artist_id,
                        ("artist", "name"): f"a{artist_id}",
                    }
                )
                track_id += 1
            artist_id += 1
        index.append(track_id)
        rows.append(
            {
                ("set", "subset"): "small",
                ("set", "split"): "training",
                ("track", "genre_top"): genre,
                ("track", "license"): "Sampling Plus",
                ("track", "title"): f"t{track_id}",
                ("track", "duration"): 180.0,
                ("artist", "id"): artist_id,
                ("artist", "name"): f"a{artist_id}",
            }
        )
        track_id += 1
        artist_id += 1
    frame = pd.DataFrame(rows, index=index)
    frame.columns = pd.MultiIndex.from_tuples(frame.columns)
    return frame


def test_pilot_subset_is_artist_disjoint_and_seeded() -> None:
    tracks = _toy_tracks()
    first = select_pilot_subset(tracks, seed=0)
    second = select_pilot_subset(tracks, seed=0)
    assert first["n_tracks"] == 40
    assert first["n_artists"] == 20
    assert first["tracks"] == second["tracks"]
    artists_by_split = {"train": set(), "validation": set(), "test": set()}
    for row in first["tracks"]:
        assert row["keep_list"] is True
        assert "research_use" not in row
        artists_by_split[row["pilot_split"]].add(row["artist_id"])
        assert row["license"] != "Sampling Plus"
        assert row["license_family"] == "cc_by"
        assert row["permission_status"] == "not_determined"
    assert first["license_policy"]["keep_all_selected_tracks"] is True
    assert first["license_policy"]["classification_is_legal_determination"] is False
    assert artists_by_split["train"].isdisjoint(artists_by_split["validation"])
    assert artists_by_split["train"].isdisjoint(artists_by_split["test"])
    assert artists_by_split["validation"].isdisjoint(artists_by_split["test"])


def test_pilot_retrieval_and_artist_bootstrap() -> None:
    vectors = np.array(
        [
            [1.0, 0.0],
            [0.9, 0.1],
            [0.0, 1.0],
            [0.1, 0.9],
        ],
        dtype=np.float64,
    )
    source = source_track_identification(
        vectors,
        ["t1", "t1", "t2", "t2"],
        ["a1", "a1", "a2", "a2"],
        k=1,
    )
    assert source["precision_at_k"] == 1.0
    artist = labeled_track_retrieval(
        vectors,
        ["a1", "a1", "a2", "a2"],
        ["a1", "a1", "a2", "a2"],
        task="fma_pilot_artist_retrieval",
        relevance="same_artist",
        k=1,
    )
    assert artist["mrr"] == 1.0
    interval = artist_bootstrap_interval([1.0, 0.5], n_bootstrap=200, seed=0)
    assert interval["unit"] == "artist"
    assert interval["n_artists"] == 2
    assert "not independent observations" in interval["note"]


def test_genre_random_baseline_uses_class_distribution() -> None:
    balanced = ["g1"] * 10 + ["g2"] * 10 + ["g3"] * 10 + ["g4"] * 10
    assert random_precision_at_k(balanced, 5) == pytest.approx(9 / 39)
    unbalanced = ["g1"] * 4 + ["g2"] * 2
    expected = ((3 / 5) * 4 + (1 / 5) * 2) / 6
    assert random_precision_at_k(unbalanced, 2) == pytest.approx(expected)


def _subset_and_segments() -> tuple[dict, list[dict]]:
    tracks = []
    segments = []
    for track_idx in range(2):
        track_id = 100 + track_idx
        tracks.append(
            {
                "track_id": track_id,
                "artist_id": 7,
                "genre_top": "Folk",
                "license": "Attribution",
                "license_family": "cc_by",
                "pilot_split": "train",
            }
        )
        for excerpt_idx, segment_id in enumerate(("S1", "S2", "S3")):
            segments.append(
                {
                    "track_id": str(track_id),
                    "artist_id": "7",
                    "genre_top": "Folk",
                    "license": "Attribution",
                    "pilot_split": "train",
                    "segment_id": segment_id,
                    "position": (0.2, 0.5, 0.8)[excerpt_idx],
                }
            )
    subset = {"n_tracks": 2, "n_artists": 1, "tracks": tracks}
    return subset, segments


def _write_cache(
    cache_dir: Path,
    segments: list[dict],
    *,
    n_layers: int = 13,
    dim: int = 8,
    pooled_rows: int | None = None,
) -> None:
    cache_dir.mkdir(parents=True, exist_ok=True)
    n_rows = len(segments) if pooled_rows is None else pooled_rows
    pooled = np.zeros((n_rows, n_layers, dim), dtype=np.float32)
    np.savez_compressed(cache_dir / "pooled.npz", pooled=pooled)
    with (cache_dir / "segments.jsonl").open("w", encoding="utf-8") as handle:
        for row in segments:
            handle.write(json.dumps(row) + "\n")
    metadata = {
        "skipped": [],
        "shapes": {"pooled": [n_rows, n_layers, dim]},
    }
    (cache_dir / "metadata.json").write_text(json.dumps(metadata), encoding="utf-8")


def test_valid_complete_cache_passes_validation(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments)
    info = validate_pilot_cache(cache_dir, subset, expected_dim=8)
    assert info["complete"] is True
    assert info["n_excerpts_per_track"] == 3
    assert info["n_segments"] == 6


def test_missing_excerpts_are_rejected(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments[:-1])
    with pytest.raises(CacheValidationError, match="unequal or missing counts"):
        validate_pilot_cache(cache_dir, subset, expected_dim=8)


def test_unequal_excerpt_counts_are_rejected(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    extra = dict(segments[0])
    extra["segment_id"] = "S4"
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments + [extra])
    with pytest.raises(CacheValidationError, match="unequal or missing counts"):
        validate_pilot_cache(cache_dir, subset, expected_dim=8)


def test_unknown_track_ids_are_rejected(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    segments[0]["track_id"] = "999"
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments)
    with pytest.raises(CacheValidationError, match="unknown track ID"):
        validate_pilot_cache(cache_dir, subset, expected_dim=8)


def test_duplicate_segment_ids_are_rejected(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    segments[1]["segment_id"] = "S1"
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments)
    with pytest.raises(CacheValidationError, match="duplicate segment IDs"):
        validate_pilot_cache(cache_dir, subset, expected_dim=8)


def test_metadata_inconsistencies_are_rejected(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    segments[0]["artist_id"] = "8"
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments)
    with pytest.raises(CacheValidationError, match="artist metadata is inconsistent"):
        validate_pilot_cache(cache_dir, subset, expected_dim=8)


def test_embedding_metadata_alignment_is_rejected(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments, pooled_rows=5)
    with pytest.raises(CacheValidationError, match="do not align"):
        validate_pilot_cache(cache_dir, subset, expected_dim=8)


def test_incomplete_extraction_is_rejected(tmp_path: Path) -> None:
    subset, segments = _subset_and_segments()
    cache_dir = tmp_path / "cache"
    _write_cache(cache_dir, segments)
    metadata = {
        "skipped": [{"track_id": 101, "reason": "too_short"}],
        "shapes": {"pooled": [6, 13, 8]},
    }
    (cache_dir / "metadata.json").write_text(json.dumps(metadata), encoding="utf-8")
    with pytest.raises(CacheValidationError, match="skipped tracks"):
        validate_pilot_cache(cache_dir, subset, expected_dim=8)


def test_committed_subset_licenses_are_classified() -> None:
    subset_path = Path(__file__).resolve().parents[2] / "experiments" / "fma-pilot-subset.json"
    subset = json.loads(subset_path.read_text(encoding="utf-8"))
    confirm_subset_licenses(subset)
    families = {row["license_family"] for row in subset["tracks"]}
    assert families <= {
        "cc_by",
        "cc_by_nc",
        "cc_by_nc_sa",
        "cc_by_nc_nd",
        "cc_by_sa",
        "cc_by_nd",
        "cc0_public_domain",
    }
    assert "unknown" not in families
    assert all(row["license_family"] == license_family(row["license"]) for row in subset["tracks"])
    assert subset["n_tracks"] == 40
    assert subset["license_policy"]["keep_all_selected_tracks"] is True
    assert subset["license_policy"]["classification_is_legal_determination"] is False
    assert set(subset["license_policy"]["unresolved_permission_families"]) == {
        "cc_by_nc",
        "cc_by_nc_sa",
        "cc_by_nc_nd",
    }
    unresolved_families = {"cc_by_nc", "cc_by_nc_sa", "cc_by_nc_nd"}
    unresolved = [
        row for row in subset["tracks"] if row["license_family"] in unresolved_families
    ]
    assert len(unresolved) == 32
    assert all(row["permission_status"] == "unresolved" for row in unresolved)
    assert all(
        row["permission_status"] == permission_status(row["license"]) for row in subset["tracks"]
    )
    assert all(row["keep_list"] is True for row in subset["tracks"])
    assert all("research_use" not in row for row in subset["tracks"])
