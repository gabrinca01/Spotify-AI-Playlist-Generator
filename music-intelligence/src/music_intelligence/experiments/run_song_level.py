"""Cache-only distance and song-level retrieval comparisons."""

from __future__ import annotations

import json
import time
from pathlib import Path
from typing import Any

import numpy as np

from music_intelligence.experiments.bootstrap import track_bootstrap_interval
from music_intelligence.experiments.distances import (
    EXTENDED_METRICS,
    fit_regularized_precision,
    mahalanobis_scores,
    prepare_vectors,
)
from music_intelligence.experiments.pooling import pool_layer_frames
from music_intelligence.experiments.registry import append_registry, utc_now
from music_intelligence.experiments.retrieval import (
    TASK_LABEL,
    ranking_agreement,
    source_track_retrieval,
)
from music_intelligence.experiments.song_retrieval import SONG_METHODS, song_level_retrieval
from music_intelligence.recovery.cache import load_cache

LAYERS = tuple(range(13))
L2_FLAGS = (False, True)
CHANCE_PRECISION_AT_4 = 4 / 24
CLAIM_SCOPE = (
    "Five-track source-track identification only. Not a musical-similarity result."
)
MAHALANOBIS_LIMITATION = (
    "Exploratory leave-one-track-out Mahalanobis only. Five independent tracks "
    "and 25 excerpts are not enough for a reliable 768-d covariance estimate. "
    "Each fit uses 20 excerpt vectors from four tracks. Those excerpts are "
    "correlated observations, not 20 independent tracks. Ledoit-Wolf shrinkage "
    "can make the matrix invertible; it does not make the estimate statistically "
    "reliable. 10,000 bootstrap draws do not increase the five-track sample."
)


def leave_one_track_out_mahalanobis_scores(
    vectors: np.ndarray,
    track_ids: list[str],
) -> tuple[np.ndarray, list[dict[str, Any]]]:
    """Score every query with covariance fit on the other tracks only.

    The five excerpts of a track stay together. Held-out query labels are
    used only to name the held-out track. They are not treated as independent
    covariance samples, and the query track's vectors are excluded from the fit.
    """
    matrix = np.asarray(vectors, dtype=np.float64)
    n_segments = matrix.shape[0]
    if len(track_ids) != n_segments:
        raise ValueError("track_ids must align with vectors")
    scores = np.zeros((n_segments, n_segments), dtype=np.float64)
    fits: list[dict[str, Any]] = []
    held_out_tracks = list(dict.fromkeys(track_ids))
    for held_out in held_out_tracks:
        fit_idx = [idx for idx, track_id in enumerate(track_ids) if track_id != held_out]
        held_out_idx = [idx for idx, track_id in enumerate(track_ids) if track_id == held_out]
        if any(track_ids[idx] == held_out for idx in fit_idx):
            raise RuntimeError(f"Held-out track {held_out} leaked into the covariance fit")
        precision, info = fit_regularized_precision(matrix[fit_idx])
        info = {
            **info,
            "held_out_track": held_out,
            "held_out_unit": "track",
            "held_out_excerpt_indices": held_out_idx,
            "n_held_out_excerpts": len(held_out_idx),
            "n_independent_fit_tracks": len({track_ids[idx] for idx in fit_idx}),
            "query_track_vectors_in_fit": False,
            "held_out_query_labels_used_as_independent": False,
            "limitation": MAHALANOBIS_LIMITATION,
        }
        fits.append(info)
        track_scores = mahalanobis_scores(matrix, precision)
        for query_idx, track_id in enumerate(track_ids):
            if track_id == held_out:
                scores[query_idx] = track_scores[query_idx]
    return scores, fits


def run_song_level_cache_experiments(
    cache_dir: Path,
    *,
    registry_path: Path,
    output_dir: Path,
    n_bootstrap: int = 10000,
    seed: int = 0,
) -> dict[str, Any]:
    cache = load_cache(cache_dir)
    frames = np.asarray(cache.frames, dtype=np.float32)
    if frames.ndim != 4:
        raise ValueError("Cached frames must have shape (n_segments, n_layers, time, dim)")
    n_segments, n_layers, _, dim = frames.shape
    if n_layers != 13:
        raise ValueError(f"Expected 13 layers H0-H12, found {n_layers}")
    if n_segments != 25:
        raise ValueError(f"Expected 25 five-track excerpts, found {n_segments}")

    output_dir.mkdir(parents=True, exist_ok=True)
    run_id = utc_now()
    distance_rows: list[dict[str, Any]] = []
    song_rows: list[dict[str, Any]] = []
    distance_rankings: dict[str, list[list[int]]] = {}
    mahalanobis_fits: list[dict[str, Any]] = []

    for layer_idx in LAYERS:
        pooled = pool_layer_frames(frames[:, layer_idx], "mean")
        for l2 in L2_FLAGS:
            vectors = prepare_vectors(pooled, l2=l2)
            loto_scores, fits = leave_one_track_out_mahalanobis_scores(
                vectors, cache.track_ids
            )
            for fit in fits:
                mahalanobis_fits.append(
                    {
                        "layer": f"H{layer_idx}",
                        "layer_idx": layer_idx,
                        "l2": l2,
                        **fit,
                    }
                )
            for metric in EXTENDED_METRICS:
                started = time.perf_counter()
                if metric == "mahalanobis":
                    retrieval = source_track_retrieval(
                        vectors,
                        cache.track_ids,
                        cache.segment_ids,
                        metric=metric,
                        scores=loto_scores,
                    )
                else:
                    retrieval = source_track_retrieval(
                        vectors,
                        cache.track_ids,
                        cache.segment_ids,
                        metric=metric,
                    )
                elapsed = time.perf_counter() - started
                exp_id = _distance_id(layer_idx, l2, metric)
                distance_rankings[exp_id] = retrieval["rankings"]
                p4_boot = track_bootstrap_interval(
                    [row["precision_at_4"] for row in retrieval["per_track"]],
                    n_bootstrap=n_bootstrap,
                    seed=seed,
                )
                mrr_boot = track_bootstrap_interval(
                    [row["mrr"] for row in retrieval["per_track"]],
                    n_bootstrap=n_bootstrap,
                    seed=seed,
                )
                distance_rows.append(
                    {
                        "experiment_id": exp_id,
                        "run_id": run_id,
                        "task": TASK_LABEL,
                        "claim_scope": CLAIM_SCOPE,
                        "kind": "distance_comparison",
                        "cache_dir": str(cache_dir),
                        "encoder_run": False,
                        "layer": f"H{layer_idx}",
                        "layer_idx": layer_idx,
                        "pooling": "mean",
                        "l2": l2,
                        "metric": metric,
                        "covariance_fit": (
                            "leave_one_track_out_ledoit_wolf"
                            if metric == "mahalanobis"
                            else None
                        ),
                        "metric_status": (
                            "exploratory" if metric == "mahalanobis" else "comparison"
                        ),
                        "limitation": (
                            MAHALANOBIS_LIMITATION if metric == "mahalanobis" else None
                        ),
                        "vector_dim": int(vectors.shape[1]),
                        "precision_at_4": retrieval["precision_at_4"],
                        "recall_at_4": retrieval["recall_at_4"],
                        "mrr": retrieval["mrr"],
                        "chance_precision_at_4": CHANCE_PRECISION_AT_4,
                        "latency_seconds": elapsed,
                        "vector_bytes": int(vectors.nbytes),
                        "per_track": retrieval["per_track"],
                        "bootstrap_precision_at_4": p4_boot,
                        "bootstrap_mrr": mrr_boot,
                        "status": "completed",
                    }
                )

        cosine_vectors = prepare_vectors(pooled, l2=True)
        for method in SONG_METHODS:
            started = time.perf_counter()
            retrieval = song_level_retrieval(
                cosine_vectors,
                cache.track_ids,
                cache.segment_ids,
                method=method,
            )
            elapsed = time.perf_counter() - started
            p1_boot = track_bootstrap_interval(
                [row["precision_at_1"] for row in retrieval["per_track"]],
                n_bootstrap=n_bootstrap,
                seed=seed,
            )
            mrr_boot = track_bootstrap_interval(
                [row["mrr"] for row in retrieval["per_track"]],
                n_bootstrap=n_bootstrap,
                seed=seed,
            )
            song_rows.append(
                {
                    "experiment_id": f"song_h{layer_idx}_{method}",
                    "run_id": run_id,
                    "task": TASK_LABEL,
                    "claim_scope": CLAIM_SCOPE,
                    "kind": "song_level_retrieval",
                    "cache_dir": str(cache_dir),
                    "encoder_run": False,
                    "layer": f"H{layer_idx}",
                    "layer_idx": layer_idx,
                    "pooling": "mean",
                    "l2": True,
                    "metric": "cosine",
                    "method": method,
                    "method_definition": retrieval["method_definition"],
                    "topk_segments": retrieval["topk_segments"],
                    "precision_at_1": retrieval["precision_at_1"],
                    "mrr": retrieval["mrr"],
                    "chance_precision_at_1": retrieval["chance_precision_at_1"],
                    "latency_seconds": elapsed,
                    "segment_vector_bytes": int(cosine_vectors.nbytes),
                    "song_vector_bytes": int(5 * dim * cosine_vectors.itemsize),
                    "per_track": retrieval["per_track"],
                    "bootstrap_precision_at_1": p1_boot,
                    "bootstrap_mrr": mrr_boot,
                    "status": "completed",
                    "rankings": retrieval["rankings"],
                }
            )

    equivalences = _distance_equivalences(distance_rankings)
    song_equivalences = _song_equivalences(song_rows)
    registry_rows = []
    for row in distance_rows:
        registry_rows.append({key: value for key, value in row.items()})
    for row in song_rows:
        registry_rows.append({key: value for key, value in row.items() if key != "rankings"})
        registry_rows[-1]["rankings"] = row["rankings"]
    for item in equivalences + song_equivalences:
        registry_rows.append(
            {
                "run_id": run_id,
                "task": TASK_LABEL,
                "kind": "ranking_equivalence",
                "status": "completed",
                **item,
            }
        )
    append_registry(registry_path, registry_rows)

    summary = {
        "run_id": run_id,
        "task": TASK_LABEL,
        "claim_scope": CLAIM_SCOPE,
        "cache_dir": str(cache_dir),
        "encoder_run": False,
        "n_distance_experiments": len(distance_rows),
        "n_song_experiments": len(song_rows),
        "n_equivalence_checks": len(equivalences) + len(song_equivalences),
        "distance_results": distance_rows,
        "song_results": [
            {key: value for key, value in row.items() if key != "rankings"}
            for row in song_rows
        ],
        "distance_equivalences": equivalences,
        "song_equivalences": song_equivalences,
        "mahalanobis_fits": mahalanobis_fits,
        "mahalanobis_limitation": MAHALANOBIS_LIMITATION,
        "memory_note": {
            "segment_vectors_float64_bytes": int(25 * dim * 8),
            "song_mean_vectors_float64_bytes": int(5 * dim * 8),
            "pairwise_segment_scores_float64_bytes": int(25 * 25 * 8),
            "frames_cache_note": (
                "Song-level scoring uses the already pooled 768-d segment vectors. "
                "It does not reload the 347 MB frame cache during ranking."
            ),
        },
    }
    summary_path = output_dir / "song_level_cache_summary.json"
    summary_path.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    return summary


def _distance_id(layer_idx: int, l2: bool, metric: str) -> str:
    l2_label = "l2_on" if l2 else "l2_off"
    return f"dist_h{layer_idx}_mean_{l2_label}_{metric}"


def _equivalence_interpretation(name: str, l2: bool) -> str:
    if name == "angular_vs_cosine":
        return (
            "Implementation sanity check. arccos is strictly decreasing on "
            "[-1, 1], so angular rankings must match cosine for non-degenerate "
            "vectors. This is not evidence that angular distance is a better metric."
        )
    if name == "euclidean_vs_cosine" and l2:
        return (
            "After L2 normalization, Euclidean and cosine rankings must match "
            "because ||u-v||^2 = 2 - 2 cos(u, v) for unit vectors."
        )
    if name == "euclidean_vs_cosine":
        return "Without L2, Euclidean rankings are not required to match cosine."
    if name == "manhattan_vs_cosine":
        return "Manhattan distance is not generally rank-equivalent to cosine."
    if name == "mahalanobis_vs_cosine":
        return (
            "Mahalanobis distance is not generally rank-equivalent to cosine. "
            "This comparison is exploratory."
        )
    return "Ranking comparison on this five-track cache."


def _distance_equivalences(rankings: dict[str, list[list[int]]]) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    comparisons = (
        ("angular_vs_cosine", False, "angular", False, "cosine"),
        ("angular_vs_cosine", True, "angular", True, "cosine"),
        ("manhattan_vs_cosine", False, "manhattan", False, "cosine"),
        ("manhattan_vs_cosine", True, "manhattan", True, "cosine"),
        ("mahalanobis_vs_cosine", False, "mahalanobis", False, "cosine"),
        ("mahalanobis_vs_cosine", True, "mahalanobis", True, "cosine"),
        ("euclidean_vs_cosine", False, "euclidean", False, "cosine"),
        ("euclidean_vs_cosine", True, "euclidean", True, "cosine"),
        ("manhattan_vs_euclidean", False, "manhattan", False, "euclidean"),
        ("manhattan_vs_euclidean", True, "manhattan", True, "euclidean"),
        ("mahalanobis_vs_euclidean", False, "mahalanobis", False, "euclidean"),
        ("mahalanobis_vs_euclidean", True, "mahalanobis", True, "euclidean"),
    )
    for layer_idx in LAYERS:
        for name, left_l2, left_metric, right_l2, right_metric in comparisons:
            left_id = _distance_id(layer_idx, left_l2, left_metric)
            right_id = _distance_id(layer_idx, right_l2, right_metric)
            agreement = ranking_agreement(rankings[left_id], rankings[right_id])
            rows.append(
                {
                    "experiment_id": f"eq_h{layer_idx}_{name}_{'l2_on' if left_l2 else 'l2_off'}",
                    "layer": f"H{layer_idx}",
                    "layer_idx": layer_idx,
                    "comparison": name,
                    "l2": left_l2,
                    "left_experiment_id": left_id,
                    "right_experiment_id": right_id,
                    "interpretation": _equivalence_interpretation(name, left_l2),
                    **agreement,
                }
            )
    return rows


def _song_equivalences(song_rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    by_key = {(row["layer_idx"], row["method"]): row for row in song_rows}
    rows: list[dict[str, Any]] = []
    for layer_idx in LAYERS:
        left = by_key[(layer_idx, "mean_song_vector")]
        right = by_key[(layer_idx, "segment_centroid")]
        identical = 0
        for left_rank, right_rank in zip(left["rankings"], right["rankings"], strict=True):
            if left_rank == right_rank:
                identical += 1
        n_queries = len(left["rankings"])
        rows.append(
            {
                "experiment_id": f"eq_song_h{layer_idx}_mean_vs_centroid",
                "layer": f"H{layer_idx}",
                "layer_idx": layer_idx,
                "comparison": "mean_song_vector_vs_segment_centroid",
                "n_queries": n_queries,
                "identical_queries": identical,
                "identical_query_fraction": identical / n_queries,
                "rankings_equivalent": identical == n_queries,
                "interpretation": (
                    "After the centroid self-comparison fix, both methods score "
                    "one query excerpt against a candidate centroid of remaining "
                    "excerpts. Identical rankings are expected, not a new finding."
                ),
            }
        )
    return rows
