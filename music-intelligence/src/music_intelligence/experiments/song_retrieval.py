"""Song-level five-track source-track identification from cached segments."""

from __future__ import annotations

from typing import Any

import numpy as np

from music_intelligence.experiments.distances import cosine_scores, rank_all
from music_intelligence.experiments.retrieval import TASK_LABEL

SONG_METHODS = (
    "mean_song_vector",
    "segment_centroid",
    "max_segment_similarity",
    "topk_segment_average",
    "mean_segment_similarity",
)
TOPK_SEGMENTS = 2

METHOD_DEFINITIONS = {
    "mean_song_vector": {
        "query_representation": "query_excerpt",
        "candidate_representation": "mean of remaining candidate excerpts",
        "query_exclusion": "query excerpt removed from its own song before the mean",
        "aggregation": "unweighted mean of the remaining excerpt vectors",
        "fewer_than_k": "uses every remaining excerpt",
    },
    "segment_centroid": {
        "query_representation": "query_excerpt",
        "candidate_representation": "centroid of remaining candidate excerpts",
        "query_exclusion": "query excerpt removed from its own song before the centroid",
        "aggregation": "unweighted mean of the remaining excerpt vectors",
        "fewer_than_k": "uses every remaining excerpt",
        "note": (
            "After the self-comparison fix, this is the same scoring rule as "
            "mean_song_vector: one query excerpt against a candidate centroid. "
            "The previous query-song centroid used the same members as the "
            "own-song candidate centroid and scored 1.0 by construction."
        ),
    },
    "max_segment_similarity": {
        "query_representation": "query_excerpt",
        "candidate_representation": "candidate excerpts",
        "query_exclusion": "query excerpt removed from its own song",
        "aggregation": "maximum cosine between the query excerpt and a candidate excerpt",
        "fewer_than_k": "uses every remaining excerpt",
    },
    "topk_segment_average": {
        "query_representation": "query_excerpt",
        "candidate_representation": "candidate excerpts",
        "query_exclusion": "query excerpt removed from its own song",
        "aggregation": "mean of the top-k excerpt cosines",
        "fewer_than_k": "k is reduced to the number of remaining excerpts",
    },
    "mean_segment_similarity": {
        "query_representation": "query_excerpt",
        "candidate_representation": "candidate excerpts",
        "query_exclusion": "query excerpt removed from its own song",
        "aggregation": "mean cosine over the remaining candidate excerpts",
        "fewer_than_k": "uses every remaining excerpt",
    },
}


def _track_index(track_ids: list[str]) -> tuple[list[str], dict[str, list[int]]]:
    ordered: list[str] = []
    groups: dict[str, list[int]] = {}
    for idx, track_id in enumerate(track_ids):
        if track_id not in groups:
            ordered.append(track_id)
            groups[track_id] = []
        groups[track_id].append(idx)
    return ordered, groups


def candidate_segments(
    groups: dict[str, list[int]],
    track_id: str,
    query_idx: int,
) -> list[int]:
    members = [idx for idx in groups[track_id] if idx != query_idx]
    if not members:
        raise ValueError(f"No remaining segments for {track_id} after self-exclusion")
    return members


def _mean_vector(vectors: np.ndarray, indices: list[int]) -> np.ndarray:
    return np.mean(vectors[np.asarray(indices, dtype=np.int64)], axis=0)


def song_candidate_members(
    track_ids: list[str],
    query_idx: int,
) -> dict[str, list[int]]:
    """Return the excerpts used for each candidate song after self-exclusion."""
    _songs, groups = _track_index(track_ids)
    return {
        track_id: candidate_segments(groups, track_id, query_idx)
        for track_id in groups
    }


def song_level_retrieval(
    vectors: np.ndarray,
    track_ids: list[str],
    segment_ids: list[str],
    *,
    method: str,
    topk: int = TOPK_SEGMENTS,
) -> dict[str, Any]:
    """Rank songs for each query excerpt.

    Relevance is the query's source song. The query excerpt is removed from
    its own song before that song is scored. Precision is Precision@1 because
    each query has one relevant song among five.
    """
    if method not in SONG_METHODS:
        raise ValueError(f"Unknown song-level method: {method}")
    matrix = np.asarray(vectors, dtype=np.float64)
    n_segments = matrix.shape[0]
    if len(track_ids) != n_segments or len(segment_ids) != n_segments:
        raise ValueError("track_ids and segment_ids must align with vectors")
    if topk < 1:
        raise ValueError("topk must be positive")

    songs, groups = _track_index(track_ids)
    n_songs = len(songs)
    song_index = {track_id: idx for idx, track_id in enumerate(songs)}
    segment_cosine = cosine_scores(matrix)

    query_rows: list[dict[str, Any]] = []
    per_track: dict[str, dict[str, list[float]]] = {}
    rankings: list[list[str]] = []

    for query_idx in range(n_segments):
        query_track = track_ids[query_idx]
        scores = np.empty(n_songs, dtype=np.float64)
        for song_pos, song_id in enumerate(songs):
            members = candidate_segments(groups, song_id, query_idx)
            scores[song_pos] = _song_score(
                matrix,
                segment_cosine,
                query_idx=query_idx,
                members=members,
                method=method,
                topk=topk,
            )
        ranked_pos = rank_all(scores)
        ranked_songs = [songs[int(pos)] for pos in ranked_pos]
        rankings.append(ranked_songs)
        relevant_rank = ranked_songs.index(query_track) + 1
        precision = 1.0 if ranked_songs[0] == query_track else 0.0
        reciprocal_rank = 1.0 / relevant_rank
        query_rows.append(
            {
                "query_track": query_track,
                "query_segment": segment_ids[query_idx],
                "precision_at_1": precision,
                "reciprocal_rank": reciprocal_rank,
                "first_relevant_rank": relevant_rank,
                "top_song": ranked_songs[0],
            }
        )
        bucket = per_track.setdefault(query_track, {"precision_at_1": [], "mrr": []})
        bucket["precision_at_1"].append(precision)
        bucket["mrr"].append(reciprocal_rank)

    per_track_rows = []
    for track_id, values in per_track.items():
        per_track_rows.append(
            {
                "track_id": track_id,
                "precision_at_1": float(np.mean(values["precision_at_1"])),
                "mrr": float(np.mean(values["mrr"])),
                "n_queries": len(values["precision_at_1"]),
            }
        )

    return {
        "task": TASK_LABEL,
        "relevance": "source_track_identity",
        "gallery": "songs",
        "self_exclusion": "query_excerpt_removed_from_own_song",
        "method": method,
        "method_definition": METHOD_DEFINITIONS[method],
        "topk_segments": topk if method == "topk_segment_average" else None,
        "n_queries": n_segments,
        "n_songs": n_songs,
        "chance_precision_at_1": 1.0 / n_songs,
        "precision_at_1": float(np.mean([row["precision_at_1"] for row in query_rows])),
        "mrr": float(np.mean([row["reciprocal_rank"] for row in query_rows])),
        "per_query": query_rows,
        "per_track": per_track_rows,
        "rankings": rankings,
        "song_index": song_index,
        "claim_scope": (
            "Five-track source-track identification only. "
            "Not a musical-similarity result."
        ),
    }


def candidate_song_score(
    vectors: np.ndarray,
    track_ids: list[str],
    *,
    query_idx: int,
    candidate_track: str,
    method: str,
    topk: int = TOPK_SEGMENTS,
) -> float:
    """Score one query excerpt against one candidate song after self-exclusion."""
    matrix = np.asarray(vectors, dtype=np.float64)
    members = song_candidate_members(track_ids, query_idx)[candidate_track]
    return _song_score(
        matrix,
        cosine_scores(matrix),
        query_idx=query_idx,
        members=members,
        method=method,
        topk=topk,
    )


def _song_score(
    vectors: np.ndarray,
    segment_cosine: np.ndarray,
    *,
    query_idx: int,
    members: list[int],
    method: str,
    topk: int,
) -> float:
    query_vector = vectors[query_idx]
    if method in {"mean_song_vector", "segment_centroid"}:
        song_vector = _mean_vector(vectors, members)
        pair = cosine_scores(np.vstack([query_vector, song_vector]))
        return float(pair[0, 1])
    similarities = segment_cosine[query_idx, np.asarray(members, dtype=np.int64)]
    if method == "max_segment_similarity":
        return float(np.max(similarities))
    if method == "mean_segment_similarity":
        return float(np.mean(similarities))
    if method == "topk_segment_average":
        k = min(topk, similarities.shape[0])
        top_values = np.partition(similarities, -k)[-k:]
        return float(np.mean(top_values))
    raise ValueError(f"Unknown song-level method: {method}")
