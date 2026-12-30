"""Extract frozen MERT-v1-95M clip vectors with declared 5-second windows."""

from __future__ import annotations

import platform
import time
from datetime import UTC, datetime
from pathlib import Path
from typing import Any

import librosa
import numpy as np
import torch
import transformers

from music_intelligence.mtat_similarity.cache import (
    validate_similarity_cache,
    write_similarity_cache,
)
from music_intelligence.mtat_similarity.windows import SAMPLE_RATE, clip_windows, window_declaration
from music_intelligence.recovery.extract import (
    DEFAULT_MODEL_ID,
    DEFAULT_REVISION,
    LayerHookExtractor,
    load_mert,
)
from music_intelligence.recovery.metrics import mean_pool_frames
from music_intelligence.recovery.segments import EXPECTED_FRAMES, HIDDEN_SIZE, N_LAYERS
from music_intelligence.utils.device import resolve_device
from music_intelligence.utils.hashing import sha256_file


def load_clip_waveform(path: Path) -> tuple[np.ndarray, dict[str, Any]]:
    audio, original_sr = librosa.load(path, sr=None, mono=True)
    original_samples = int(audio.shape[0])
    if original_sr != SAMPLE_RATE:
        audio = librosa.resample(audio, orig_sr=original_sr, target_sr=SAMPLE_RATE)
    waveform = np.asarray(audio, dtype=np.float32)
    return waveform, {
        "original_sample_rate": int(original_sr),
        "original_samples": original_samples,
        "duration_seconds": float(waveform.shape[0]) / float(SAMPLE_RATE),
        "sha256": sha256_file(path),
    }


def extract_similarity_clips(
    *,
    clips: list[dict[str, Any]],
    audio_root: Path,
    cache_dir: Path,
    model_id: str = DEFAULT_MODEL_ID,
    revision: str = DEFAULT_REVISION,
    device_name: str = "cpu",
) -> dict[str, Any]:
    if revision != DEFAULT_REVISION:
        raise ValueError(f"This experiment is frozen to revision {DEFAULT_REVISION}")
    cache_dir.mkdir(parents=True, exist_ok=True)
    device = resolve_device(device_name)
    load_started = time.perf_counter()
    processor, model = load_mert(model_id, revision, device)
    load_seconds = time.perf_counter() - load_started
    extractor = LayerHookExtractor(model)

    clip_ids: list[str] = []
    pooled_rows: list[np.ndarray] = []
    window_rows: list[dict[str, Any]] = []
    audio_rows: list[dict[str, Any]] = []
    skipped: list[dict[str, Any]] = []
    window_times: list[float] = []

    infer_started = time.perf_counter()
    for clip in clips:
        clip_id = str(clip["clip_id"])
        path = audio_root / clip["mp3_path"]
        if not path.is_file():
            skipped.append({"clip_id": clip_id, "reason": "missing_audio"})
            continue
        try:
            waveform, info = load_clip_waveform(path)
            windows = clip_windows(waveform)
        except Exception as exc:  # noqa: BLE001
            skipped.append({"clip_id": clip_id, "reason": "decode_error", "error": str(exc)})
            continue
        if not windows:
            skipped.append({"clip_id": clip_id, "reason": "no_windows"})
            continue

        layer_window_means: list[list[np.ndarray]] = [[] for _ in range(N_LAYERS)]
        for window in windows:
            segment = waveform[window.start_sample : window.end_sample]
            if window.padded:
                segment = np.pad(segment, (0, int(round(5.0 * SAMPLE_RATE)) - segment.shape[0]))
            inputs = processor(segment, sampling_rate=SAMPLE_RATE, return_tensors="pt")
            model_inputs = {key: value.to(device) for key, value in inputs.items()}
            started = time.perf_counter()
            frames, _diag = extractor.encode(model_inputs)
            window_times.append(time.perf_counter() - started)
            for layer, layer_frames in enumerate(frames):
                if layer_frames.shape != (EXPECTED_FRAMES, HIDDEN_SIZE):
                    raise RuntimeError(
                        "clip "
                        f"{clip_id} window {window.index} layer {layer} "
                        f"produced {layer_frames.shape}"
                    )
                layer_window_means[layer].append(mean_pool_frames(layer_frames))
            window_rows.append(
                {
                    "clip_id": clip_id,
                    "window_index": window.index,
                    "start_sample": window.start_sample,
                    "end_sample": window.end_sample,
                    "valid_samples": window.valid_samples,
                    "padded": window.padded,
                }
            )
        pooled = np.stack(
            [
                np.mean(np.stack(layer_window_means[layer], axis=0), axis=0)
                for layer in range(N_LAYERS)
            ],
            axis=0,
        )
        clip_ids.append(clip_id)
        pooled_rows.append(pooled.astype(np.float32))
        audio_rows.append(
            {"clip_id": clip_id, "path": str(path), "n_windows": len(windows), **info}
        )
        if len(clip_ids) == 1 or len(clip_ids) % 25 == 0 or len(clip_ids) == len(clips):
            print(
                f"extracted {len(clip_ids)}/{len(clips)} clips",
                flush=True,
            )

    infer_seconds = time.perf_counter() - infer_started
    if skipped:
        raise RuntimeError(f"Extraction skipped {len(skipped)} clips: {skipped[:5]}")
    pooled = np.stack(pooled_rows, axis=0)
    metadata = {
        "created_at": datetime.now(UTC).isoformat(),
        "model_id": model_id,
        "revision": revision,
        "device": str(device),
        "python": platform.python_version(),
        "torch": torch.__version__,
        "transformers": transformers.__version__,
        "windowing": window_declaration(),
        "n_clips": len(clip_ids),
        "n_layers": N_LAYERS,
        "embedding_dim": HIDDEN_SIZE,
        "n_windows": len(window_rows),
        "pooled_shape": list(pooled.shape),
        "load_seconds": load_seconds,
        "infer_seconds": infer_seconds,
        "mean_window_seconds": None if not window_times else float(np.mean(window_times)),
        "saved_frames": False,
        "audio": audio_rows,
    }
    expected_clip_ids = [str(clip["clip_id"]) for clip in clips]
    return write_similarity_cache(
        cache_dir,
        clip_ids=clip_ids,
        pooled=pooled,
        metadata=metadata,
        window_rows=window_rows,
        expected_clip_ids=expected_clip_ids,
    )


def load_pooled_cache(
    cache_dir: Path,
    expected_clip_ids: list[str],
    *,
    audio_root: Path | None = None,
    audio_paths: dict[str, str] | None = None,
) -> tuple[list[str], np.ndarray]:
    clip_ids, pooled, _metadata, _index = validate_similarity_cache(
        cache_dir,
        expected_clip_ids,
        audio_root=audio_root,
        audio_paths=audio_paths,
    )
    return clip_ids, pooled
