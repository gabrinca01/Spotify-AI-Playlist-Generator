"""Extract MERT embeddings for a limited local sample."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.config import load_config
from music_intelligence.embeddings import run_extraction
from music_intelligence.encoders import MertEncoder
from music_intelligence.exceptions import MusicIntelligenceError
from music_intelligence.utils.logging import configure_logging


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--config", default=str(ROOT / "configs" / "default.yaml"))
    parser.add_argument("--limit", type=int, default=100)
    parser.add_argument("--force", action="store_true", help="Replace outputs from a previous run.")
    args = parser.parse_args(argv)

    try:
        config = load_config(args.config)
        configure_logging(config.runtime.log_level)
        encoder = MertEncoder(config.encoder, config.runtime.device)
        summary = run_extraction(config, encoder, limit=args.limit, force=args.force)
    except MusicIntelligenceError as exc:
        print(f"extraction: FAILED\n- {exc}")
        return 1
    except Exception as exc:
        print(f"extraction: FAILED\n- {exc}")
        return 1

    print(f"selected: {summary.selected}")
    print(f"succeeded: {summary.succeeded}")
    print(f"failed: {summary.failed}")
    print(f"skipped_existing: {summary.skipped_existing}")
    print(f"output: {summary.output_directory}")
    for track_id, reason in summary.failures:
        print(f"failure track_id={track_id} reason={reason}")
    print("extraction: OK")
    print("note: these vectors are audio representations, not mood or genre predictions")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
