"""MERT-v1-95M encoder.

Verified requirements from the published model card, ``config.json``, and
``preprocessor_config.json``:

- sample rate: 24000 Hz
- pre-training context: 5 seconds
- hidden size: 768
- transformer layers: 12, plus the frontend state, so hidden states have 13 layers
- feature rate: 75 Hz
- loading requires ``trust_remote_code=True``
- the feature extractor, not this pipeline, applies waveform normalisation
  (``do_normalize`` is true in the current preprocessor config)

MERT is an audio representation model. It does not produce text embeddings.
"""

from __future__ import annotations

import logging

import numpy as np
import torch
from transformers import AutoModel, Wav2Vec2FeatureExtractor

from music_intelligence.config.models import EncoderConfig
from music_intelligence.encoders.base import AudioEncoder, WindowEmbedding
from music_intelligence.encoders.pooling import POOLING_STRATEGY, mean_pool_time
from music_intelligence.exceptions import EncoderError
from music_intelligence.utils.device import resolve_device

logger = logging.getLogger(__name__)

EXPECTED_SAMPLE_RATE = 24000
EXPECTED_HIDDEN_SIZE = 768


class MertEncoder(AudioEncoder):
    def __init__(
        self,
        config: EncoderConfig,
        device: str,
        *,
        model: torch.nn.Module | None = None,
        processor: Wav2Vec2FeatureExtractor | None = None,
    ) -> None:
        if config.pooling != POOLING_STRATEGY:
            raise EncoderError(f"Unsupported pooling strategy: {config.pooling}")
        self._config = config
        self._device = resolve_device(device)
        self._processor = processor
        self._model = model
        if self._model is None or self._processor is None:
            self._load()
        assert self._model is not None
        assert self._processor is not None
        self._model.to(self._device)
        self._model.eval()
        self._resolved_revision = _resolved_revision(self._model, self._config.revision)
        self._validate_loaded_model()

    @property
    def name(self) -> str:
        return self._config.name

    @property
    def revision(self) -> str:
        return self._resolved_revision

    @property
    def requested_revision(self) -> str:
        return self._config.revision

    @property
    def device(self) -> str:
        return self._device.type

    @property
    def sample_rate(self) -> int:
        assert self._processor is not None
        return int(self._processor.sampling_rate)

    @property
    def embedding_dimension(self) -> int:
        return EXPECTED_HIDDEN_SIZE

    @property
    def pooling(self) -> str:
        return POOLING_STRATEGY

    def encode_windows(
        self,
        windows: list[np.ndarray],
        batch_size: int,
        valid_samples: list[int] | None = None,
    ) -> list[WindowEmbedding]:
        if batch_size < 1:
            raise EncoderError("batch_size must be at least 1")
        if not windows:
            return []
        lengths = valid_samples or [int(window.shape[0]) for window in windows]
        if len(lengths) != len(windows):
            raise EncoderError("valid_samples must match the number of windows")
        outputs: list[WindowEmbedding] = []
        for start in range(0, len(windows), batch_size):
            batch = windows[start : start + batch_size]
            batch_lengths = lengths[start : start + batch_size]
            outputs.extend(self._encode_batch(batch, batch_lengths))
        return outputs

    def _load(self) -> None:
        logger.info(
            "Loading encoder name=%s revision=%s local_files_only=%s",
            self._config.name,
            self._config.revision,
            self._config.local_files_only,
        )
        try:
            self._processor = Wav2Vec2FeatureExtractor.from_pretrained(
                self._config.name,
                revision=self._config.revision,
                trust_remote_code=self._config.trust_remote_code,
                local_files_only=self._config.local_files_only,
            )
            self._model = AutoModel.from_pretrained(
                self._config.name,
                revision=self._config.revision,
                trust_remote_code=self._config.trust_remote_code,
                local_files_only=self._config.local_files_only,
            )
        except Exception as exc:
            raise EncoderError(
                f"Could not load encoder {self._config.name}@{self._config.revision}: {exc}"
            ) from exc

    def _validate_loaded_model(self) -> None:
        assert self._processor is not None
        assert self._model is not None
        if int(self._processor.sampling_rate) != EXPECTED_SAMPLE_RATE:
            raise EncoderError(
                f"Encoder sample rate is {self._processor.sampling_rate}, expected {EXPECTED_SAMPLE_RATE}"
            )
        hidden = getattr(self._model.config, "hidden_size", None)
        if hidden != EXPECTED_HIDDEN_SIZE:
            raise EncoderError(f"Encoder hidden size is {hidden}, expected {EXPECTED_HIDDEN_SIZE}")
        model_rate = getattr(self._model.config, "sample_rate", None)
        if model_rate not in (None, EXPECTED_SAMPLE_RATE):
            raise EncoderError(f"Encoder config sample rate is {model_rate}, expected {EXPECTED_SAMPLE_RATE}")

    def _encode_batch(self, windows: list[np.ndarray], valid_samples: list[int]) -> list[WindowEmbedding]:
        assert self._processor is not None
        assert self._model is not None
        inputs = self._processor(
            windows,
            sampling_rate=self.sample_rate,
            return_tensors="pt",
            padding=True,
        )
        inputs = {key: value.to(self._device) for key, value in inputs.items()}
        try:
            with torch.no_grad():
                outputs = self._model(**inputs, output_hidden_states=True)
        except Exception as exc:
            raise EncoderError(f"Encoder inference failed: {exc}") from exc

        hidden = outputs.last_hidden_state
        embeddings: list[WindowEmbedding] = []
        for index, window in enumerate(windows):
            valid_frames = _valid_frame_count(self._model, valid_samples[index], int(hidden.shape[1]))
            vector = mean_pool_time(hidden[index : index + 1], valid_frames=valid_frames)[0]
            embeddings.append(WindowEmbedding(vector=vector, pooling=self.pooling))
        return embeddings


def _resolved_revision(model: torch.nn.Module, requested: str) -> str:
    """Return the checkpoint SHA recorded by the loaded model when present."""
    config = getattr(model, "config", None)
    commit = getattr(config, "_commit_hash", None)
    if isinstance(commit, str) and commit.strip():
        return commit.strip()
    return requested


def _valid_frame_count(model: torch.nn.Module, valid_samples: int, frame_count: int) -> int:
    getter = getattr(model, "_get_feat_extract_output_lengths", None)
    if callable(getter):
        length = int(getter(torch.tensor([valid_samples])).item())
        return max(1, min(length, frame_count))
    return frame_count
