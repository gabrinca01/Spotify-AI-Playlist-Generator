from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pytest

from music_intelligence.experiments.bootstrap import track_bootstrap_interval
from music_intelligence.experiments.distances import (
    cosine_scores,
    euclidean_scores,
    l2_normalize,
    prepare_vectors,
    rank_candidates,
)
from music_intelligence.experiments.pooling import pool_frames, pool_layer_frames
from music_intelligence.experiments.registry import append_registry, read_registry
from music_intelligence.experiments.retrieval import (
    ranking_agreement,
    source_track_retrieval,
    validate_five_track_cache,
)
from music_intelligence.experiments.run import run_cached_experiments


def test_pooling_methods_and_mean_std_width() -> None:
    frames = np.array(
        [
            [1.0, 2.0],
            [3.0, 0.0],
            [5.0, 4.0],
        ],
        dtype=np.float32,
    )
    np.testing.assert_allclose(pool_frames(frames, "mean"), [3.0, 2.0])
    np.testing.assert_allclose(pool_frames(frames, "max"), [5.0, 4.0])
    np.testing.assert_allclose(pool_frames(frames, "std"), frames.std(axis=0, ddof=0))
    mean_std = pool_frames(frames, "mean_std")
    assert mean_std.shape == (4,)
    stacked = pool_layer_frames(np.stack([frames, frames + 1.0], axis=0), "mean")
    assert stacked.shape == (2, 2)


def test_cosine_ranking_ignores_l2_and_matches_normalized_euclidean() -> None:
    rng = np.random.default_rng(1)
    raw = rng.normal(size=(8, 5))
    raw[0] *= 4.0
    raw[3] *= 0.2
    cosine_off = cosine_scores(prepare_vectors(raw, l2=False))
    cosine_on = cosine_scores(prepare_vectors(raw, l2=True))
    euclidean_on = euclidean_scores(prepare_vectors(raw, l2=True))
    left = [rank_candidates(cosine_off[idx], idx).tolist() for idx in range(8)]
    mid = [rank_candidates(cosine_on[idx], idx).tolist() for idx in range(8)]
    right = [rank_candidates(euclidean_on[idx], idx).tolist() for idx in range(8)]
    assert ranking_agreement(left, mid)["rankings_equivalent"]
    assert ranking_agreement(mid, right)["rankings_equivalent"]


def test_unnormalized_euclidean_can_change_rankings() -> None:
    vectors = np.array(
        [
            [1.0, 0.0],
            [10.0, 0.1],
            [0.0, 1.0],
        ],
        dtype=np.float64,
    )
    cosine_rank = rank_candidates(cosine_scores(vectors)[0], 0).tolist()
    euclidean_rank = rank_candidates(euclidean_scores(vectors)[0], 0).tolist()
    assert cosine_rank != euclidean_rank


def _clustered_five_excerpt_vectors() -> tuple[np.ndarray, list[str], list[str]]:
    vectors = []
    track_ids: list[str] = []
    segment_ids: list[str] = []
    for track_idx, track_id in enumerate(["a", "b", "c", "d", "e"]):
        for excerpt_idx in range(5):
            vector = np.zeros(5, dtype=np.float64)
            vector[track_idx] = 1.0
            vector[(track_idx + 1) % 5] = 0.01 * excerpt_idx
            vectors.append(vector)
            track_ids.append(track_id)
            segment_ids.append(f"{track_id}-{excerpt_idx}")
    return np.stack(vectors, axis=0), track_ids, segment_ids


def test_source_track_retrieval_and_track_bootstrap() -> None:
    vectors, track_ids, segment_ids = _clustered_five_excerpt_vectors()
    retrieval = source_track_retrieval(
        vectors,
        track_ids,
        segment_ids,
        metric="cosine",
        k=4,
    )
    assert retrieval["task"] == "five_track_source_track_identification"
    assert retrieval["k"] == 4
    assert retrieval["precision_at_4"] == 1.0
    assert retrieval["recall_at_4"] == 1.0
    interval = track_bootstrap_interval([1.0, 0.5, 0.8, 0.9, 0.7], n_bootstrap=200, seed=0)
    assert interval["unit"] == "track"
    assert interval["n_tracks"] == 5
    assert interval["ci_low"] <= interval["mean"] <= interval["ci_high"]
    assert "insufficient for strong statistical conclusions" in interval["note"]
    assert "does not increase the sample size" in interval["note"]


def test_precision_and_recall_differ_when_k_differs_from_relevant_count() -> None:
    vectors, track_ids, segment_ids = _clustered_five_excerpt_vectors()
    at_one = source_track_retrieval(
        vectors,
        track_ids,
        segment_ids,
        metric="cosine",
        k=1,
    )
    assert at_one["k"] == 1
    assert "precision_at_4" not in at_one
    assert at_one["precision_at_1"] == 1.0
    assert at_one["recall_at_1"] == 0.25
    assert at_one["per_query"][0]["n_relevant_candidates"] == 4

    at_four = source_track_retrieval(
        vectors,
        track_ids,
        segment_ids,
        metric="cosine",
        k=4,
    )
    assert at_four["precision_at_4"] == 1.0
    assert at_four["recall_at_4"] == 1.0

    mixed_vectors = np.array(
        [
            [1.0, 0.0],
            [0.99, 0.01],
            [0.98, 0.02],
            [0.0, 1.0],
            [0.01, 0.99],
            [0.02, 0.98],
        ],
        dtype=np.float64,
    )
    mixed = source_track_retrieval(
        mixed_vectors,
        ["a", "a", "a", "b", "b", "b"],
        ["S1", "S2", "S3", "S1", "S2", "S3"],
        metric="cosine",
        k=4,
    )
    assert mixed["per_query"][0]["n_relevant_candidates"] == 2
    assert mixed["precision_at_4"] == 0.5
    assert mixed["recall_at_4"] == 1.0


def test_five_track_cache_assumptions() -> None:
    track_ids = [track for track in ["a", "b", "c", "d", "e"] for _ in range(5)]
    layout = validate_five_track_cache(track_ids, n_segments=25, n_layers=13)
    assert layout["n_tracks"] == 5
    assert layout["excerpts_per_track"] == 5
    assert layout["n_relevant_candidates"] == 4
    assert layout["chance_precision_at_4"] == 4 / 24

    four_tracks = [track for track in ["a", "b", "c", "d"] for _ in range(5)] + ["d"] * 5
    with pytest.raises(ValueError, match="exactly 5 tracks"):
        validate_five_track_cache(four_tracks, n_segments=25, n_layers=13)
    uneven = ["a"] * 6 + ["b"] * 4 + ["c"] * 5 + ["d"] * 5 + ["e"] * 5
    with pytest.raises(ValueError, match="exactly 5 excerpts per track"):
        validate_five_track_cache(uneven, n_segments=25, n_layers=13)
    with pytest.raises(ValueError, match="13 layers"):
        validate_five_track_cache(track_ids, n_segments=25, n_layers=12)


def test_run_cached_experiments_rejects_invalid_cache_layout(tmp_path: Path) -> None:
    cache_dir = tmp_path / "cache"
    cache_dir.mkdir()
    frames = np.zeros((20, 13, 2, 3), dtype=np.float32)
    pooled = np.zeros((20, 13, 3), dtype=np.float32)
    np.savez_compressed(cache_dir / "frames.npz", frames=frames)
    np.savez_compressed(cache_dir / "pooled.npz", pooled=pooled)
    (cache_dir / "metadata.json").write_text("{}", encoding="utf-8")
    lines = []
    for idx in range(20):
        lines.append(
            json.dumps({"track_id": f"t{idx // 5}", "segment_id": f"s{idx}"})
        )
    (cache_dir / "segments.jsonl").write_text("\n".join(lines) + "\n", encoding="utf-8")
    with pytest.raises(ValueError, match="exactly 25 excerpts"):
        run_cached_experiments(
            cache_dir,
            registry_path=tmp_path / "registry.jsonl",
            output_dir=tmp_path / "out",
            n_bootstrap=10,
        )


def test_registry_appends_and_keeps_negative_rows(tmp_path: Path) -> None:
    path = tmp_path / "registry.jsonl"
    append_registry(path, [{"experiment_id": "good", "precision_at_4": 0.9}])
    append_registry(path, [{"experiment_id": "worse", "precision_at_4": 0.2, "negative": True}])
    rows = read_registry(path)
    assert [row["experiment_id"] for row in rows] == ["good", "worse"]
    payload = json.loads(path.read_text(encoding="utf-8").splitlines()[1])
    assert payload["negative"] is True


def test_l2_normalize_unit_rows() -> None:
    vectors = np.array([[3.0, 4.0], [0.0, 2.0]], dtype=np.float64)
    normalized = l2_normalize(vectors)
    np.testing.assert_allclose(np.linalg.norm(normalized, axis=1), [1.0, 1.0])
