from __future__ import annotations

import json
from pathlib import Path

import numpy as np

from music_intelligence.embeddings.store import EmbeddingStore, TrackEmbeddingRecord, WindowEmbeddingRecord


def test_embedding_metadata_round_trip(tmp_path: Path) -> None:
    store = EmbeddingStore(tmp_path / "run")
    track = TrackEmbeddingRecord(
        track_id="track_1",
        encoder_name="m-a-p/MERT-v1-95M",
        encoder_revision="main",
        embedding_dimension=2,
        window_count=1,
        pooling="mean_last_hidden_state",
        extracted_at="2026-12-28T00:00:00+00:00",
        status="ok",
    )
    window = WindowEmbeddingRecord(
        track_id="track_1",
        window_index=0,
        start_sample=0,
        end_sample=10,
        valid_samples=10,
        padded=False,
        status="ok",
    )
    store.write(
        metadata={"fingerprint": "abc", "track_count": 1},
        tracks=[track],
        track_ids=["track_1"],
        embeddings=np.asarray([[0.1, 0.2]], dtype=np.float32),
        windows=[window],
        window_track_ids=["track_1"],
        window_vectors=np.asarray([[0.1, 0.2]], dtype=np.float32),
    )
    saved = json.loads((tmp_path / "run" / "tracks.jsonl").read_text(encoding="utf-8"))
    assert saved["track_id"] == "track_1"
    assert saved["embedding_dimension"] == 2
    assert saved["pooling"] == "mean_last_hidden_state"
    assert "embedding" not in saved
    with np.load(tmp_path / "run" / "embeddings.npz") as payload:
        np.testing.assert_allclose(payload["embeddings"], [[0.1, 0.2]])
    assert store.completed_track_ids() == {"track_1"}
