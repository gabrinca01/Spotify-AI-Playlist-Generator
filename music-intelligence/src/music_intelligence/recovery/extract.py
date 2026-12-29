"""Extract H0-H12 MERT representations for the notebook baseline segments."""

from __future__ import annotations

import platform
import time
from datetime import UTC, datetime
from pathlib import Path
from typing import Any

import librosa
import numpy as np
import sklearn
import torch
import transformers
from transformers import AutoModel, Wav2Vec2FeatureExtractor

from music_intelligence.recovery.audio import (
    LoadedTrack,
    load_notebook_track,
    resolve_track_paths,
    slice_segment,
)
from music_intelligence.recovery.cache import save_cache
from music_intelligence.recovery.metrics import mean_pool_frames
from music_intelligence.recovery.segments import EXPECTED_FRAMES, HIDDEN_SIZE, N_LAYERS, SAMPLE_RATE
from music_intelligence.utils.device import resolve_device

DEFAULT_MODEL_ID = "m-a-p/MERT-v1-95M"
DEFAULT_REVISION = "12af15fef9d0ac838c3f475bfbbf26d2060dd4f5"


class LayerHookExtractor:
    """Capture H0-H12 with the same hooks used by Untitled0.ipynb."""

    def __init__(self, model: torch.nn.Module) -> None:
        self.model = model
        self.captured: dict[int, torch.Tensor] = {}
        self._handles: list[Any] = []

    def _capture_initial(self, module: torch.nn.Module, inputs: tuple[Any, ...]) -> None:
        self.captured[0] = inputs[0].detach()

    def _make_hook(self, index: int):
        def hook(module: torch.nn.Module, inputs: tuple[Any, ...], output: Any) -> None:
            state = output[0] if isinstance(output, tuple) else output
            self.captured[index] = state.detach()

        return hook

    def encode(
        self, model_inputs: dict[str, torch.Tensor]
    ) -> tuple[list[np.ndarray], dict[str, float]]:
        self.captured = {}
        layers = self.model.encoder.layers
        handles = [layers[0].register_forward_pre_hook(self._capture_initial)]
        for index, layer in enumerate(layers):
            handles.append(layer.register_forward_hook(self._make_hook(index + 1)))
        try:
            with torch.inference_mode():
                outputs = self.model(**model_inputs, output_hidden_states=True)
        finally:
            for handle in handles:
                handle.remove()
        if len(self.captured) != N_LAYERS:
            raise RuntimeError(f"Expected {N_LAYERS} representations, got {len(self.captured)}")
        frames = [
            self.captured[index][0].detach().cpu().numpy().astype(np.float32)
            for index in range(N_LAYERS)
        ]
        diagnostics = {
            "h12_vs_last_hidden_max_abs": float(
                torch.max(torch.abs(self.captured[12] - outputs.last_hidden_state)).item()
            )
        }
        hidden_states = getattr(outputs, "hidden_states", None)
        if hidden_states is not None and len(hidden_states) == N_LAYERS:
            diagnostics["h0_vs_hidden_states0_max_abs"] = float(
                torch.max(torch.abs(self.captured[0] - hidden_states[0])).item()
            )
            diagnostics["h12_vs_hidden_states12_max_abs"] = float(
                torch.max(torch.abs(self.captured[12] - hidden_states[12])).item()
            )
        return frames, diagnostics


def load_mert(model_id: str, revision: str, device: torch.device) -> tuple[Any, torch.nn.Module]:
    processor = Wav2Vec2FeatureExtractor.from_pretrained(
        model_id,
        revision=revision,
        trust_remote_code=True,
    )
    model = AutoModel.from_pretrained(
        model_id,
        revision=revision,
        trust_remote_code=True,
    )
    model.to(device)
    model.eval()
    return processor, model


def extract_baseline(
    *,
    audio_dir: Path,
    cache_dir: Path,
    model_id: str = DEFAULT_MODEL_ID,
    revision: str = DEFAULT_REVISION,
    device_name: str = "cpu",
) -> dict[str, Any]:
    device = resolve_device(device_name)
    load_started = time.perf_counter()
    processor, model = load_mert(model_id, revision, device)
    load_seconds = time.perf_counter() - load_started
    extractor = LayerHookExtractor(model)

    tracks: list[LoadedTrack] = []
    for spec, path in resolve_track_paths(audio_dir):
        tracks.append(load_notebook_track(path, spec["track_id"], spec["label"]))

    frame_rows: list[np.ndarray] = []
    pooled_rows: list[np.ndarray] = []
    segments: list[dict[str, Any]] = []
    diagnostics: list[dict[str, Any]] = []
    infer_started = time.perf_counter()
    segment_times: list[float] = []

    for track in tracks:
        for window in track.windows:
            segment = slice_segment(track.waveform_24k, window)
            inputs = processor(segment, sampling_rate=SAMPLE_RATE, return_tensors="pt")
            model_inputs = {key: value.to(device) for key, value in inputs.items()}
            started = time.perf_counter()
            frames, diag = extractor.encode(model_inputs)
            elapsed = time.perf_counter() - started
            segment_times.append(elapsed)
            stacked = np.stack(frames, axis=0)
            if stacked.shape[1] != EXPECTED_FRAMES or stacked.shape[2] != HIDDEN_SIZE:
                raise RuntimeError(
                    f"{track.track_id} {window.segment_id} produced frames {stacked.shape}, "
                    f"expected ({N_LAYERS}, {EXPECTED_FRAMES}, {HIDDEN_SIZE})"
                )
            pooled = np.stack([mean_pool_frames(layer_frames) for layer_frames in frames], axis=0)
            frame_rows.append(stacked)
            pooled_rows.append(pooled)
            segments.append(
                {
                    "track_id": track.track_id,
                    "label": track.label,
                    "segment_id": window.segment_id,
                    "position": window.position,
                    "start_seconds": window.start_seconds,
                    "end_seconds": window.end_seconds,
                    "start_sample": window.start_sample,
                    "end_sample": window.end_sample,
                    "n_frames": int(stacked.shape[1]),
                    "inference_seconds": elapsed,
                }
            )
            diagnostics.append(
                {
                    "track_id": track.track_id,
                    "segment_id": window.segment_id,
                    **diag,
                }
            )
            print(
                f"{track.track_id} {window.segment_id} "
                f"start={window.start_seconds:.2f}s frames={stacked.shape[1]} "
                f"time={elapsed:.2f}s",
                flush=True,
            )

    infer_seconds = time.perf_counter() - infer_started
    frames = np.stack(frame_rows, axis=0)
    pooled = np.stack(pooled_rows, axis=0)
    metadata = {
        "created_at": datetime.now(UTC).replace(microsecond=0).isoformat(),
        "model_id": model_id,
        "model_revision": revision,
        "sample_rate": SAMPLE_RATE,
        "device": str(device),
        "preprocessing": {
            "loader": "librosa.load(sr=None, mono=True)",
            "resample": "librosa.resample default",
            "segment_duration_seconds": 5.0,
            "relative_positions": [0.1, 0.3, 0.5, 0.7, 0.9],
            "start_rule": "position * (duration_seconds - 5.0)",
            "start_sample": "int(start_seconds * 24000)",
            "processor_do_normalize": bool(getattr(processor, "do_normalize", True)),
            "layer_capture": "H0 pre-hook on encoder.layers[0]; H1-H12 forward hooks",
            "pooling": "mean over time frames",
        },
        "audio": [
            {
                "track_id": track.track_id,
                "label": track.label,
                "path": str(track.path),
                "sha256": track.sha256,
                "original_sample_rate": track.original_sample_rate,
                "original_samples": track.original_samples,
                "duration_seconds": track.duration_seconds,
            }
            for track in tracks
        ],
        "software": {
            "python": platform.python_version(),
            "platform": platform.platform(),
            "torch": torch.__version__,
            "transformers": transformers.__version__,
            "librosa": librosa.__version__,
            "numpy": np.__version__,
            "sklearn": sklearn.__version__,
            "cuda_available": bool(torch.cuda.is_available()),
        },
        "runtime": {
            "model_load_seconds": load_seconds,
            "inference_seconds": infer_seconds,
            "segment_seconds": segment_times,
            "mean_segment_seconds": float(np.mean(segment_times)),
            "n_segments": len(segment_times),
        },
        "diagnostics": diagnostics,
        "shapes": {
            "frames": list(frames.shape),
            "pooled": list(pooled.shape),
        },
    }
    save_cache(cache_dir, frames=frames, pooled=pooled, metadata=metadata, segments=segments)
    return metadata
