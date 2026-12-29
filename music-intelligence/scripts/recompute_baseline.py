"""Recompute baseline metrics from cached frames or pooled vectors. No encoder run."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.recovery.cache import load_cache, repool_cache  # noqa: E402
from music_intelligence.recovery.compare import (  # noqa: E402
    compare_layer_separation,
    compare_per_track,
    compare_retrieval,
)
from music_intelligence.recovery.metrics import (  # noqa: E402
    cosine_similarity_matrix,
    layer_separation_table,
    retrieval_metrics,
    sklearn_cosine_matrix,
)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--cache-dir",
        type=Path,
        default=ROOT / "data" / "processed" / "baseline-recovery" / "mert-v1-95m",
    )
    parser.add_argument(
        "--from-frames",
        action="store_true",
        help="Rebuild mean-pooled vectors from saved frames before scoring.",
    )
    args = parser.parse_args(argv)

    cache = load_cache(args.cache_dir)
    pooled = repool_cache(cache) if args.from_frames else cache.pooled
    if args.from_frames:
        max_abs = float(np.max(np.abs(pooled - cache.pooled)))
    else:
        max_abs = float(np.max(np.abs(repool_cache(cache) - cache.pooled)))

    cosine_delta = []
    for layer_idx in range(pooled.shape[1]):
        custom = cosine_similarity_matrix(pooled[:, layer_idx])
        sklearn_matrix = sklearn_cosine_matrix(pooled[:, layer_idx])
        cosine_delta.append(float(np.max(np.abs(custom - sklearn_matrix))))

    separation = layer_separation_table(pooled, cache.track_ids)
    retrieval = retrieval_metrics(pooled, cache.track_ids, cache.segment_ids)
    comparison = {
        "cache_dir": str(args.cache_dir),
        "pooled_source": "frames" if args.from_frames else "pooled.npz",
        "repool_max_abs_diff": max_abs,
        "cosine_implementation_max_abs_diff": cosine_delta,
        "layer_separation": separation,
        "retrieval": {
            "layers": retrieval["layers"],
            "per_track": retrieval["per_track"],
        },
        "comparison": {
            "layer_separation": compare_layer_separation(separation),
            "retrieval": compare_retrieval(retrieval["layers"]),
            "per_track": compare_per_track(retrieval["per_track"]),
        },
    }
    output_path = args.cache_dir / "metrics.json"
    output_path.write_text(json.dumps(comparison, indent=2) + "\n", encoding="utf-8")
    neighbors_path = args.cache_dir / "retrieval_neighbors.json"
    neighbors_path.write_text(json.dumps(retrieval["neighbors"], indent=2) + "\n", encoding="utf-8")
    print(json.dumps(comparison["comparison"], indent=2))
    print(f"wrote {output_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
