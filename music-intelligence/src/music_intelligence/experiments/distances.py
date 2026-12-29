"""Cosine, Euclidean, Manhattan, angular, and regularized Mahalanobis scores."""

from __future__ import annotations

from typing import Any

import numpy as np
from sklearn.covariance import LedoitWolf

METRICS = ("cosine", "euclidean")
EXTENDED_METRICS = ("cosine", "euclidean", "manhattan", "angular", "mahalanobis")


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


def manhattan_scores(vectors: np.ndarray) -> np.ndarray:
    """Negative Manhattan (L1) distance. Higher is closer."""
    matrix = np.asarray(vectors, dtype=np.float64)
    if matrix.ndim != 2:
        raise ValueError("Expected a 2-d array of vectors")
    deltas = np.abs(matrix[:, None, :] - matrix[None, :, :])
    return -np.sum(deltas, axis=-1)


def angular_scores(vectors: np.ndarray) -> np.ndarray:
    """Negative angular distance arccos(cosine). Higher is closer.

    arccos is strictly decreasing on [-1, 1], so rankings match cosine.
    """
    cosine = np.clip(cosine_scores(vectors), -1.0, 1.0)
    return -np.arccos(cosine)


def fit_regularized_precision(vectors: np.ndarray) -> tuple[np.ndarray, dict[str, Any]]:
    """Ledoit-Wolf precision from unlabeled vectors. Labels are not used."""
    matrix = np.asarray(vectors, dtype=np.float64)
    if matrix.ndim != 2:
        raise ValueError("Expected a 2-d array of vectors")
    if matrix.shape[0] < 2:
        raise ValueError("Need at least two vectors to fit covariance")
    estimator = LedoitWolf(assume_centered=False)
    estimator.fit(matrix)
    info = {
        "estimator": "ledoit_wolf",
        "n_fit_vectors": int(matrix.shape[0]),
        "dim": int(matrix.shape[1]),
        "shrinkage": float(estimator.shrinkage_),
        "labels_used": False,
    }
    return np.asarray(estimator.precision_, dtype=np.float64), info


def mahalanobis_scores(vectors: np.ndarray, precision: np.ndarray) -> np.ndarray:
    """Negative regularized Mahalanobis distance. Higher is closer."""
    matrix = np.asarray(vectors, dtype=np.float64)
    prec = np.asarray(precision, dtype=np.float64)
    if matrix.ndim != 2:
        raise ValueError("Expected a 2-d array of vectors")
    if prec.shape != (matrix.shape[1], matrix.shape[1]):
        raise ValueError("precision must be square with the vector dimension")
    deltas = matrix[:, None, :] - matrix[None, :, :]
    quadratic = np.einsum("...i,ij,...j->...", deltas, prec, deltas)
    distances = np.sqrt(np.maximum(quadratic, 0.0))
    return -distances


def score_matrix(
    vectors: np.ndarray,
    metric: str,
    *,
    precision: np.ndarray | None = None,
) -> np.ndarray:
    if metric == "cosine":
        return cosine_scores(vectors)
    if metric == "euclidean":
        return euclidean_scores(vectors)
    if metric == "manhattan":
        return manhattan_scores(vectors)
    if metric == "angular":
        return angular_scores(vectors)
    if metric == "mahalanobis":
        if precision is None:
            raise ValueError("mahalanobis requires a fitted precision matrix")
        return mahalanobis_scores(vectors, precision)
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


def rank_all(scores: np.ndarray) -> np.ndarray:
    """Rank every index by descending score, then by ascending index."""
    values = np.asarray(scores, dtype=np.float64)
    if values.ndim != 1:
        raise ValueError("Expected a 1-d score vector")
    indices = np.arange(values.shape[0], dtype=np.int64)
    order = np.lexsort((indices, -values))
    return indices[order]
