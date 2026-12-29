"""Five-track source-track retrieval. Relevance is source-track identity."""

from __future__ import annotations

from typing import Any

import numpy as np

from music_intelligence.experiments.distances import rank_candidates, score_matrix

TASK_LABEL = "five_track_source_track_identification"


def source_track_retrieval(
    vectors: np.ndarray,
    track_ids: list[str],
    segment_ids: list[str],
    *,
    metric: str,
    k: int = 4,
) -> dict[str, Any]:
    """Retrieve other excerpts of the same source track.

    The query excerpt is excluded. With five excerpts per track and ``k=4``,
    Precision@4 equals Recall@4. MRR uses the first same-track hit in the
    full ranking, not a truncated top-10 list.
    """
    matrix = np.asarray(vectors, dtype=np.float64)
    n_segments = matrix.shape[0]
    if len(track_ids) != n_segments or len(segment_ids) != n_segments:
        raise ValueError("track_ids and segment_ids must align with vectors")
    if k < 1:
        raise ValueError("k must be positive")

    scores = score_matrix(matrix, metric)
    query_rows: list[dict[str, Any]] = []
    per_track: dict[str, dict[str, list[float]]] = {}

    for query_idx in range(n_segments):
        ranked = rank_candidates(scores[query_idx], query_idx)
        top_k = ranked[:k]
        relevant_in_top_k = int(
            sum(track_ids[idx] == track_ids[query_idx] for idx in top_k)
        )
        precision = relevant_in_top_k / k
        recall = relevant_in_top_k / k
        first_relevant_rank = None
        for rank, candidate_idx in enumerate(ranked, start=1):
            if track_ids[int(candidate_idx)] == track_ids[query_idx]:
                first_relevant_rank = rank
                break
        if first_relevant_rank is None:
            raise RuntimeError(
                f"No same-track neighbor for {track_ids[query_idx]} {segment_ids[query_idx]}"
            )
        reciprocal_rank = 1.0 / first_relevant_rank
        query_rows.append(
            {
                "query_track": track_ids[query_idx],
                "query_segment": segment_ids[query_idx],
                "precision_at_4": precision,
                "recall_at_4": recall,
                "reciprocal_rank": reciprocal_rank,
                "first_relevant_rank": first_relevant_rank,
                "top_k_same_track": relevant_in_top_k,
            }
        )
        bucket = per_track.setdefault(
            track_ids[query_idx],
            {"precision_at_4": [], "recall_at_4": [], "mrr": []},
        )
        bucket["precision_at_4"].append(precision)
        bucket["recall_at_4"].append(recall)
        bucket["mrr"].append(reciprocal_rank)

    per_track_rows = []
    for track_id, values in per_track.items():
        per_track_rows.append(
            {
                "track_id": track_id,
                "precision_at_4": float(np.mean(values["precision_at_4"])),
                "recall_at_4": float(np.mean(values["recall_at_4"])),
                "mrr": float(np.mean(values["mrr"])),
                "n_queries": len(values["precision_at_4"]),
            }
        )

    return {
        "task": TASK_LABEL,
        "relevance": "source_track_identity",
        "self_exclusion": "query_excerpt_only",
        "k": k,
        "n_queries": n_segments,
        "n_candidates_after_self_exclusion": n_segments - 1,
        "precision_at_4": float(np.mean([row["precision_at_4"] for row in query_rows])),
        "recall_at_4": float(np.mean([row["recall_at_4"] for row in query_rows])),
        "mrr": float(np.mean([row["reciprocal_rank"] for row in query_rows])),
        "per_query": query_rows,
        "per_track": per_track_rows,
        "rankings": [
            rank_candidates(scores[query_idx], query_idx).tolist()
            for query_idx in range(n_segments)
        ],
    }


def ranking_agreement(
    left_rankings: list[list[int]],
    right_rankings: list[list[int]],
) -> dict[str, Any]:
    """Compare full neighbor rankings query by query."""
    if len(left_rankings) != len(right_rankings):
        raise ValueError("Ranking lists must cover the same queries")
    identical = 0
    taus: list[float] = []
    for left, right in zip(left_rankings, right_rankings, strict=True):
        if left == right:
            identical += 1
        taus.append(_kendall_tau(left, right))
    n_queries = len(left_rankings)
    return {
        "n_queries": n_queries,
        "identical_queries": identical,
        "identical_query_fraction": identical / n_queries if n_queries else 0.0,
        "mean_kendall_tau": float(np.mean(taus)) if taus else 0.0,
        "min_kendall_tau": float(np.min(taus)) if taus else 0.0,
        "rankings_equivalent": identical == n_queries,
    }


def _kendall_tau(left: list[int], right: list[int]) -> float:
    if len(left) != len(right):
        raise ValueError("Rankings must have the same length")
    n = len(left)
    if n < 2:
        return 1.0
    position = {idx: rank for rank, idx in enumerate(right)}
    concordant = 0
    discordant = 0
    for i in range(n):
        for j in range(i + 1, n):
            # left is already sorted best-to-worst, so left[i] ranks above left[j].
            if position[left[i]] < position[left[j]]:
                concordant += 1
            else:
                discordant += 1
    total = concordant + discordant
    return (concordant - discordant) / total if total else 1.0
