"""Select the FMA pilot subset from classified license strings and extract those audio files."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.fma_pilot.run import (  # noqa: E402
    confirm_subset_licenses,
    extract_pilot_audio,
)
from music_intelligence.fma_pilot.subset import (  # noqa: E402
    load_fma_tracks,
    select_pilot_subset,
    write_subset,
)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--tracks-csv",
        type=Path,
        default=ROOT / "data" / "raw" / "fma" / "fma_metadata" / "tracks.csv",
    )
    parser.add_argument(
        "--subset-path",
        type=Path,
        default=ROOT / "experiments" / "fma-pilot-subset.json",
    )
    parser.add_argument(
        "--zip-path",
        type=Path,
        default=ROOT / "data" / "raw" / "fma" / "fma_small.zip",
    )
    parser.add_argument(
        "--audio-root",
        type=Path,
        default=ROOT / "data" / "raw" / "fma" / "pilot-audio",
    )
    parser.add_argument("--skip-audio", action="store_true")
    args = parser.parse_args(argv)

    tracks = load_fma_tracks(args.tracks_csv)
    subset = select_pilot_subset(tracks)
    confirm_subset_licenses(subset)
    write_subset(args.subset_path, subset)
    extracted = []
    if not args.skip_audio:
        extracted = extract_pilot_audio(args.zip_path, subset, args.audio_root)
    print(
        json.dumps(
            {
                "n_tracks": subset["n_tracks"],
                "n_artists": subset["n_artists"],
                "genres": subset["genres"],
                "subset_path": str(args.subset_path),
                "n_extracted": len(extracted),
            },
            indent=2,
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
