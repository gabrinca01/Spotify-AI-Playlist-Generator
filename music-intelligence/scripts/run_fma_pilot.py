"""Run MERT once on the FMA pilot and evaluate retrieval probes."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.fma_pilot.extract import extract_pilot  # noqa: E402
from music_intelligence.fma_pilot.run import write_evaluation  # noqa: E402


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--subset-path",
        type=Path,
        default=ROOT / "experiments" / "fma-pilot-subset.json",
    )
    parser.add_argument(
        "--audio-root",
        type=Path,
        default=ROOT / "data" / "raw" / "fma" / "pilot-audio",
    )
    parser.add_argument(
        "--cache-dir",
        type=Path,
        default=ROOT / "data" / "processed" / "fma-pilot" / "mert-v1-95m",
    )
    parser.add_argument(
        "--registry",
        type=Path,
        default=ROOT / "experiments" / "fma-pilot-registry.jsonl",
    )
    parser.add_argument(
        "--output-path",
        type=Path,
        default=ROOT / "data" / "processed" / "fma-pilot" / "evaluation.json",
    )
    parser.add_argument("--device", default="cpu")
    parser.add_argument("--save-frames", action="store_true")
    parser.add_argument("--skip-extract", action="store_true")
    args = parser.parse_args(argv)

    subset = json.loads(args.subset_path.read_text(encoding="utf-8"))
    metadata = None
    if not args.skip_extract:
        metadata = extract_pilot(
            subset=subset,
            audio_root=args.audio_root,
            cache_dir=args.cache_dir,
            save_frames=args.save_frames,
            device_name=args.device,
        )
    summary = write_evaluation(
        args.cache_dir,
        subset=subset,
        registry_path=args.registry,
        output_path=args.output_path,
    )
    compact = {
        "n_tracks": subset["n_tracks"],
        "n_segments": summary["n_segments"],
        "source_track_evaluated": summary["source_track_evaluated"],
        "runtime": None if metadata is None else metadata["runtime"],
        "n_results": len(summary["results"]),
    }
    print(json.dumps(compact, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
