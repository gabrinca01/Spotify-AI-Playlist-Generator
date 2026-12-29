"""Five-track source-track retrieval. Relevance is source-track identity."""

from __future__ import annotations

from collections import Counter
from typing import Any

import numpy as np

from music_intelligence.experiments.distances import rank_candidates, score_matrix

TASK_LABEL = "five_track_source_track_identification"
FIVE_TRACK_COUNT = 5
FIVE_TRACK_EXCERPTS = 5
FIVE_TRACK_K = 4
FIVE_TRACK_CANDIDATES = FIVE_TRACK_COUNT * FIVE_TRACK_EXCERPTS - 1
FIVE_TRACK_RELEVANT = FIVE_TRACK_EXCERPTS - 1
FIVE_TRACK_CHANCE_PRECISION_AT_4 = FIVE_TRACK_RELEVANT / FIVE_TRACK_CANDIDATES


def validate_five_track_cache(
    track_ids: list[str],
    *,
    n_segments: int,
    n_layers: int | None = None,
) -> dict[str, Any]:
    """Require the recovered five-track layout before using Precision@4 chance 4/24."""
    if n_layers is not None and n_layers != 13:
        raise ValueError(f"Expected 13 layers H0-H12, found {n_layers}")
    if len(track_ids) != n_segments:
        raise ValueError("track_ids must align with cached segments")
    if n_segments != FIVE_TRACK_COUNT * FIVE_TRACK_EXCERPTS:
        raise ValueError(
            "Five-track cache must contain exactly 25 excerpts "
            f"(5 tracks x 5 excerpts), found {n_segments}"
        )
    counts = Counter(track_ids)
    if len(counts) != FIVE_TRACK_COUNT:
        raise ValueError(
            f"Five-track cache must contain exactly 5 tracks, found {len(counts)}"
        )
    uneven = {track_id: count for track_id, count in counts.items() if count != FIVE_TRACK_EXCERPTS}
    if uneven:
        raise ValueError(
            "Five-track cache must contain exactly 5 excerpts per track, "
            f"found {dict(counts)}"
        )
    n_relevant = FIVE_TRACK_RELEVANT
    n_candidates = FIVE_TRACK_CANDIDATES
    return {
        "n_tracks": FIVE_TRACK_COUNT,
        "excerpts_per_track": FIVE_TRACK_EXCERPTS,
        "n_segments": n_segments,
        "k": FIVE_TRACK_K,
        "n_relevant_candidates": n_relevant,
        "n_candidates_after_self_exclusion": n_candidates,
        "chance_precision_at_4": n_relevant / n_candidates,
    }


def source_track_retrieval(
    vectors: np.ndarray,
    track_ids: list[str],
    segment_ids: list[str],
    *,
    metric: str,
    k: int = 4,
    scores: np.ndarray | None = None,
) -> dict[str, Any]:
    """Retrieve other excerpts of the same source track.

    The query excerpt is excluded. Precision@K divides the relevant hits in the
    top K by K. Recall@K divides those hits by the number of remaining
    same-track candidates. MRR uses the first same-track hit in the full
    ranking, not a truncated top-10 list.

    When ``k=4`` and every query has four remaining same-track excerpts,
    Precision@4 equals Recall@4. That is the five-track experiment definition.
    """
    matrix = np.asarray(vectors, dtype=np.float64)
    n_segments = matrix.shape[0]
    if len(track_ids) != n_segments or len(segment_ids) != n_segments:
        raise ValueError("track_ids and segment_ids must align with vectors")
    if k < 1:
        raise ValueError("k must be positive")

    if scores is None:
        scores = score_matrix(matrix, metric)
    else:
        scores = np.asarray(scores, dtype=np.float64)
        if scores.shape != (n_segments, n_segments):
            raise ValueError("scores must be a square matrix aligned with vectors")
    query_rows: list[dict[str, Any]] = []
    per_track: dict[str, dict[str, list[float]]] = {}
    precision_key = f"precision_at_{k}"
    recall_key = f"recall_at_{k}"

    for query_idx in range(n_segments):
        ranked = rank_candidates(scores[query_idx], query_idx)
        n_relevant = int(
            sum(
                track_ids[idx] == track_ids[query_idx]
                for idx in range(n_segments)
                if idx != query_idx
            )
        )
        if n_relevant < 1:
            raise RuntimeError(
                f"No same-track neighbor for {track_ids[query_idx]} {segment_ids[query_idx]}"
            )
        top_k = ranked[:k]
        relevant_in_top_k = int(
            sum(track_ids[idx] == track_ids[query_idx] for idx in top_k)
        )
        precision = relevant_in_top_k / k
        recall = relevant_in_top_k / n_relevant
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
        query_row = {
            "query_track": track_ids[query_idx],
            "query_segment": segment_ids[query_idx],
            "k": k,
            "n_relevant_candidates": n_relevant,
            precision_key: precision,
            recall_key: recall,
            "reciprocal_rank": reciprocal_rank,
            "first_relevant_rank": first_relevant_rank,
            "top_k_same_track": relevant_in_top_k,
        }
        if k == FIVE_TRACK_K:
            query_row["precision_at_4"] = precision
            query_row["recall_at_4"] = recall
        query_rows.append(query_row)
        bucket = per_track.setdefault(
            track_ids[query_idx],
            {precision_key: [], recall_key: [], "mrr": []},
        )
        bucket[precision_key].append(precision)
        bucket[recall_key].append(recall)
        bucket["mrr"].append(reciprocal_rank)

    per_track_rows = []
    for track_id, values in per_track.items():
        track_row = {
            "track_id": track_id,
            precision_key: float(np.mean(values[precision_key])),
            recall_key: float(np.mean(values[recall_key])),
            "mrr": float(np.mean(values["mrr"])),
            "n_queries": len(values[precision_key]),
        }
        if k == FIVE_TRACK_K:
            track_row["precision_at_4"] = track_row[precision_key]
            track_row["recall_at_4"] = track_row[recall_key]
        per_track_rows.append(track_row)

    result = {
        "task": TASK_LABEL,
        "relevance": "source_track_identity",
        "self_exclusion": "query_excerpt_only",
        "k": k,
        "n_queries": n_segments,
        "n_candidates_after_self_exclusion": n_segments - 1,
        precision_key: float(np.mean([row[precision_key] for row in query_rows])),
        recall_key: float(np.mean([row[recall_key] for row in query_rows])),
        "mrr": float(np.mean([row["reciprocal_rank"] for row in query_rows])),
        "per_query": query_rows,
        "per_track": per_track_rows,
        "rankings": [
            rank_candidates(scores[query_idx], query_idx).tolist()
            for query_idx in range(n_segments)
        ],
    }
    if k == FIVE_TRACK_K:
        result["precision_at_4"] = result[precision_key]
        result["recall_at_4"] = result[recall_key]
    return result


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
