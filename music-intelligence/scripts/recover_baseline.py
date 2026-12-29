"""Run the notebook-faithful MERT baseline extraction once and cache the tensors."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.recovery.extract import (  # noqa: E402
    DEFAULT_MODEL_ID,
    DEFAULT_REVISION,
    extract_baseline,
)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--audio-dir", type=Path, default=Path(r"C:\Users\gabri\Downloads"))
    parser.add_argument(
        "--cache-dir",
        type=Path,
        default=ROOT / "data" / "processed" / "baseline-recovery" / "mert-v1-95m",
    )
    parser.add_argument("--model-id", default=DEFAULT_MODEL_ID)
    parser.add_argument("--revision", default=DEFAULT_REVISION)
    parser.add_argument("--device", default="cpu")
    args = parser.parse_args(argv)

    metadata = extract_baseline(
        audio_dir=args.audio_dir,
        cache_dir=args.cache_dir,
        model_id=args.model_id,
        revision=args.revision,
        device_name=args.device,
    )
    print(json.dumps({"cache_dir": str(args.cache_dir), "runtime": metadata["runtime"]}, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
