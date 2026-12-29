"""Validate a local JSONL manifest and report missing or unreadable audio."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.audio.loader import load_audio
from music_intelligence.config import load_config
from music_intelligence.exceptions import AudioProcessingError, MusicIntelligenceError
from music_intelligence.ingestion import load_manifest
from music_intelligence.utils.logging import configure_logging


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--config", default=str(ROOT / "configs" / "default.yaml"))
    args = parser.parse_args(argv)

    try:
        config = load_config(args.config)
        configure_logging(config.runtime.log_level)
        records = load_manifest(config.dataset.manifest_path, config.dataset.audio_root)
    except MusicIntelligenceError as exc:
        print(f"dataset: FAILED\n- {exc}")
        return 1

    missing = 0
    unreadable = 0
    available = 0
    for record in records:
        if not record.audio_available:
            continue
        available += 1
        try:
            load_audio(record.resolved_audio_path)
        except AudioProcessingError as exc:
            if exc.reason == "missing_file":
                missing += 1
            else:
                unreadable += 1
            print(f"track_id={record.track_id} status=failed reason={exc.reason}")

    print(f"records: {len(records)}")
    print(f"marked_available: {available}")
    print(f"missing_files: {missing}")
    print(f"unreadable_files: {unreadable}")
    if available == 0:
        print("dataset: FAILED")
        print("- No records are marked audio_available. Add local files before extraction.")
        return 1
    if missing or unreadable:
        print("dataset: FAILED")
        return 1
    print("dataset: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
