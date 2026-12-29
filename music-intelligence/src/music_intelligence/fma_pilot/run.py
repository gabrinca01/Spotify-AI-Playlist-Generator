"""Build, extract, and evaluate the FMA-small research pilot."""

from __future__ import annotations

import json
import zipfile
from pathlib import Path
from typing import Any

import numpy as np

from music_intelligence.fma_pilot.evaluate import (
    ARTIST_TASK,
    GENRE_TASK,
    labeled_track_retrieval,
    source_track_identification,
    track_vectors_from_segments,
)
from music_intelligence.fma_pilot.licenses import allows_research_use, normalize_license
from music_intelligence.fma_pilot.registry import append_registry, utc_now

LAYERS = tuple(range(13))


def extract_pilot_audio(zip_path: Path, subset: dict[str, Any], audio_root: Path) -> list[str]:
    audio_root.mkdir(parents=True, exist_ok=True)
    extracted: list[str] = []
    with zipfile.ZipFile(zip_path) as archive:
        names = set(archive.namelist())
        for track in subset["tracks"]:
            member = f"fma_small/{track['audio_relpath']}"
            if member not in names:
                raise FileNotFoundError(f"Missing {member} in {zip_path}")
            target = audio_root / track["audio_relpath"]
            target.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(member) as src, target.open("wb") as dst:
                dst.write(src.read())
            extracted.append(str(target))
    return extracted


def confirm_subset_licenses(subset: dict[str, Any]) -> None:
    for track in subset["tracks"]:
        license_text = normalize_license(track["license"])
        if not allows_research_use(license_text):
            raise RuntimeError(
                f"Track {track['track_id']} license does not allow research use: {license_text}"
            )


def evaluate_pilot_cache(cache_dir: Path) -> dict[str, Any]:
    with np.load(cache_dir / "pooled.npz", allow_pickle=False) as payload:
        pooled = np.asarray(payload["pooled"], dtype=np.float32)
    segments = [
        json.loads(line)
        for line in (cache_dir / "segments.jsonl").read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]
    n_excerpts = len({row["segment_id"] for row in segments})
    results: list[dict[str, Any]] = []
    for layer_idx in LAYERS:
        segment_vectors = pooled[:, layer_idx, :]
        if n_excerpts > 1:
            source = source_track_identification(
                segment_vectors,
                [str(row["track_id"]) for row in segments],
                [str(row["artist_id"]) for row in segments],
                k=n_excerpts - 1,
            )
            results.append({"layer": f"H{layer_idx}", "layer_idx": layer_idx, **source})
        track_vectors, _track_ids, artist_ids, genres = track_vectors_from_segments(
            pooled, segments, layer_idx
        )
        artist = labeled_track_retrieval(
            track_vectors,
            artist_ids,
            artist_ids,
            task=ARTIST_TASK,
            relevance="same_artist",
            k=1,
        )
        genre = labeled_track_retrieval(
            track_vectors,
            genres,
            artist_ids,
            task=GENRE_TASK,
            relevance="same_genre_top",
            k=5,
        )
        results.append({"layer": f"H{layer_idx}", "layer_idx": layer_idx, **artist})
        results.append({"layer": f"H{layer_idx}", "layer_idx": layer_idx, **genre})
    return {
        "n_segments": len(segments),
        "n_excerpts_per_track": n_excerpts,
        "source_track_evaluated": n_excerpts > 1,
        "results": results,
    }


def write_evaluation(
    cache_dir: Path,
    *,
    registry_path: Path,
    output_path: Path,
) -> dict[str, Any]:
    evaluation = evaluate_pilot_cache(cache_dir)
    run_id = utc_now()
    rows = []
    for row in evaluation["results"]:
        compact = {
            key: value
            for key, value in row.items()
            if key not in {"per_artist_precision"}
        }
        compact["run_id"] = run_id
        compact["status"] = "completed"
        rows.append(compact)
    append_registry(registry_path, rows)
    summary = {"run_id": run_id, **evaluation}
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    return summary
