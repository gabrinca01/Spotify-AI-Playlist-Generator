from __future__ import annotations

from pathlib import Path

import pytest

from music_intelligence.config import load_config
from music_intelligence.exceptions import ConfigurationError

ROOT = Path(__file__).resolve().parents[2]


def test_default_config_loads_required_settings() -> None:
    config = load_config(ROOT / "configs" / "default.yaml")
    assert config.encoder.name == "m-a-p/MERT-v1-95M"
    assert config.encoder.revision == "12af15fef9d0ac838c3f475bfbbf26d2060dd4f5"
    assert config.audio.sample_rate == 24000
    assert config.audio.segment_duration_seconds == 5.0
    assert config.runtime.device == "auto"
    assert config.runtime.batch_size == 4
    assert config.runtime.seed == 42
    assert config.dataset.manifest_path.name == "mtg-jamendo-sample.jsonl"


def test_cpu_smoke_config_pins_the_verified_mert_revision() -> None:
    config = load_config(ROOT / "configs" / "experiments" / "mert-95m-cpu-smoke.yaml")
    assert config.encoder.revision == "12af15fef9d0ac838c3f475bfbbf26d2060dd4f5"


def test_missing_config_fails(tmp_path: Path) -> None:
    with pytest.raises(ConfigurationError, match="not found"):
        load_config(tmp_path / "missing.yaml")


def test_overlap_must_be_shorter_than_the_window(tmp_path: Path) -> None:
    source = (ROOT / "configs" / "default.yaml").read_text(encoding="utf-8")
    broken = source.replace("segment_overlap_seconds: 0.0", "segment_overlap_seconds: 5.0")
    path = tmp_path / "broken.yaml"
    path.write_text(broken, encoding="utf-8")
    with pytest.raises(ConfigurationError, match="segment_overlap_seconds"):
        load_config(path)
