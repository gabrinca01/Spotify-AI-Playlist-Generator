"""Similarity, layer-gap, and source-track retrieval metrics."""

from __future__ import annotations

from typing import Any

import numpy as np
from sklearn.metrics.pairwise import cosine_similarity as sklearn_cosine_similarity


def cosine_similarity_matrix(vectors: np.ndarray) -> np.ndarray:
    """L2-normalize rows, then take the Gram matrix. Matches the notebook helper."""
    matrix = np.asarray(vectors, dtype=np.float64)
    if matrix.ndim != 2:
        raise ValueError("Expected a 2-d array of vectors")
    norms = np.linalg.norm(matrix, axis=1, keepdims=True)
    if np.any(norms == 0):
        raise ValueError("Cannot compute cosine similarity for a zero vector")
    normalized = matrix / norms
    return normalized @ normalized.T


def sklearn_cosine_matrix(vectors: np.ndarray) -> np.ndarray:
    return np.asarray(sklearn_cosine_similarity(np.asarray(vectors, dtype=np.float64)))


def mean_pool_frames(frames: np.ndarray) -> np.ndarray:
    """Mean-pool ``(time, dim)`` or ``(batch, time, dim)`` over time."""
    array = np.asarray(frames, dtype=np.float32)
    if array.ndim == 2:
        return array.mean(axis=0)
    if array.ndim == 3:
        return array.mean(axis=1)
    raise ValueError("Expected frames shaped (time, dim) or (batch, time, dim)")


def layer_separation_table(
    pooled: np.ndarray,
    track_ids: list[str],
) -> list[dict[str, Any]]:
    """Compute within/between cosine means for each layer.

    ``pooled`` is shaped ``(n_segments, n_layers, dim)``. Segments of one track
    must be contiguous and in segment order. Within uses unordered pairs.
    Between uses every cross-track excerpt pair.
    """
    embeddings = np.asarray(pooled, dtype=np.float32)
    if embeddings.ndim != 3:
        raise ValueError("pooled must have shape (n_segments, n_layers, dim)")
    n_segments, n_layers, _ = embeddings.shape
    if len(track_ids) != n_segments:
        raise ValueError("track_ids must align with pooled segments")

    unique_tracks = list(dict.fromkeys(track_ids))
    rows: list[dict[str, Any]] = []
    for layer_idx in range(n_layers):
        within_values: list[float] = []
        between_values: list[float] = []
        by_track = {
            track_id: embeddings[np.array(track_ids) == track_id, layer_idx]
            for track_id in unique_tracks
        }
        for track_id in unique_tracks:
            track_vectors = by_track[track_id]
            similarity = cosine_similarity_matrix(track_vectors)
            n = similarity.shape[0]
            for i in range(n):
                for j in range(i + 1, n):
                    within_values.append(float(similarity[i, j]))
        for left_idx, track_a in enumerate(unique_tracks):
            for track_b in unique_tracks[left_idx + 1 :]:
                stacked = np.concatenate([by_track[track_a], by_track[track_b]], axis=0)
                similarity = cosine_similarity_matrix(stacked)
                n_a = by_track[track_a].shape[0]
                cross = similarity[:n_a, n_a:]
                between_values.extend(float(value) for value in cross.reshape(-1))
        within_mean = float(np.mean(within_values))
        between_mean = float(np.mean(between_values))
        rows.append(
            {
                "layer": f"H{layer_idx}",
                "layer_idx": layer_idx,
                "within_mean": within_mean,
                "within_std": float(np.std(within_values, ddof=1)),
                "between_mean": between_mean,
                "between_std": float(np.std(between_values, ddof=1)),
                "similarity_gap": within_mean - between_mean,
                "within_pairs": len(within_values),
                "between_pairs": len(between_values),
            }
        )
    return rows


def retrieval_metrics(
    pooled: np.ndarray,
    track_ids: list[str],
    segment_ids: list[str],
    *,
    layers: tuple[int, ...] = (2, 9, 12),
    k: int = 4,
    stored_ranks: int = 10,
) -> dict[str, Any]:
    """Source-track retrieval with query self-exclusion, matching the notebook."""
    embeddings = np.asarray(pooled, dtype=np.float32)
    n_segments = embeddings.shape[0]
    if len(track_ids) != n_segments or len(segment_ids) != n_segments:
        raise ValueError("track_ids and segment_ids must align with pooled segments")

    layer_rows: list[dict[str, Any]] = []
    per_track_rows: list[dict[str, Any]] = []
    neighbor_rows: list[dict[str, Any]] = []

    for layer_idx in layers:
        vectors = embeddings[:, layer_idx]
        similarity = sklearn_cosine_matrix(vectors)
        precisions: list[float] = []
        recalls: list[float] = []
        reciprocal_ranks: list[float] = []
        per_track_precision: dict[str, list[float]] = {}

        for query_idx in range(n_segments):
            scores = similarity[query_idx].copy()
            scores[query_idx] = -np.inf
            ranked = np.argsort(scores)[::-1]
            top_k = ranked[:k]
            relevant_in_top_k = sum(track_ids[idx] == track_ids[query_idx] for idx in top_k)
            precision = relevant_in_top_k / k
            # After self-exclusion the remaining same-track set has size 4, and k=4,
            # so this notebook recall equals precision. Keep the notebook formula.
            recall = relevant_in_top_k / k
            first_relevant_rank = None
            for rank, candidate_idx in enumerate(ranked[:stored_ranks], start=1):
                same_track = track_ids[candidate_idx] == track_ids[query_idx]
                neighbor_rows.append(
                    {
                        "layer": f"H{layer_idx}",
                        "layer_idx": layer_idx,
                        "query_track": track_ids[query_idx],
                        "query_segment": segment_ids[query_idx],
                        "rank": rank,
                        "candidate_track": track_ids[candidate_idx],
                        "candidate_segment": segment_ids[candidate_idx],
                        "similarity": float(scores[candidate_idx]),
                        "same_track": bool(same_track),
                    }
                )
                if same_track and first_relevant_rank is None:
                    first_relevant_rank = rank
            if first_relevant_rank is None:
                raise RuntimeError(
                    f"No same-track neighbor in the top {stored_ranks} for "
                    f"{track_ids[query_idx]} {segment_ids[query_idx]} H{layer_idx}"
                )
            precisions.append(precision)
            recalls.append(recall)
            reciprocal_ranks.append(1.0 / first_relevant_rank)
            per_track_precision.setdefault(track_ids[query_idx], []).append(precision)

        layer_rows.append(
            {
                "layer": f"H{layer_idx}",
                "layer_idx": layer_idx,
                "precision_at_4": float(np.mean(precisions)),
                "recall_at_4": float(np.mean(recalls)),
                "mrr": float(np.mean(reciprocal_ranks)),
            }
        )
        for track_id, values in per_track_precision.items():
            per_track_rows.append(
                {
                    "layer": f"H{layer_idx}",
                    "layer_idx": layer_idx,
                    "track_id": track_id,
                    "precision_at_4": float(np.mean(values)),
                }
            )

    return {
        "layers": layer_rows,
        "per_track": per_track_rows,
        "neighbors": neighbor_rows,
        "k": k,
        "relevance": "source_track_identity",
        "self_exclusion": "query_excerpt_only",
    }
