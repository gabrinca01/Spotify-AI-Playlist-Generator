from __future__ import annotations

import numpy as np

from music_intelligence.experiments.distances import (
    angular_scores,
    cosine_scores,
    euclidean_scores,
    fit_regularized_precision,
    l2_normalize,
    mahalanobis_scores,
    manhattan_scores,
    rank_candidates,
)
from music_intelligence.experiments.retrieval import ranking_agreement
from music_intelligence.experiments.run_song_level import leave_one_track_out_mahalanobis_scores
from music_intelligence.experiments.song_retrieval import (
    METHOD_DEFINITIONS,
    SONG_METHODS,
    candidate_song_score,
    song_candidate_members,
    song_level_retrieval,
)


def _rankings(scores: np.ndarray) -> list[list[int]]:
    return [rank_candidates(scores[idx], idx).tolist() for idx in range(scores.shape[0])]


def test_angular_rankings_match_cosine_as_a_sanity_check() -> None:
    rng = np.random.default_rng(2)
    vectors = rng.normal(size=(10, 6))
    cosine = cosine_scores(vectors)
    angular = angular_scores(vectors)
    agreement = ranking_agreement(_rankings(cosine), _rankings(angular))
    assert agreement["rankings_equivalent"]
    # arccos is strictly decreasing, so equal cosine order is required.


def test_euclidean_matches_cosine_only_after_l2() -> None:
    vectors = np.array(
        [
            [1.0, 0.0],
            [10.0, 0.0],
            [0.9, 0.1],
        ],
        dtype=np.float64,
    )
    raw_cosine = rank_candidates(cosine_scores(vectors)[0], 0).tolist()
    raw_euclidean = rank_candidates(euclidean_scores(vectors)[0], 0).tolist()
    assert raw_cosine != raw_euclidean
    unit = l2_normalize(vectors)
    unit_cosine = cosine_scores(unit)
    unit_euclidean = euclidean_scores(unit)
    assert ranking_agreement(_rankings(unit_cosine), _rankings(unit_euclidean))[
        "rankings_equivalent"
    ]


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


def test_mahalanobis_is_not_generally_rank_equivalent_to_cosine() -> None:
    vectors = np.array(
        [
            [1.0, 0.0, 0.0],
            [0.8, 0.6, 0.0],
            [0.0, 0.2, 0.0],
            [0.0, 0.0, 1.0],
        ],
        dtype=np.float64,
    )
    precision = np.diag([1.0, 20.0, 1.0])
    cosine = rank_candidates(cosine_scores(vectors)[0], 0).tolist()
    mahalanobis = rank_candidates(mahalanobis_scores(vectors, precision)[0], 0).tolist()
    assert cosine != mahalanobis


def test_leave_one_track_out_covariance_excludes_query_track() -> None:
    rng = np.random.default_rng(3)
    vectors = rng.normal(size=(6, 4))
    track_ids = ["a", "a", "b", "b", "c", "c"]
    scores, fits = leave_one_track_out_mahalanobis_scores(vectors, track_ids)
    assert scores.shape == (6, 6)
    assert len(fits) == 3
    for fit in fits:
        assert fit["n_fit_vectors"] == 4
        assert fit["n_held_out_excerpts"] == 2
        assert fit["n_independent_fit_tracks"] == 2
        assert fit["query_track_vectors_in_fit"] is False
        assert fit["held_out_query_labels_used_as_independent"] is False
        assert fit["labels_used"] is False
        held_out = fit["held_out_track"]
        assert all(track_ids[idx] == held_out for idx in fit["held_out_excerpt_indices"])
        fit_idx = [idx for idx, track_id in enumerate(track_ids) if track_id != held_out]
        precision, _info = fit_regularized_precision(vectors[fit_idx])
        expected = mahalanobis_scores(vectors, precision)
        for query_idx, track_id in enumerate(track_ids):
            if track_id == held_out:
                np.testing.assert_allclose(scores[query_idx], expected[query_idx])
    precision, info = fit_regularized_precision(vectors[:4])
    assert precision.shape == (4, 4)
    assert info["labels_used"] is False


def test_held_out_track_vectors_do_not_change_its_precision() -> None:
    rng = np.random.default_rng(5)
    vectors = rng.normal(size=(6, 4))
    track_ids = ["a", "a", "b", "b", "c", "c"]
    _scores, fits = leave_one_track_out_mahalanobis_scores(vectors, track_ids)
    altered = vectors.copy()
    altered[0] = altered[0] + 10.0
    altered[1] = altered[1] - 7.0
    _altered_scores, altered_fits = leave_one_track_out_mahalanobis_scores(altered, track_ids)
    original = next(fit for fit in fits if fit["held_out_track"] == "a")
    changed = next(fit for fit in altered_fits if fit["held_out_track"] == "a")
    assert original["shrinkage"] == changed["shrinkage"]
    fit_idx = [2, 3, 4, 5]
    precision, _info = fit_regularized_precision(vectors[fit_idx])
    altered_precision, _altered_info = fit_regularized_precision(altered[fit_idx])
    np.testing.assert_allclose(precision, altered_precision)


def _toy_songs() -> tuple[np.ndarray, list[str], list[str]]:
    vectors = np.array(
        [
            [1.0, 0.0],
            [0.2, 0.8],
            [0.0, 1.0],
            [0.7, 0.7],
            [-1.0, 0.0],
            [-0.2, -0.8],
        ],
        dtype=np.float64,
    )
    track_ids = ["a", "a", "a", "b", "b", "b"]
    segment_ids = ["S1", "S2", "S3", "S1", "S2", "S3"]
    return vectors, track_ids, segment_ids


def test_query_excerpt_is_excluded_from_every_song_method() -> None:
    vectors, track_ids, _segment_ids = _toy_songs()
    members = song_candidate_members(track_ids, query_idx=0)
    assert 0 not in members["a"]
    assert members["a"] == [1, 2]
    assert members["b"] == [3, 4, 5]
    for method in SONG_METHODS:
        definition = METHOD_DEFINITIONS[method]
        assert "query excerpt" in definition["query_exclusion"]
        own_score = candidate_song_score(
            vectors,
            track_ids,
            query_idx=0,
            candidate_track="a",
            method=method,
        )
        included_query_score = candidate_song_score(
            np.vstack([vectors[0], vectors]),
            ["a", *track_ids],
            query_idx=0,
            candidate_track="a",
            method=method,
        )
        assert own_score != included_query_score
        if method in {"max_segment_similarity", "topk_segment_average", "mean_segment_similarity"}:
            assert included_query_score > own_score


def test_segment_centroid_does_not_compare_a_song_with_itself() -> None:
    vectors, track_ids, _segment_ids = _toy_songs()
    members = song_candidate_members(track_ids, query_idx=0)
    own_centroid = np.mean(vectors[members["a"]], axis=0)
    query = vectors[0]
    assert not np.allclose(query, own_centroid)
    score = candidate_song_score(
        vectors,
        track_ids,
        query_idx=0,
        candidate_track="a",
        method="segment_centroid",
    )
    assert score < 0.999
    invalid_self_score = 1.0
    assert score != invalid_self_score


def test_other_candidate_songs_use_all_of_their_excerpts() -> None:
    vectors, track_ids, _segment_ids = _toy_songs()
    members = song_candidate_members(track_ids, query_idx=1)
    assert members["a"] == [0, 2]
    assert members["b"] == [3, 4, 5]
    other_centroid = np.mean(vectors[members["b"]], axis=0)
    expected = float(
        np.dot(vectors[1], other_centroid)
        / (np.linalg.norm(vectors[1]) * np.linalg.norm(other_centroid))
    )
    score = candidate_song_score(
        vectors,
        track_ids,
        query_idx=1,
        candidate_track="b",
        method="segment_centroid",
    )
    np.testing.assert_allclose(score, expected)


def test_song_methods_work_with_one_remaining_excerpt() -> None:
    vectors = np.array(
        [
            [1.0, 0.0],
            [0.9, 0.1],
            [0.0, 1.0],
            [0.1, 0.9],
        ],
        dtype=np.float64,
    )
    track_ids = ["a", "a", "b", "b"]
    segment_ids = ["S1", "S2", "S1", "S2"]
    members = song_candidate_members(track_ids, query_idx=0)
    assert members["a"] == [1]
    assert members["b"] == [2, 3]
    own_centroid_score = candidate_song_score(
        vectors,
        track_ids,
        query_idx=0,
        candidate_track="a",
        method="segment_centroid",
    )
    expected = float(
        np.dot(vectors[0], vectors[1])
        / (np.linalg.norm(vectors[0]) * np.linalg.norm(vectors[1]))
    )
    np.testing.assert_allclose(own_centroid_score, expected)
    topk_score = candidate_song_score(
        vectors,
        track_ids,
        query_idx=0,
        candidate_track="a",
        method="topk_segment_average",
        topk=2,
    )
    np.testing.assert_allclose(topk_score, expected)
    for method in SONG_METHODS:
        retrieval = song_level_retrieval(
            vectors,
            track_ids,
            segment_ids,
            method=method,
            topk=2,
        )
        assert retrieval["n_queries"] == 4
        assert retrieval["n_songs"] == 2
        assert 0.0 <= retrieval["precision_at_1"] <= 1.0


def test_corrected_centroid_matches_mean_song_vector() -> None:
    vectors, track_ids, segment_ids = _toy_songs()
    mean_song = song_level_retrieval(
        vectors, track_ids, segment_ids, method="mean_song_vector"
    )
    centroid = song_level_retrieval(
        vectors, track_ids, segment_ids, method="segment_centroid"
    )
    assert mean_song["rankings"] == centroid["rankings"]
    assert mean_song["precision_at_1"] < 1.0


def test_song_level_methods_are_not_only_perfect_retrieval_toys() -> None:
    vectors, track_ids, segment_ids = _toy_songs()
    scores = {}
    for method in SONG_METHODS:
        retrieval = song_level_retrieval(
            vectors,
            track_ids,
            segment_ids,
            method=method,
        )
        assert retrieval["task"] == "five_track_source_track_identification"
        assert retrieval["n_songs"] == 2
        scores[method] = retrieval["precision_at_1"]
    assert min(scores.values()) < 1.0
    assert scores["mean_song_vector"] == scores["segment_centroid"]
