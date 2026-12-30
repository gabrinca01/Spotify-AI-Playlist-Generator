"""Run the MagnaTagATune human-similarity experiment stages."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))

from music_intelligence.mtat_similarity.archives import (  # noqa: E402
    concatenate_split_zip,
    extract_required_clips,
    sha256_file,
)
from music_intelligence.mtat_similarity.extract import extract_similarity_clips  # noqa: E402
from music_intelligence.mtat_similarity.metadata import validate_similarity_tables  # noqa: E402
from music_intelligence.mtat_similarity.run import (  # noqa: E402
    build_manifest_and_split,
    evaluate_cached_similarity,
)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stage", choices=("validate", "freeze", "unpack", "extract", "score"))
    parser.add_argument(
        "--comparisons",
        type=Path,
        default=ROOT / "data" / "raw" / "magnatagatune" / "metadata" / "comparisons_final.csv",
    )
    parser.add_argument(
        "--clip-info",
        type=Path,
        default=ROOT / "data" / "raw" / "magnatagatune" / "metadata" / "clip_info_final.csv",
    )
    parser.add_argument(
        "--archive-dir",
        type=Path,
        default=ROOT / "data" / "raw" / "magnatagatune" / "archives",
    )
    parser.add_argument(
        "--audio-root",
        type=Path,
        default=ROOT / "data" / "raw" / "magnatagatune" / "similarity-audio",
    )
    parser.add_argument(
        "--manifest",
        type=Path,
        default=ROOT / "data" / "manifests" / "magnatagatune-similarity.jsonl",
    )
    parser.add_argument(
        "--split",
        type=Path,
        default=ROOT / "data" / "splits" / "magnatagatune-similarity-split.json",
    )
    parser.add_argument(
        "--cache-dir",
        type=Path,
        default=ROOT / "data" / "processed" / "magnatagatune-similarity" / "mert-v1-95m",
    )
    parser.add_argument(
        "--results",
        type=Path,
        default=ROOT / "data" / "processed" / "magnatagatune-similarity" / "results.json",
    )
    parser.add_argument("--device", default="cpu")
    parser.add_argument(
        "--replace-frozen-split",
        action="store_true",
        help="Overwrite an existing frozen manifest and split after an explicit decision.",
    )
    args = parser.parse_args(argv)

    if args.stage == "validate":
        report = validate_similarity_tables(args.comparisons, args.clip_info)
        printable = {
            key: value for key, value in report.items() if key not in {"clips", "triplets"}
        }
        print(json.dumps(printable, indent=2))
        return 0
    if args.stage == "freeze":
        payload = build_manifest_and_split(
            comparisons_path=args.comparisons,
            clip_info_path=args.clip_info,
            manifest_path=args.manifest,
            split_path=args.split,
            audio_root=args.audio_root,
            replace_frozen_split=args.replace_frozen_split,
        )
        print(json.dumps(payload["split"], indent=2))
        return 0
    if args.stage == "unpack":
        zip_path = args.archive_dir / "mp3.zip"
        concatenate_split_zip(args.archive_dir, zip_path)
        frozen = json.loads(args.split.read_text(encoding="utf-8"))
        required = []
        with args.manifest.open(encoding="utf-8") as handle:
            for line in handle:
                required.append(json.loads(line)["audio_path"])
        summary = extract_required_clips(zip_path, required, args.audio_root)
        summary["archive_sha256"] = {
            name: sha256_file(args.archive_dir / name)
            for name in ("mp3.zip.001", "mp3.zip.002", "mp3.zip.003")
        }
        summary["n_split_clips"] = len(frozen["clip_split"])
        print(json.dumps(summary, indent=2))
        return 0
    if args.stage == "extract":
        clips = []
        with args.manifest.open(encoding="utf-8") as handle:
            for line in handle:
                row = json.loads(line)
                clips.append({"clip_id": row["track_id"], "mp3_path": row["audio_path"]})
        metadata = extract_similarity_clips(
            clips=clips,
            audio_root=args.audio_root,
            cache_dir=args.cache_dir,
            device_name=args.device,
        )
        printable = {key: value for key, value in metadata.items() if key != "audio"}
        print(json.dumps(printable, indent=2))
        return 0
    results = evaluate_cached_similarity(
        split_path=args.split,
        cache_dir=args.cache_dir,
        output_path=args.results,
        manifest_path=args.manifest,
        comparisons_path=args.comparisons,
        clip_info_path=args.clip_info,
        audio_root=args.audio_root,
    )
    print(json.dumps(results, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
