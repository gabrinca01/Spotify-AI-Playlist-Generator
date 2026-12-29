from __future__ import annotations

import numpy as np

from music_intelligence.experiments.distances import (
    angular_scores,
    cosine_scores,
    fit_regularized_precision,
    manhattan_scores,
    rank_candidates,
)
from music_intelligence.experiments.retrieval import ranking_agreement
from music_intelligence.experiments.run_song_level import leave_one_track_out_mahalanobis_scores
from music_intelligence.experiments.song_retrieval import song_level_retrieval


def test_angular_rankings_match_cosine() -> None:
    rng = np.random.default_rng(2)
    vectors = rng.normal(size=(10, 6))
    cosine = cosine_scores(vectors)
    angular = angular_scores(vectors)
    left = [rank_candidates(cosine[idx], idx).tolist() for idx in range(10)]
    right = [rank_candidates(angular[idx], idx).tolist() for idx in range(10)]
    assert ranking_agreement(left, right)["rankings_equivalent"]


def test_manhattan_can_change_rankings_versus_cosine() -> None:
    scaled = np.array(
        [
            [1.0, 0.0],
            [4.0, 0.1],
            [0.2, 0.2],
        ],
        dtype=np.float64,
    )
    cosine_scaled = rank_candidates(cosine_scores(scaled)[0], 0).tolist()
    manhattan_scaled = rank_candidates(manhattan_scores(scaled)[0], 0).tolist()
    assert cosine_scaled != manhattan_scaled


def test_leave_one_track_out_covariance_excludes_query_track() -> None:
    rng = np.random.default_rng(3)
    vectors = rng.normal(size=(6, 4))
    track_ids = ["a", "a", "b", "b", "c", "c"]
    scores, fits = leave_one_track_out_mahalanobis_scores(vectors, track_ids)
    assert scores.shape == (6, 6)
    assert len(fits) == 3
    for fit in fits:
        assert fit["n_fit_vectors"] == 4
        assert fit["query_track_vectors_in_fit"] is False
        assert fit["held_out_query_labels_used_as_independent"] is False
        assert fit["labels_used"] is False
    precision, info = fit_regularized_precision(vectors[:4])
    assert precision.shape == (4, 4)
    assert info["labels_used"] is False


def test_song_level_methods_exclude_query_excerpt() -> None:
    vectors = np.array(
        [
            [1.0, 0.0],
            [0.95, 0.05],
            [0.9, 0.1],
            [0.0, 1.0],
            [0.05, 0.95],
            [0.1, 0.9],
        ],
        dtype=np.float64,
    )
    track_ids = ["a", "a", "a", "b", "b", "b"]
    segment_ids = ["S1", "S2", "S3", "S1", "S2", "S3"]
    for method in (
        "mean_song_vector",
        "segment_centroid",
        "max_segment_similarity",
        "topk_segment_average",
        "mean_segment_similarity",
    ):
        retrieval = song_level_retrieval(
            vectors,
            track_ids,
            segment_ids,
            method=method,
        )
        assert retrieval["task"] == "five_track_source_track_identification"
        assert retrieval["precision_at_1"] == 1.0
        assert retrieval["mrr"] == 1.0
        assert retrieval["n_songs"] == 2
