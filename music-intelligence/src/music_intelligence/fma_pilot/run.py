"""Build, extract, and evaluate the FMA-small research pilot."""

from __future__ import annotations

import json
import zipfile
from pathlib import Path
from typing import Any

from music_intelligence.fma_pilot.cache import load_pooled, load_segments, validate_pilot_cache
from music_intelligence.fma_pilot.evaluate import (
    ARTIST_TASK,
    GENRE_TASK,
    labeled_track_retrieval,
    random_precision_at_k,
    source_track_identification,
    track_vectors_from_segments,
)
from music_intelligence.fma_pilot.licenses import (
    allows_research_use,
    license_family,
    needs_license_review,
    normalize_license,
)
from music_intelligence.fma_pilot.registry import append_registry, utc_now

LAYERS = tuple(range(13))
PROTOCOL = {
    "name": "all_catalog_exploratory_retrieval_probe",
    "gallery": "all_selected_tracks",
    "pilot_split_used_for_metrics": False,
    "description": (
        "All selected tracks participate in the retrieval gallery and evaluation. "
        "The artist-disjoint split is metadata for future experiments and is not "
        "used to calculate the current reported metrics. These scores are "
        "full-catalog diagnostics, not held-out generalization results."
    ),
}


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
    unresolved: list[str] = []
    for track in subset["tracks"]:
        license_text = normalize_license(track["license"])
        family = license_family(license_text)
        stored_family = track.get("license_family")
        if stored_family is not None and stored_family != family:
            raise RuntimeError(
                f"Track {track['track_id']} license family {stored_family!r} "
                f"does not match classified family {family!r} for {license_text!r}"
            )
        if needs_license_review(license_text):
            unresolved.append(f"{track['track_id']}: {license_text}")
            continue
        if not allows_research_use(license_text):
            raise RuntimeError(
                f"Track {track['track_id']} license is not in the local research "
                f"allow-list: {license_text}"
            )
    if unresolved:
        raise RuntimeError(
            "Subset contains licenses that need review before evaluation: "
            + "; ".join(unresolved)
        )


def evaluate_pilot_cache(cache_dir: Path, subset: dict[str, Any]) -> dict[str, Any]:
    confirm_subset_licenses(subset)
    cache_info = validate_pilot_cache(cache_dir, subset)
    pooled = load_pooled(cache_dir)
    segments = load_segments(cache_dir)
    n_excerpts = int(cache_info["n_excerpts_per_track"])
    source_k = n_excerpts - 1
    results: list[dict[str, Any]] = []
    genre_baseline = None
    artist_relevant = None
    for layer_idx in LAYERS:
        segment_vectors = pooled[:, layer_idx, :]
        if source_k > 0:
            source = source_track_identification(
                segment_vectors,
                [str(row["track_id"]) for row in segments],
                [str(row["artist_id"]) for row in segments],
                k=source_k,
            )
            results.append({"layer": f"H{layer_idx}", "layer_idx": layer_idx, **source})
        track_vectors, _track_ids, artist_ids, genres = track_vectors_from_segments(
            pooled, segments, layer_idx
        )
        if artist_relevant is None:
            artist_relevant = {
                artist_id: sum(other == artist_id for other in artist_ids) - 1
                for artist_id in set(artist_ids)
            }
            if any(count != 1 for count in artist_relevant.values()):
                raise RuntimeError(
                    "Artist retrieval expects exactly one same-artist candidate "
                    f"per query, found {artist_relevant}"
                )
            genre_baseline = random_precision_at_k(genres, 5)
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
        "protocol": PROTOCOL,
        "cache_validation": cache_info,
        "n_segments": len(segments),
        "n_excerpts_per_track": n_excerpts,
        "n_independent_artists": subset["n_artists"],
        "source_track_k": source_k,
        "artist_k": 1,
        "genre_k": 5,
        "genre_random_precision_at_5": genre_baseline,
        "source_track_evaluated": source_k > 0,
        "results": results,
    }


def write_evaluation(
    cache_dir: Path,
    *,
    subset: dict[str, Any],
    registry_path: Path,
    output_path: Path,
) -> dict[str, Any]:
    evaluation = evaluate_pilot_cache(cache_dir, subset)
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
        compact["protocol"] = PROTOCOL["name"]
        compact["pilot_split_used_for_metrics"] = False
        rows.append(compact)
    append_registry(registry_path, rows)
    summary = {"run_id": run_id, **evaluation}
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    return summary
