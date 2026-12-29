"""Compare recovered metrics with the historical notebook tables."""

from __future__ import annotations

from typing import Any

from music_intelligence.recovery.historical import (
    HISTORICAL_LAYER_SEPARATION,
    HISTORICAL_PER_TRACK_P4,
    HISTORICAL_RETRIEVAL,
)


def _round(value: float, digits: int) -> float:
    return float(f"{value:.{digits}f}")


def compare_layer_separation(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    recovered = {row["layer"]: row for row in rows}
    comparison = []
    for historical in HISTORICAL_LAYER_SEPARATION:
        current = recovered[historical["layer"]]
        comparison.append(
            {
                "layer": historical["layer"],
                "historical_within": historical["within"],
                "recovered_within": current["within_mean"],
                "recovered_within_rounded": _round(current["within_mean"], 4),
                "delta_within": current["within_mean"] - historical["within"],
                "historical_between": historical["between"],
                "recovered_between": current["between_mean"],
                "recovered_between_rounded": _round(current["between_mean"], 4),
                "delta_between": current["between_mean"] - historical["between"],
                "historical_gap": historical["gap"],
                "recovered_gap": current["similarity_gap"],
                "recovered_gap_rounded": _round(current["similarity_gap"], 4),
                "delta_gap": current["similarity_gap"] - historical["gap"],
                "rounded_match": (
                    _round(current["within_mean"], 4) == historical["within"]
                    and _round(current["between_mean"], 4) == historical["between"]
                    and _round(current["similarity_gap"], 4) == historical["gap"]
                ),
            }
        )
    return comparison


def compare_retrieval(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    recovered = {row["layer"]: row for row in rows}
    comparison = []
    for historical in HISTORICAL_RETRIEVAL:
        current = recovered[historical["layer"]]
        comparison.append(
            {
                "layer": historical["layer"],
                "historical_precision_at_4": historical["precision_at_4"],
                "recovered_precision_at_4": current["precision_at_4"],
                "recovered_precision_at_4_rounded": _round(current["precision_at_4"], 2),
                "delta_precision_at_4": current["precision_at_4"] - historical["precision_at_4"],
                "historical_recall_at_4": historical["recall_at_4"],
                "recovered_recall_at_4": current["recall_at_4"],
                "historical_mrr": historical["mrr"],
                "recovered_mrr": current["mrr"],
                "rounded_match": (
                    _round(current["precision_at_4"], 2) == historical["precision_at_4"]
                    and _round(current["recall_at_4"], 2) == historical["recall_at_4"]
                    and _round(current["mrr"], 2) == historical["mrr"]
                ),
            }
        )
    return comparison


def compare_per_track(rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    comparison = []
    for row in rows:
        historical = HISTORICAL_PER_TRACK_P4[row["track_id"]][row["layer"]]
        comparison.append(
            {
                "track_id": row["track_id"],
                "layer": row["layer"],
                "historical_precision_at_4": historical,
                "recovered_precision_at_4": row["precision_at_4"],
                "recovered_precision_at_4_rounded": _round(row["precision_at_4"], 2),
                "delta_precision_at_4": row["precision_at_4"] - historical,
                "rounded_match": _round(row["precision_at_4"], 2) == historical,
            }
        )
    return comparison
