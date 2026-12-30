"""Pilot retrieval probes. Genre hits are not human musical similarity."""

from __future__ import annotations

from typing import Any

import numpy as np

from music_intelligence.fma_pilot.distances import cosine_scores, prepare_vectors, rank_candidates

SOURCE_TASK = "fma_pilot_source_track_identification"
ARTIST_TASK = "fma_pilot_artist_retrieval"
GENRE_TASK = "fma_pilot_genre_retrieval"


def artist_bootstrap_interval(
    per_artist_values: list[float],
    *,
    n_bootstrap: int = 10000,
    seed: int = 0,
    alpha: float = 0.05,
) -> dict[str, Any]:
    values = np.asarray(per_artist_values, dtype=np.float64)
    if values.ndim != 1 or values.size < 1:
        raise ValueError("Need at least one artist-level value")
    rng = np.random.default_rng(seed)
    n_artists = values.size
    draws = np.empty(n_bootstrap, dtype=np.float64)
    for draw_idx in range(n_bootstrap):
        sample = rng.choice(values, size=n_artists, replace=True)
        draws[draw_idx] = float(np.mean(sample))
    return {
        "unit": "artist",
        "n_artists": int(n_artists),
        "n_bootstrap": n_bootstrap,
        "seed": seed,
        "alpha": alpha,
        "mean": float(np.mean(values)),
        "ci_low": float(np.quantile(draws, alpha / 2.0)),
        "ci_high": float(np.quantile(draws, 1.0 - alpha / 2.0)),
        "note": (
            "Artist-level bootstrap. Tracks and excerpts stay attached to their artist. "
            f"{n_bootstrap} draws resample {n_artists} independent artists; they are "
            "not independent observations. Genre scores are not human musical similarity."
        ),
    }


def _mean_by_group(values: list[float], groups: list[str]) -> dict[str, float]:
    buckets: dict[str, list[float]] = {}
    for value, group in zip(values, groups, strict=True):
        buckets.setdefault(group, []).append(value)
    return {group: float(np.mean(items)) for group, items in buckets.items()}


def source_track_identification(
    vectors: np.ndarray,
    track_ids: list[str],
    artist_ids: list[str],
    *,
    k: int,
) -> dict[str, Any]:
    matrix = prepare_vectors(vectors, l2=True)
    scores = cosine_scores(matrix)
    precisions: list[float] = []
    reciprocal: list[float] = []
    query_artists: list[str] = []
    n = matrix.shape[0]
    relevant_counts: list[int] = []
    for query_idx in range(n):
        n_relevant = sum(
            track_ids[idx] == track_ids[query_idx] for idx in range(n) if idx != query_idx
        )
        if n_relevant < 1:
            raise RuntimeError("No same-track neighbor after self-exclusion")
        if n_relevant != k:
            raise RuntimeError(
                f"Query {query_idx} has {n_relevant} same-track candidates, expected K={k}"
            )
        relevant_counts.append(n_relevant)
        ranked = rank_candidates(scores[query_idx], query_idx)
        if query_idx in ranked:
            raise RuntimeError("Self-match was not excluded from the candidate gallery")
        top_k = ranked[:k]
        hits = int(sum(track_ids[int(idx)] == track_ids[query_idx] for idx in top_k))
        first = None
        for rank, candidate_idx in enumerate(ranked, start=1):
            if track_ids[int(candidate_idx)] == track_ids[query_idx]:
                first = rank
                break
        if first is None:
            raise RuntimeError("No same-track neighbor after self-exclusion")
        precisions.append(hits / k)
        reciprocal.append(1.0 / first)
        query_artists.append(artist_ids[query_idx])
    per_artist = _mean_by_group(precisions, query_artists)
    per_artist_mrr = _mean_by_group(reciprocal, query_artists)
    return {
        "task": SOURCE_TASK,
        "relevance": "source_track_identity",
        "k": k,
        "n_queries": n,
        "n_relevant_per_query": int(relevant_counts[0]) if relevant_counts else 0,
        "precision_at_k": float(np.mean(precisions)),
        "mrr": float(np.mean(reciprocal)),
        "per_artist_precision": per_artist,
        "bootstrap_precision": artist_bootstrap_interval(list(per_artist.values())),
        "bootstrap_mrr": artist_bootstrap_interval(list(per_artist_mrr.values())),
        "claim_scope": (
            "Source-track identification on FMA pilot excerpts. "
            "Not a musical-similarity result."
        ),
    }


def random_precision_at_k(labels: list[str], k: int) -> float:
    """Expected Precision@K when the top K neighbors are drawn uniformly."""
    n = len(labels)
    if n < 2:
        raise ValueError("Need at least two gallery items for a random baseline")
    if k < 1 or k > n - 1:
        raise ValueError("k must be between 1 and n_gallery - 1")
    values = []
    for query_idx, label in enumerate(labels):
        n_relevant = sum(
            labels[idx] == label for idx in range(n) if idx != query_idx
        )
        values.append(n_relevant / (n - 1))
    return float(np.mean(values))


def labeled_track_retrieval(
    vectors: np.ndarray,
    labels: list[str],
    artist_ids: list[str],
    *,
    task: str,
    relevance: str,
    k: int,
) -> dict[str, Any]:
    matrix = prepare_vectors(vectors, l2=True)
    scores = cosine_scores(matrix)
    precisions: list[float] = []
    reciprocal: list[float] = []
    query_artists: list[str] = []
    n = matrix.shape[0]
    for query_idx in range(n):
        ranked = rank_candidates(scores[query_idx], query_idx)
        n_relevant = sum(
            labels[idx] == labels[query_idx] for idx in range(n) if idx != query_idx
        )
        if n_relevant < 1:
            raise RuntimeError(
                f"Query {query_idx} has no relevant candidate after self-exclusion"
            )
        if query_idx in ranked:
            raise RuntimeError("Self-match was not excluded from the candidate gallery")
        top_k = ranked[:k]
        hits = int(sum(labels[int(idx)] == labels[query_idx] for idx in top_k))
        first = None
        for rank, candidate_idx in enumerate(ranked, start=1):
            if labels[int(candidate_idx)] == labels[query_idx]:
                first = rank
                break
        if first is None:
            raise RuntimeError("No relevant neighbor after self-exclusion")
        precisions.append(hits / k)
        reciprocal.append(1.0 / first)
        query_artists.append(artist_ids[query_idx])
    per_artist = _mean_by_group(precisions, query_artists)
    per_artist_mrr = _mean_by_group(reciprocal, query_artists)
    return {
        "task": task,
        "relevance": relevance,
        "k": k,
        "n_queries": len(precisions),
        "precision_at_k": float(np.mean(precisions)),
        "mrr": float(np.mean(reciprocal)),
        "random_precision_at_k": random_precision_at_k(labels, k),
        "per_artist_precision": per_artist,
        "bootstrap_precision": artist_bootstrap_interval(list(per_artist.values())),
        "bootstrap_mrr": artist_bootstrap_interval(list(per_artist_mrr.values())),
        "claim_scope": (
            "Genre agreement is a catalog label probe, not human musical similarity."
            if task == GENRE_TASK
            else "Artist-label retrieval on the FMA pilot. Not a musical-similarity result."
        ),
    }


def track_vectors_from_segments(
    pooled: np.ndarray,
    segments: list[dict[str, Any]],
    layer_idx: int,
) -> tuple[np.ndarray, list[str], list[str], list[str]]:
    buckets: dict[str, list[np.ndarray]] = {}
    meta: dict[str, dict[str, str]] = {}
    for idx, row in enumerate(segments):
        track_id = str(row["track_id"])
        buckets.setdefault(track_id, []).append(pooled[idx, layer_idx])
        meta[track_id] = {
            "artist_id": str(row["artist_id"]),
            "genre_top": str(row["genre_top"]),
        }
    track_ids = sorted(buckets, key=lambda value: int(value))
    vectors = np.stack([np.mean(buckets[track_id], axis=0) for track_id in track_ids], axis=0)
    artist_ids = [meta[track_id]["artist_id"] for track_id in track_ids]
    genres = [meta[track_id]["genre_top"] for track_id in track_ids]
    return vectors, track_ids, artist_ids, genres
