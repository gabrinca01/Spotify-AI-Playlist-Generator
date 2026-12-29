from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pytest

from music_intelligence.embeddings.store import (
    EmbeddingStore,
    TrackEmbeddingRecord,
    WindowEmbeddingRecord,
)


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


def _write_cache(store: EmbeddingStore, fingerprint: str, value: float) -> None:
    track = TrackEmbeddingRecord(
        track_id="track_1",
        encoder_name="m-a-p/MERT-v1-95M",
        encoder_revision="12af15fef9d0ac838c3f475bfbbf26d2060dd4f5",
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
        metadata={"fingerprint": fingerprint, "track_count": 1},
        tracks=[track],
        track_ids=["track_1"],
        embeddings=np.asarray([[value, value]], dtype=np.float32),
        windows=[window],
        window_track_ids=["track_1"],
        window_vectors=np.asarray([[value, value]], dtype=np.float32),
    )


def test_interrupted_replacement_keeps_the_original_cache(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    store = EmbeddingStore(tmp_path / "run")
    _write_cache(store, "original", 0.1)
    original_rename = Path.rename

    def fail_staging_rename(self: Path, target: Path) -> Path:
        if self.name.endswith(".tmp"):
            raise OSError("simulated replacement failure")
        return original_rename(self, target)

    monkeypatch.setattr(Path, "rename", fail_staging_rename)
    with pytest.raises(OSError, match="simulated replacement failure"):
        _write_cache(store, "replacement", 0.9)

    restored = EmbeddingStore(tmp_path / "run")
    assert restored.exists()
    assert restored.read_metadata()["fingerprint"] == "original"
    with np.load(tmp_path / "run" / "embeddings.npz") as payload:
        np.testing.assert_allclose(payload["embeddings"], [[0.1, 0.1]])
    assert not (tmp_path / ".run.bak").exists()
    assert not (tmp_path / ".run.tmp").exists()


def test_recover_restores_backup_when_live_directory_is_missing(tmp_path: Path) -> None:
    store = EmbeddingStore(tmp_path / "run")
    _write_cache(store, "original", 0.1)
    store.directory.rename(tmp_path / ".run.bak")
    assert not store.directory.exists()

    recovered = EmbeddingStore(tmp_path / "run")
    assert recovered.exists()
    assert recovered.read_metadata()["fingerprint"] == "original"
    assert not (tmp_path / ".run.bak").exists()
