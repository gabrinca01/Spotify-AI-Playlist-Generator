"""Odd-one-out scoring from L2-normalized cosine similarities."""

from __future__ import annotations

from collections import defaultdict
from typing import Any

import numpy as np

from music_intelligence.fma_pilot.distances import l2_normalize
from music_intelligence.mtat_similarity.metadata import TripletRecord

CHANCE_ACCURACY = 1.0 / 3.0
N_LAYERS = 13
BOOTSTRAP_SEED = 20261230
BOOTSTRAP_SAMPLES = 2000


def cosine_similarity(left: np.ndarray, right: np.ndarray) -> float:
    left_vec = np.asarray(left, dtype=np.float64)
    right_vec = np.asarray(right, dtype=np.float64)
    if not np.isfinite(left_vec).all() or not np.isfinite(right_vec).all():
        raise ValueError("Cosine similarity is undefined for non-finite vectors")
    pair = l2_normalize(np.stack([left_vec, right_vec], axis=0))
    return float(pair[0] @ pair[1])


def predict_odd_clip(clip_ids: tuple[str, str, str], vectors: dict[str, np.ndarray]) -> str:
    """Predict the odd clip as the one excluded from the most similar pair.

    Pair ties are broken by the lexicographically smallest excluded clip id.
    """
    pairs = (
        (clip_ids[0], clip_ids[1], clip_ids[2]),
        (clip_ids[0], clip_ids[2], clip_ids[1]),
        (clip_ids[1], clip_ids[2], clip_ids[0]),
    )
    scored = [(cosine_similarity(vectors[left], vectors[right]), odd) for left, right, odd in pairs]
    best = max(score for score, _odd in scored)
    candidates = sorted(odd for score, odd in scored if score == best)
    return candidates[0]


def score_triplets(
    triplets: list[TripletRecord],
    vectors_by_layer: dict[int, dict[str, np.ndarray]],
) -> dict[str, Any]:
    layer_rows: dict[int, list[dict[str, Any]]] = {layer: [] for layer in range(N_LAYERS)}
    for triplet in triplets:
        majority = triplet.majority_clip_id
        for layer in range(N_LAYERS):
            predicted = predict_odd_clip(triplet.clip_ids, vectors_by_layer[layer])
            layer_rows[layer].append(
                {
                    "triplet_id": triplet.triplet_id,
                    "clip_ids": list(triplet.clip_ids),
                    "majority_clip_id": majority,
                    "predicted_clip_id": predicted,
                    "tied_human_majority": majority is None,
                    "correct": None if majority is None else predicted == majority,
                    "total_votes": triplet.total_votes,
                    "majority_votes": None if majority is None else max(triplet.votes),
                }
            )
    return layer_rows


def accuracy_from_rows(rows: list[dict[str, Any]]) -> dict[str, Any]:
    scored = [row for row in rows if row["correct"] is not None]
    correct = sum(1 for row in scored if row["correct"])
    n = len(scored)
    return {
        "n_triplets": len(rows),
        "n_scored": n,
        "n_tied_excluded": len(rows) - n,
        "n_correct": correct,
        "accuracy": None if n == 0 else correct / n,
        "chance": CHANCE_ACCURACY,
    }


def human_agreement(triplets: list[TripletRecord]) -> dict[str, Any]:
    scored = [triplet for triplet in triplets if triplet.majority_clip_id is not None]
    votes = sum(triplet.total_votes for triplet in scored)
    majority_votes = sum(max(triplet.votes) for triplet in scored)
    return {
        "n_triplets": len(triplets),
        "n_with_unique_majority": len(scored),
        "n_tied_majority": len(triplets) - len(scored),
        "votes_on_unique_majority_triplets": votes,
        "majority_votes": majority_votes,
        "agreement": None if votes == 0 else majority_votes / votes,
        "definition": (
            "Share of votes, on triplets with a unique majority odd clip, "
            "that name that majority clip."
        ),
    }


def select_layer(validation_rows: dict[int, list[dict[str, Any]]]) -> dict[str, Any]:
    table = []
    for layer in range(N_LAYERS):
        summary = accuracy_from_rows(validation_rows[layer])
        table.append({"layer": layer, **summary})
    if all(row["accuracy"] is None for row in table):
        raise ValueError("Validation produced no scored triplets; layer selection cannot proceed")
    ranked = sorted(
        table,
        key=lambda row: (
            -1.0 if row["accuracy"] is None else -float(row["accuracy"]),
            int(row["layer"]),
        ),
    )
    selected = ranked[0]
    return {
        "selected_layer": int(selected["layer"]),
        "selection_split": "validation",
        "tie_break": "lowest_layer_index",
        "validation_table": table,
        "selected_validation_accuracy": selected["accuracy"],
    }


def component_bootstrap_interval(
    rows: list[dict[str, Any]],
    clip_to_component: dict[str, str],
    *,
    seed: int = BOOTSTRAP_SEED,
    samples: int = BOOTSTRAP_SAMPLES,
    test_component_ids: list[str] | None = None,
) -> dict[str, Any]:
    """Percentile interval from resampling clip-connected components."""
    scored = [row for row in rows if row["correct"] is not None]
    tied = [row for row in rows if row["correct"] is None]
    groups: dict[str, list[dict[str, Any]]] = defaultdict(list)
    tied_groups: dict[str, int] = defaultdict(int)
    observed_components: set[str] = set()
    for row in rows:
        components = {clip_to_component[clip_id] for clip_id in row["clip_ids"]}
        if len(components) != 1:
            raise ValueError("A triplet spans more than one component")
        component_id = next(iter(components))
        observed_components.add(component_id)
        if row["correct"] is None:
            tied_groups[component_id] += 1
        else:
            groups[component_id].append(row)
    component_ids = sorted(groups)
    universe = sorted(
        set(test_component_ids) if test_component_ids is not None else observed_components
    )
    tied_only = sorted(
        component_id
        for component_id in universe
        if component_id not in groups and tied_groups.get(component_id, 0) > 0
    )
    summary = {
        "method": "clip_connected_component_bootstrap",
        "estimand": "accuracy_on_test_triplets_with_a_unique_human_majority",
        "resampling_unit": "clip_connected_component",
        "sampling_method": "resample_scored_test_components_with_replacement",
        "confidence_interval_method": "percentile_95",
        "samples": samples,
        "seed": seed,
        "n_test_components": len(universe),
        "n_components": len(component_ids),
        "n_components_with_scored_triplets": len(component_ids),
        "n_tied_only_components": len(tied_only),
        "n_scored_triplets": len(scored),
        "n_tied_excluded_triplets": len(tied),
    }
    if not component_ids:
        return {**summary, "low": None, "high": None}
    rng = np.random.default_rng(seed)
    estimates = np.empty(samples, dtype=np.float64)
    for index in range(samples):
        drawn = rng.choice(component_ids, size=len(component_ids), replace=True)
        chosen = [row for component_id in drawn for row in groups[str(component_id)]]
        if not chosen:
            raise RuntimeError("A bootstrap draw produced an empty scored set")
        estimates[index] = sum(1 for row in chosen if row["correct"]) / len(chosen)
    low, high = np.quantile(estimates, [0.025, 0.975])
    return {
        **summary,
        "low": float(low),
        "high": float(high),
        "note": (
            "This is a component-bootstrap interval for the scored-triplet test "
            "accuracy. Tied-human-majority triplets are excluded from the estimand. "
            "Components that contain only tied triplets are counted and are not "
            "resampled. The interval does not establish generalization to all music "
            "or listeners."
        ),
    }
