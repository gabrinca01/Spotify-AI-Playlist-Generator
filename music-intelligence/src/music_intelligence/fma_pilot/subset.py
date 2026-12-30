"""Artist-disjoint FMA-small pilot subset with a fixed seed."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import numpy as np
import pandas as pd

from music_intelligence.fma_pilot.licenses import (
    LICENSE_POLICY,
    allows_research_use,
    license_family,
    normalize_license,
    permission_status,
)

PILOT_SEED = 0
PILOT_GENRES = ("Electronic", "Folk", "Hip-Hop", "Instrumental")
ARTISTS_PER_GENRE = 5
TRACKS_PER_ARTIST = 2
MIN_TRACKS_PER_ARTIST = 2
SPLIT_ARTIST_COUNTS = {"train": 3, "validation": 1, "test": 1}


def fma_audio_relpath(track_id: int) -> str:
    tid = f"{int(track_id):06d}"
    return f"{tid[:3]}/{tid}.mp3"


def load_fma_tracks(tracks_csv: Path) -> pd.DataFrame:
    tracks = pd.read_csv(tracks_csv, index_col=0, header=[0, 1])
    tracks.index = tracks.index.astype(int)
    return tracks


def eligible_small_tracks(tracks: pd.DataFrame) -> pd.DataFrame:
    small = tracks[tracks[("set", "subset")] == "small"].copy()
    license_ok = small[("track", "license")].map(allows_research_use)
    return small[license_ok]


def select_pilot_subset(
    tracks: pd.DataFrame,
    *,
    seed: int = PILOT_SEED,
    genres: tuple[str, ...] = PILOT_GENRES,
) -> dict[str, Any]:
    eligible = eligible_small_tracks(tracks)
    rng = np.random.default_rng(seed)
    selected: list[dict[str, Any]] = []
    split_artists: dict[str, list[int]] = {name: [] for name in SPLIT_ARTIST_COUNTS}

    for genre in genres:
        genre_rows = eligible[eligible[("track", "genre_top")] == genre]
        artist_counts = genre_rows.groupby(("artist", "id")).size()
        candidate_artists = sorted(
            int(artist_id)
            for artist_id, count in artist_counts.items()
            if int(count) >= MIN_TRACKS_PER_ARTIST
        )
        if len(candidate_artists) < ARTISTS_PER_GENRE:
            raise RuntimeError(
                f"{genre} has {len(candidate_artists)} artists with classified keep-list licenses "
                f"with at least {MIN_TRACKS_PER_ARTIST} tracks"
            )
        chosen = [
            int(artist_id)
            for artist_id in rng.choice(
                np.asarray(candidate_artists),
                size=ARTISTS_PER_GENRE,
                replace=False,
            )
        ]
        chosen_sorted = sorted(chosen)
        order = rng.permutation(len(chosen_sorted))
        shuffled_artists = [chosen_sorted[int(idx)] for idx in order]
        cursor = 0
        artist_split: dict[int, str] = {}
        for split_name, n_artists in SPLIT_ARTIST_COUNTS.items():
            for artist_id in shuffled_artists[cursor : cursor + n_artists]:
                artist_split[artist_id] = split_name
                split_artists[split_name].append(artist_id)
            cursor += n_artists

        for artist_id in chosen_sorted:
            artist_rows = genre_rows[genre_rows[("artist", "id")] == artist_id]
            track_ids = sorted(int(track_id) for track_id in artist_rows.index.tolist())
            picked = [
                int(track_id)
                for track_id in rng.choice(
                    np.asarray(track_ids),
                    size=TRACKS_PER_ARTIST,
                    replace=False,
                )
            ]
            for track_id in sorted(picked):
                row = tracks.loc[track_id]
                license_text = normalize_license(row[("track", "license")])
                selected.append(
                    {
                        "track_id": track_id,
                        "fma_track_id": f"{track_id:06d}",
                        "artist_id": int(artist_id),
                        "artist_name": str(row[("artist", "name")]),
                        "title": str(row[("track", "title")]),
                        "genre_top": str(row[("track", "genre_top")]),
                        "license": license_text,
                        "license_family": license_family(license_text),
                        "permission_status": permission_status(license_text),
                        "research_use": True,
                        "fma_split": str(row[("set", "split")]),
                        "pilot_split": artist_split[int(artist_id)],
                        "audio_relpath": fma_audio_relpath(track_id),
                        "metadata_duration_seconds": float(row[("track", "duration")]),
                    }
                )

    selected.sort(key=lambda row: (row["genre_top"], row["artist_id"], row["track_id"]))
    artist_ids = [row["artist_id"] for row in selected]
    if len(set(artist_ids)) != len(genres) * ARTISTS_PER_GENRE:
        raise RuntimeError("Pilot artists are not unique across the selected rows")
    return {
        "seed": seed,
        "genres": list(genres),
        "artists_per_genre": ARTISTS_PER_GENRE,
        "tracks_per_artist": TRACKS_PER_ARTIST,
        "n_tracks": len(selected),
        "n_artists": len(set(artist_ids)),
        "split_rule": (
            "Artist-disjoint within each genre: 3 train artists, 1 validation artist, "
            "1 test artist. Both tracks of an artist stay in the same split."
        ),
        "split_artists": {key: sorted(values) for key, values in split_artists.items()},
        "license_policy": dict(LICENSE_POLICY),
        "tracks": selected,
    }


def write_subset(path: Path, subset: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(subset, indent=2, sort_keys=True) + "\n", encoding="utf-8")
