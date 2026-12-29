from __future__ import annotations

import json
from pathlib import Path

import numpy as np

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
from music_intelligence.experiments.retrieval import ranking_agreement, source_track_retrieval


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


def test_source_track_retrieval_and_track_bootstrap() -> None:
    vectors = np.array(
        [
            [1.0, 0.0],
            [0.9, 0.1],
            [0.0, 1.0],
            [0.1, 0.9],
        ],
        dtype=np.float64,
    )
    retrieval = source_track_retrieval(
        vectors,
        ["a", "a", "b", "b"],
        ["S1", "S2", "S1", "S2"],
        metric="cosine",
        k=1,
    )
    assert retrieval["task"] == "five_track_source_track_identification"
    assert retrieval["precision_at_4"] == 1.0
    interval = track_bootstrap_interval([1.0, 0.5], n_bootstrap=200, seed=0)
    assert interval["unit"] == "track"
    assert interval["n_tracks"] == 2
    assert interval["ci_low"] <= interval["mean"] <= interval["ci_high"]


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
