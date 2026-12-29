"""Evaluate cached MERT frames. Does not load the encoder."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.experiments.run import run_cached_experiments  # noqa: E402


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--cache-dir",
        type=Path,
        default=ROOT / "data" / "processed" / "baseline-recovery" / "mert-v1-95m",
    )
    parser.add_argument(
        "--registry",
        type=Path,
        default=ROOT / "experiments" / "cached-representation-registry.jsonl",
    )
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=ROOT / "data" / "processed" / "cached-representation-experiments",
    )
    parser.add_argument("--n-bootstrap", type=int, default=10000)
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args(argv)

    summary = run_cached_experiments(
        args.cache_dir,
        registry_path=args.registry,
        output_dir=args.output_dir,
        n_bootstrap=args.n_bootstrap,
        seed=args.seed,
    )
    compact = {
        "run_id": summary["run_id"],
        "task": summary["task"],
        "encoder_run": summary["encoder_run"],
        "n_retrieval_experiments": summary["n_retrieval_experiments"],
        "n_equivalence_checks": summary["n_equivalence_checks"],
        "n_negative_results": len(summary["negative_results"]),
        "best_by_precision_then_mrr": summary["best_by_precision_then_mrr"],
    }
    print(json.dumps(compact, indent=2))
    print(f"wrote {args.output_dir / 'cached_representation_summary.json'}")
    print(f"appended {args.registry}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
