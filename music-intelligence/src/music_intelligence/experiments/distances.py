"""Cosine and Euclidean scores, with optional L2 normalization."""

from __future__ import annotations

import numpy as np

METRICS = ("cosine", "euclidean")


def l2_normalize(vectors: np.ndarray) -> np.ndarray:
    matrix = np.asarray(vectors, dtype=np.float64)
    if matrix.ndim != 2:
        raise ValueError("Expected a 2-d array of vectors")
    norms = np.linalg.norm(matrix, axis=1, keepdims=True)
    if np.any(norms == 0):
        raise ValueError("Cannot L2-normalize a zero vector")
    return matrix / norms


def prepare_vectors(vectors: np.ndarray, *, l2: bool) -> np.ndarray:
    matrix = np.asarray(vectors, dtype=np.float64)
    if matrix.ndim != 2:
        raise ValueError("Expected a 2-d array of vectors")
    if l2:
        return l2_normalize(matrix)
    return matrix


def cosine_scores(vectors: np.ndarray) -> np.ndarray:
    """Cosine similarity. Higher is closer. Independent of positive row scales."""
    matrix = np.asarray(vectors, dtype=np.float64)
    normalized = l2_normalize(matrix)
    return normalized @ normalized.T


def euclidean_scores(vectors: np.ndarray) -> np.ndarray:
    """Negative Euclidean distance. Higher is closer."""
    matrix = np.asarray(vectors, dtype=np.float64)
    if matrix.ndim != 2:
        raise ValueError("Expected a 2-d array of vectors")
    deltas = matrix[:, None, :] - matrix[None, :, :]
    distances = np.sqrt(np.sum(deltas * deltas, axis=-1))
    return -distances


def score_matrix(vectors: np.ndarray, metric: str) -> np.ndarray:
    if metric == "cosine":
        return cosine_scores(vectors)
    if metric == "euclidean":
        return euclidean_scores(vectors)
    raise ValueError(f"Unknown metric: {metric}")


def rank_candidates(scores: np.ndarray, query_idx: int) -> np.ndarray:
    """Rank every other index by descending score, then by ascending index."""
    values = np.asarray(scores, dtype=np.float64)
    if values.ndim != 1:
        raise ValueError("Expected a 1-d score vector")
    n = values.shape[0]
    if query_idx < 0 or query_idx >= n:
        raise ValueError("query_idx is out of range")
    candidates = np.array([idx for idx in range(n) if idx != query_idx], dtype=np.int64)
    order = np.lexsort((candidates, -values[candidates]))
    return candidates[order]
