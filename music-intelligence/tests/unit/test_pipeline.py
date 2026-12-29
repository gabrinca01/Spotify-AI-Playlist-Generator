from __future__ import annotations

from dataclasses import replace
from pathlib import Path

import numpy as np
import pytest
from tests.conftest import manifest_row, write_manifest, write_tone

from music_intelligence.config.models import (
    AudioConfig,
    DatasetConfig,
    EncoderConfig,
    ExperimentConfig,
    OutputConfig,
    RuntimeConfig,
)
from music_intelligence.embeddings.pipeline import run_extraction
from music_intelligence.embeddings.store import EmbeddingStore
from music_intelligence.encoders.base import AudioEncoder, WindowEmbedding
from music_intelligence.exceptions import DatasetUnavailableError, MusicIntelligenceError


class FakeEncoder(AudioEncoder):
    def __init__(
        self,
        sample_rate: int = 24000,
        revision: str = "test",
        device: str = "cpu",
    ) -> None:
        self._sample_rate = sample_rate
        self._revision = revision
        self._device = device

    @property
    def name(self) -> str:
        return "fake-encoder"

    @property
    def revision(self) -> str:
        return self._revision

    @property
    def device(self) -> str:
        return self._device

    @property
    def sample_rate(self) -> int:
        return self._sample_rate

    @property
    def embedding_dimension(self) -> int:
        return 4

    @property
    def pooling(self) -> str:
        return "mean_last_hidden_state"

    def encode_windows(self, windows, batch_size, valid_samples=None):
        return [
            WindowEmbedding(
                vector=np.full(4, float(index + 1), dtype=np.float32),
                pooling=self.pooling,
            )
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
    metadata = EmbeddingStore(config.output.directory).read_metadata()
    assert metadata["encoder_revision"] == "test"
    assert metadata["encoder_requested_revision"] == "test"
    assert metadata["device"] == "cpu"
    assert metadata["requested_device"] == "cpu"


def test_replacing_audio_at_the_same_path_invalidates_the_cache(tmp_path: Path) -> None:
    audio = write_tone(tmp_path / "ok.wav", seconds=1.5)
    manifest = write_manifest(tmp_path / "manifest.jsonl", [manifest_row("ok", "ok.wav")])
    config = _config(tmp_path, manifest)
    run_extraction(config, FakeEncoder())
    write_tone(audio, seconds=2.0)
    with pytest.raises(MusicIntelligenceError, match="different configuration or manifest"):
        run_extraction(config, FakeEncoder())


@pytest.mark.parametrize(
    ("field", "value"),
    [
        ("sample_rate", 22050),
        ("channels", "stereo"),
        ("segment_duration_seconds", 4.0),
        ("segment_overlap_seconds", 1.0),
        ("incomplete_window", "drop"),
        ("min_duration_seconds", 0.5),
        ("max_duration_seconds", 800.0),
    ],
)
def test_changing_an_audio_setting_invalidates_the_cache(
    tmp_path: Path, field: str, value: object
) -> None:
    write_tone(tmp_path / "ok.wav", seconds=1.5)
    manifest = write_manifest(tmp_path / "manifest.jsonl", [manifest_row("ok", "ok.wav")])
    config = _config(tmp_path, manifest)
    run_extraction(config, FakeEncoder())
    changed = replace(config, audio=replace(config.audio, **{field: value}))
    encoder = FakeEncoder(sample_rate=changed.audio.sample_rate)
    with pytest.raises(MusicIntelligenceError, match="different configuration or manifest"):
        run_extraction(changed, encoder)


@pytest.mark.parametrize(
    ("section", "field", "value"),
    [
        ("encoder", "revision", "other-revision"),
        ("encoder", "trust_remote_code", True),
        ("runtime", "batch_size", 1),
        ("runtime", "seed", 7),
    ],
)
def test_changing_an_encoder_or_runtime_setting_invalidates_the_cache(
    tmp_path: Path, section: str, field: str, value: object
) -> None:
    write_tone(tmp_path / "ok.wav", seconds=1.5)
    manifest = write_manifest(tmp_path / "manifest.jsonl", [manifest_row("ok", "ok.wav")])
    config = _config(tmp_path, manifest)
    run_extraction(config, FakeEncoder())
    changed = replace(config, **{section: replace(getattr(config, section), **{field: value})})
    with pytest.raises(MusicIntelligenceError, match="different configuration or manifest"):
        run_extraction(changed, FakeEncoder())


def test_different_resolved_devices_produce_different_fingerprints(tmp_path: Path) -> None:
    write_tone(tmp_path / "ok.wav", seconds=1.5)
    manifest = write_manifest(tmp_path / "manifest.jsonl", [manifest_row("ok", "ok.wav")])
    base = _config(tmp_path, manifest)
    config = replace(base, runtime=replace(base.runtime, device="auto"))
    run_extraction(config, FakeEncoder(device="cpu"))
    metadata = EmbeddingStore(config.output.directory).read_metadata()
    assert metadata["device"] == "cpu"
    assert metadata["requested_device"] == "auto"
    with pytest.raises(MusicIntelligenceError, match="different configuration or manifest"):
        run_extraction(config, FakeEncoder(device="cuda"))


def test_changing_log_level_does_not_invalidate_the_cache(tmp_path: Path) -> None:
    write_tone(tmp_path / "ok.wav", seconds=1.5)
    manifest = write_manifest(tmp_path / "manifest.jsonl", [manifest_row("ok", "ok.wav")])
    config = _config(tmp_path, manifest)
    run_extraction(config, FakeEncoder())
    changed = replace(config, runtime=replace(config.runtime, log_level="DEBUG"))
    summary = run_extraction(changed, FakeEncoder())
    assert summary.skipped_existing == 1
