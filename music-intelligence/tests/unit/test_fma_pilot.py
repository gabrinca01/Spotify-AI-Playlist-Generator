from __future__ import annotations

import numpy as np
import pandas as pd

from music_intelligence.fma_pilot.evaluate import (
    artist_bootstrap_interval,
    labeled_track_retrieval,
    source_track_identification,
)
from music_intelligence.fma_pilot.licenses import allows_research_use, license_family
from music_intelligence.fma_pilot.subset import select_pilot_subset


def test_research_license_filter() -> None:
    assert allows_research_use("Creative Commons Attribution")
    assert allows_research_use("Attribution-NonCommercial-ShareAlike")
    assert allows_research_use("CC0 1.0 Universal")
    assert allows_research_use("Public Domain")
    assert allows_research_use("Art Libre")
    assert not allows_research_use("")
    assert not allows_research_use(None)
    assert not allows_research_use("Sampling Plus")
    assert not allows_research_use("Noncommercial Sampling Plus")
    assert license_family("Attribution-NonCommercial-NoDerivatives 4.0") == "cc_nd"


def _toy_tracks() -> pd.DataFrame:
    rows = []
    index = []
    genres = ("Electronic", "Folk", "Hip-Hop", "Instrumental")
    track_id = 1
    artist_id = 100
    for genre in genres:
        for _artist in range(6):
            for _track in range(3):
                index.append(track_id)
                rows.append(
                    {
                        ("set", "subset"): "small",
                        ("set", "split"): "training",
                        ("track", "genre_top"): genre,
                        ("track", "license"): "Attribution",
                        ("track", "title"): f"t{track_id}",
                        ("track", "duration"): 180.0,
                        ("artist", "id"): artist_id,
                        ("artist", "name"): f"a{artist_id}",
                    }
                )
                track_id += 1
            artist_id += 1
        # one Sampling Plus track that must be ignored
        index.append(track_id)
        rows.append(
            {
                ("set", "subset"): "small",
                ("set", "split"): "training",
                ("track", "genre_top"): genre,
                ("track", "license"): "Sampling Plus",
                ("track", "title"): f"t{track_id}",
                ("track", "duration"): 180.0,
                ("artist", "id"): artist_id,
                ("artist", "name"): f"a{artist_id}",
            }
        )
        track_id += 1
        artist_id += 1
    frame = pd.DataFrame(rows, index=index)
    frame.columns = pd.MultiIndex.from_tuples(frame.columns)
    return frame


def test_pilot_subset_is_artist_disjoint_and_seeded() -> None:
    tracks = _toy_tracks()
    first = select_pilot_subset(tracks, seed=0)
    second = select_pilot_subset(tracks, seed=0)
    assert first["n_tracks"] == 40
    assert first["n_artists"] == 20
    assert first["tracks"] == second["tracks"]
    artists_by_split = {"train": set(), "validation": set(), "test": set()}
    for row in first["tracks"]:
        assert row["research_use"] is True
        artists_by_split[row["pilot_split"]].add(row["artist_id"])
        assert row["license"] != "Sampling Plus"
    assert artists_by_split["train"].isdisjoint(artists_by_split["validation"])
    assert artists_by_split["train"].isdisjoint(artists_by_split["test"])
    assert artists_by_split["validation"].isdisjoint(artists_by_split["test"])


def test_pilot_retrieval_and_artist_bootstrap() -> None:
    vectors = np.array(
        [
            [1.0, 0.0],
            [0.9, 0.1],
            [0.0, 1.0],
            [0.1, 0.9],
        ],
        dtype=np.float64,
    )
    source = source_track_identification(
        vectors,
        ["t1", "t1", "t2", "t2"],
        ["a1", "a1", "a2", "a2"],
        k=1,
    )
    assert source["precision_at_k"] == 1.0
    artist = labeled_track_retrieval(
        vectors,
        ["a1", "a1", "a2", "a2"],
        ["a1", "a1", "a2", "a2"],
        task="fma_pilot_artist_retrieval",
        relevance="same_artist",
        k=1,
    )
    assert artist["mrr"] == 1.0
    interval = artist_bootstrap_interval([1.0, 0.5], n_bootstrap=200, seed=0)
    assert interval["unit"] == "artist"
    assert interval["n_artists"] == 2
