"""Run cached H0-H12 pooling, distance, and retrieval comparisons."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import numpy as np

from music_intelligence.experiments.bootstrap import track_bootstrap_interval
from music_intelligence.experiments.distances import METRICS, prepare_vectors
from music_intelligence.experiments.pooling import POOLING_METHODS, pool_layer_frames
from music_intelligence.experiments.registry import append_registry, utc_now
from music_intelligence.experiments.retrieval import (
    FIVE_TRACK_CHANCE_PRECISION_AT_4,
    FIVE_TRACK_K,
    TASK_LABEL,
    ranking_agreement,
    source_track_retrieval,
    validate_five_track_cache,
)
from music_intelligence.recovery.cache import load_cache

LAYERS = tuple(range(13))
L2_FLAGS = (False, True)
CHANCE_PRECISION_AT_4 = FIVE_TRACK_CHANCE_PRECISION_AT_4
BASELINE = {
    "pooling": "mean",
    "l2": True,
    "metric": "cosine",
}


def experiment_id(
    *,
    layer_idx: int,
    pooling: str,
    l2: bool,
    metric: str,
) -> str:
    l2_label = "l2_on" if l2 else "l2_off"
    return f"h{layer_idx}_{pooling}_{l2_label}_{metric}"


def run_cached_experiments(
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
    n_segments, n_layers, _, _ = frames.shape
    cache_layout = validate_five_track_cache(
        cache.track_ids,
        n_segments=n_segments,
        n_layers=n_layers,
    )
    if cache_layout["chance_precision_at_4"] != CHANCE_PRECISION_AT_4:
        raise ValueError("Chance Precision@4 baseline does not match the validated cache layout")

    output_dir.mkdir(parents=True, exist_ok=True)
    run_id = utc_now()
    results: list[dict[str, Any]] = []
    rankings: dict[str, list[list[int]]] = {}

    for pooling in POOLING_METHODS:
        pooled_layers = [
            pool_layer_frames(frames[:, layer_idx], pooling) for layer_idx in LAYERS
        ]
        for layer_idx in LAYERS:
            pooled = pooled_layers[layer_idx]
            for l2 in L2_FLAGS:
                vectors = prepare_vectors(pooled, l2=l2)
                for metric in METRICS:
                    retrieval = source_track_retrieval(
                        vectors,
                        cache.track_ids,
                        cache.segment_ids,
                        metric=metric,
                        k=FIVE_TRACK_K,
                    )
                    exp_id = experiment_id(
                        layer_idx=layer_idx,
                        pooling=pooling,
                        l2=l2,
                        metric=metric,
                    )
                    rankings[exp_id] = retrieval["rankings"]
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
                    row = {
                        "experiment_id": exp_id,
                        "run_id": run_id,
                        "task": TASK_LABEL,
                        "claim_scope": (
                            "Five-track source-track identification only. "
                            "Not a musical-similarity result."
                        ),
                        "cache_dir": str(cache_dir),
                        "encoder_run": False,
                        "layer": f"H{layer_idx}",
                        "layer_idx": layer_idx,
                        "pooling": pooling,
                        "l2": l2,
                        "metric": metric,
                        "vector_dim": int(vectors.shape[1]),
                        "precision_at_4": retrieval["precision_at_4"],
                        "recall_at_4": retrieval["recall_at_4"],
                        "mrr": retrieval["mrr"],
                        "chance_precision_at_4": CHANCE_PRECISION_AT_4,
                        "per_track": retrieval["per_track"],
                        "bootstrap_precision_at_4": p4_boot,
                        "bootstrap_mrr": mrr_boot,
                        "status": "completed",
                    }
                    results.append(row)

    baseline_by_layer = {
        row["layer_idx"]: row
        for row in results
        if row["pooling"] == BASELINE["pooling"]
        and row["l2"] is BASELINE["l2"]
        and row["metric"] == BASELINE["metric"]
    }
    for row in results:
        baseline = baseline_by_layer[row["layer_idx"]]
        row["baseline_experiment_id"] = baseline["experiment_id"]
        row["delta_precision_at_4_vs_layer_baseline"] = (
            row["precision_at_4"] - baseline["precision_at_4"]
        )
        row["delta_mrr_vs_layer_baseline"] = row["mrr"] - baseline["mrr"]
        row["negative_vs_layer_mean_l2_cosine"] = bool(
            row["precision_at_4"] < baseline["precision_at_4"]
            or (
                row["precision_at_4"] == baseline["precision_at_4"]
                and row["mrr"] < baseline["mrr"]
            )
        )

    equivalences = _ranking_equivalences(rankings)
    registry_rows = []
    for row in results:
        registry_rows.append({key: value for key, value in row.items() if key != "per_track"})
        registry_rows[-1]["per_track"] = row["per_track"]
    for item in equivalences:
        registry_rows.append(
            {
                "experiment_id": item["experiment_id"],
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
        "cache_dir": str(cache_dir),
        "encoder_run": False,
        "n_retrieval_experiments": len(results),
        "n_equivalence_checks": len(equivalences),
        "chance_precision_at_4": CHANCE_PRECISION_AT_4,
        "baseline": BASELINE,
        "results": results,
        "equivalences": equivalences,
        "best_by_precision_then_mrr": _best_rows(results),
        "negative_results": [
            row["experiment_id"]
            for row in results
            if row["negative_vs_layer_mean_l2_cosine"]
        ],
    }
    summary_path = output_dir / "cached_representation_summary.json"
    summary_path.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    return summary


def _ranking_equivalences(rankings: dict[str, list[list[int]]]) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    comparisons = (
        ("cosine_l2_off_vs_on", "l2_off", "cosine", "l2_on", "cosine"),
        ("cosine_l2_on_vs_euclidean_l2_on", "l2_on", "cosine", "l2_on", "euclidean"),
        ("cosine_l2_off_vs_euclidean_l2_off", "l2_off", "cosine", "l2_off", "euclidean"),
        ("euclidean_l2_off_vs_on", "l2_off", "euclidean", "l2_on", "euclidean"),
        ("cosine_l2_off_vs_euclidean_l2_on", "l2_off", "cosine", "l2_on", "euclidean"),
    )
    for pooling in POOLING_METHODS:
        for layer_idx in LAYERS:
            for name, left_l2, left_metric, right_l2, right_metric in comparisons:
                left_id = f"h{layer_idx}_{pooling}_{left_l2}_{left_metric}"
                right_id = f"h{layer_idx}_{pooling}_{right_l2}_{right_metric}"
                agreement = ranking_agreement(rankings[left_id], rankings[right_id])
                rows.append(
                    {
                        "experiment_id": f"eq_{pooling}_h{layer_idx}_{name}",
                        "pooling": pooling,
                        "layer": f"H{layer_idx}",
                        "layer_idx": layer_idx,
                        "comparison": name,
                        "left_experiment_id": left_id,
                        "right_experiment_id": right_id,
                        **agreement,
                    }
                )
    return rows


def _best_rows(results: list[dict[str, Any]]) -> list[dict[str, Any]]:
    ordered = sorted(
        results,
        key=lambda row: (
            -row["precision_at_4"],
            -row["mrr"],
            row["layer_idx"],
            row["pooling"],
            row["metric"],
            row["l2"],
        ),
    )
    best: list[dict[str, Any]] = []
    seen: set[tuple[Any, ...]] = set()
    for row in ordered:
        key = (row["precision_at_4"], row["mrr"])
        if key in seen and len(best) >= 8:
            continue
        seen.add(key)
        best.append(
            {
                "experiment_id": row["experiment_id"],
                "layer": row["layer"],
                "pooling": row["pooling"],
                "l2": row["l2"],
                "metric": row["metric"],
                "precision_at_4": row["precision_at_4"],
                "mrr": row["mrr"],
            }
        )
        if len(best) >= 12:
            break
    return best
