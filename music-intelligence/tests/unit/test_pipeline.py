from __future__ import annotations

from pathlib import Path

import numpy as np
import pytest

from music_intelligence.config.models import (
    AudioConfig,
    DatasetConfig,
    EncoderConfig,
    ExperimentConfig,
    OutputConfig,
    RuntimeConfig,
)
from music_intelligence.embeddings.pipeline import run_extraction
from music_intelligence.encoders.base import AudioEncoder, WindowEmbedding
from music_intelligence.exceptions import DatasetUnavailableError
from tests.conftest import manifest_row, write_manifest, write_tone


class FakeEncoder(AudioEncoder):
    @property
    def name(self) -> str:
        return "fake-encoder"

    @property
    def revision(self) -> str:
        return "test"

    @property
    def sample_rate(self) -> int:
        return 24000

    @property
    def embedding_dimension(self) -> int:
        return 4

    @property
    def pooling(self) -> str:
        return "mean_last_hidden_state"

    def encode_windows(self, windows, batch_size, valid_samples=None):
        return [
            WindowEmbedding(vector=np.full(4, float(index + 1), dtype=np.float32), pooling=self.pooling)
            for index, _window in enumerate(windows)
        ]


def _config(tmp_path: Path, manifest: Path) -> ExperimentConfig:
    return ExperimentConfig(
        dataset=DatasetConfig(manifest_path=manifest, audio_root=tmp_path),
        audio=AudioConfig(
            sample_rate=24000,
            channels="mono",
            segment_duration_seconds=5.0,
            segment_overlap_seconds=0.0,
            incomplete_window="pad",
            min_duration_seconds=1.0,
            max_duration_seconds=900.0,
        ),
        encoder=EncoderConfig(
            name="fake-encoder",
            revision="test",
            trust_remote_code=False,
            pooling="mean_last_hidden_state",
            local_files_only=True,
        ),
        runtime=RuntimeConfig(batch_size=2, device="cpu", seed=42, log_level="INFO"),
        output=OutputConfig(directory=tmp_path / "out"),
        source_path=tmp_path / "config.yaml",
        project_root=tmp_path,
    )


def test_pipeline_records_missing_audio_and_keeps_successes(tmp_path: Path) -> None:
    write_tone(tmp_path / "ok.wav", seconds=1.5)
    manifest = write_manifest(
        tmp_path / "manifest.jsonl",
        [
            manifest_row("ok", "ok.wav"),
            manifest_row("missing", "missing.wav"),
        ],
    )
    summary = run_extraction(_config(tmp_path, manifest), FakeEncoder(), limit=10)
    assert summary.succeeded == 1
    assert summary.failed == 1
    assert summary.failures == (("missing", "missing_file"),)
    tracks = (tmp_path / "out" / "tracks.jsonl").read_text(encoding="utf-8")
    assert '"status": "failed"' in tracks
    assert '"failure_reason": "missing_file"' in tracks


def test_pipeline_fails_when_no_local_audio_is_available(tmp_path: Path) -> None:
    manifest = write_manifest(
        tmp_path / "manifest.jsonl",
        [manifest_row("track_1", "missing.wav", audio_available=False)],
    )
    with pytest.raises(DatasetUnavailableError, match="audio_available"):
        run_extraction(_config(tmp_path, manifest), FakeEncoder())


def test_rerun_skips_completed_tracks(tmp_path: Path) -> None:
    write_tone(tmp_path / "ok.wav", seconds=1.5)
    manifest = write_manifest(tmp_path / "manifest.jsonl", [manifest_row("ok", "ok.wav")])
    config = _config(tmp_path, manifest)
    first = run_extraction(config, FakeEncoder())
    second = run_extraction(config, FakeEncoder())
    assert first.succeeded == 1
    assert second.skipped_existing == 1
    assert second.succeeded == 1
