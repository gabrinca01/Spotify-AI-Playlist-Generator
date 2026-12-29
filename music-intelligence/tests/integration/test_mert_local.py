"""Optional check against a local MERT checkpoint and a local audio file.

Enable with:
  MUSIC_INTELLIGENCE_RUN_INTEGRATION=1
  MUSIC_INTELLIGENCE_SAMPLE_AUDIO=path/to/file.wav
"""

from __future__ import annotations

import os
from pathlib import Path

import pytest

from music_intelligence.audio.preprocess import preprocess_recording
from music_intelligence.config import load_config
from music_intelligence.encoders import MertEncoder

ROOT = Path(__file__).resolve().parents[2]


@pytest.mark.integration
def test_local_mert_encodes_one_window() -> None:
    if os.environ.get("MUSIC_INTELLIGENCE_RUN_INTEGRATION") != "1":
        pytest.skip("Set MUSIC_INTELLIGENCE_RUN_INTEGRATION=1 to run the local encoder check")
    sample = os.environ.get("MUSIC_INTELLIGENCE_SAMPLE_AUDIO", "")
    if not sample or not Path(sample).is_file():
        pytest.skip("MUSIC_INTELLIGENCE_SAMPLE_AUDIO must point at a local audio file")

    config = load_config(ROOT / "configs" / "default.yaml")
    encoder = MertEncoder(config.encoder, "cpu")
    processed = preprocess_recording(Path(sample), config.audio)
    encoded = encoder.encode_windows(
        [processed.windows[0].samples],
        batch_size=1,
        valid_samples=[processed.windows[0].valid_samples],
    )
    assert len(encoded) == 1
    assert encoded[0].vector.shape == (encoder.embedding_dimension,)
    assert encoded[0].pooling == "mean_last_hidden_state"
