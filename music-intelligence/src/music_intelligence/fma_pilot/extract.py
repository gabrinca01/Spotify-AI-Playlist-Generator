"""Extract pooled MERT H0-H12 vectors for the FMA pilot."""

from __future__ import annotations

import json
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

from music_intelligence.recovery.audio import slice_segment
from music_intelligence.recovery.extract import (
    DEFAULT_MODEL_ID,
    DEFAULT_REVISION,
    LayerHookExtractor,
    load_mert,
)
from music_intelligence.recovery.metrics import mean_pool_frames
from music_intelligence.recovery.segments import (
    EXPECTED_FRAMES,
    HIDDEN_SIZE,
    SAMPLE_RATE,
    notebook_segment_windows,
)
from music_intelligence.utils.device import resolve_device
from music_intelligence.utils.hashing import sha256_file

PILOT_POSITIONS = (0.2, 0.5, 0.8)
MIN_DURATION_SECONDS = 15.0


def load_pilot_waveform(path: Path) -> tuple[np.ndarray, dict[str, Any]]:
    audio, original_sr = librosa.load(path, sr=None, mono=True)
    original_samples = int(audio.shape[0])
    if original_sr != SAMPLE_RATE:
        audio = librosa.resample(audio, orig_sr=original_sr, target_sr=SAMPLE_RATE)
    waveform = np.asarray(audio, dtype=np.float32)
    duration = float(waveform.shape[0]) / float(SAMPLE_RATE)
    info = {
        "original_sample_rate": int(original_sr),
        "original_samples": original_samples,
        "duration_seconds": duration,
        "sha256": sha256_file(path),
    }
    return waveform, info


def extract_pilot(
    *,
    subset: dict[str, Any],
    audio_root: Path,
    cache_dir: Path,
    save_frames: bool,
    model_id: str = DEFAULT_MODEL_ID,
    revision: str = DEFAULT_REVISION,
    device_name: str = "cpu",
) -> dict[str, Any]:
    device = resolve_device(device_name)
    load_started = time.perf_counter()
    processor, model = load_mert(model_id, revision, device)
    load_seconds = time.perf_counter() - load_started
    extractor = LayerHookExtractor(model)

    frame_rows: list[np.ndarray] = []
    pooled_rows: list[np.ndarray] = []
    segments: list[dict[str, Any]] = []
    audio_rows: list[dict[str, Any]] = []
    segment_times: list[float] = []
    skipped: list[dict[str, Any]] = []

    infer_started = time.perf_counter()
    for track in subset["tracks"]:
        path = audio_root / track["audio_relpath"]
        if not path.is_file():
            skipped.append({"track_id": track["track_id"], "reason": "missing_audio"})
            continue
        try:
            waveform, info = load_pilot_waveform(path)
            if info["duration_seconds"] < MIN_DURATION_SECONDS:
                skipped.append(
                    {
                        "track_id": track["track_id"],
                        "reason": "too_short",
                        "duration_seconds": info["duration_seconds"],
                    }
                )
                continue
            windows = notebook_segment_windows(
                str(track["track_id"]),
                info["duration_seconds"],
                positions=PILOT_POSITIONS,
            )
        except Exception as exc:  # noqa: BLE001
            skipped.append(
                {
                    "track_id": track["track_id"],
                    "reason": "decode_error",
                    "error": str(exc),
                }
            )
            continue

        audio_rows.append(
            {
                "track_id": track["track_id"],
                "path": str(path),
                **info,
            }
        )
        for window in windows:
            segment = slice_segment(waveform, window)
            inputs = processor(segment, sampling_rate=SAMPLE_RATE, return_tensors="pt")
            model_inputs = {key: value.to(device) for key, value in inputs.items()}
            started = time.perf_counter()
            frames, _diag = extractor.encode(model_inputs)
            elapsed = time.perf_counter() - started
            segment_times.append(elapsed)
            stacked = np.stack(frames, axis=0)
            if stacked.shape[1] != EXPECTED_FRAMES or stacked.shape[2] != HIDDEN_SIZE:
                raise RuntimeError(
                    f"{track['track_id']} {window.segment_id} produced frames {stacked.shape}"
                )
            pooled = np.stack([mean_pool_frames(layer_frames) for layer_frames in frames], axis=0)
            if save_frames:
                frame_rows.append(stacked)
            pooled_rows.append(pooled)
            segments.append(
                {
                    "track_id": str(track["track_id"]),
                    "artist_id": str(track["artist_id"]),
                    "genre_top": track["genre_top"],
                    "pilot_split": track["pilot_split"],
                    "license": track["license"],
                    "segment_id": window.segment_id,
                    "position": window.position,
                    "start_seconds": window.start_seconds,
                    "end_seconds": window.end_seconds,
                    "n_frames": int(stacked.shape[1]),
                    "inference_seconds": elapsed,
                }
            )
            print(
                f"{track['track_id']} {window.segment_id} "
                f"start={window.start_seconds:.2f}s frames={stacked.shape[1]} "
                f"time={elapsed:.2f}s",
                flush=True,
            )

    infer_seconds = time.perf_counter() - infer_started
    if not pooled_rows:
        raise RuntimeError("No pilot segments were extracted")
    pooled = np.stack(pooled_rows, axis=0)
    cache_dir.mkdir(parents=True, exist_ok=True)
    np.savez_compressed(cache_dir / "pooled.npz", pooled=np.asarray(pooled, dtype=np.float32))
    frames_saved = False
    frames_shape = None
    if save_frames and frame_rows:
        frames = np.stack(frame_rows, axis=0)
        np.savez_compressed(cache_dir / "frames.npz", frames=np.asarray(frames, dtype=np.float32))
        frames_saved = True
        frames_shape = list(frames.shape)
    metadata = {
        "created_at": datetime.now(UTC).replace(microsecond=0).isoformat(),
        "model_id": model_id,
        "model_revision": revision,
        "sample_rate": SAMPLE_RATE,
        "device": str(device),
        "n_tracks_requested": subset["n_tracks"],
        "n_tracks_extracted": len(audio_rows),
        "n_segments": len(segments),
        "positions": list(PILOT_POSITIONS),
        "save_frames": frames_saved,
        "skipped": skipped,
        "audio": audio_rows,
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
            "mean_segment_seconds": float(np.mean(segment_times)),
            "n_segments": len(segment_times),
        },
        "shapes": {
            "pooled": list(pooled.shape),
            "frames": frames_shape,
        },
    }
    (cache_dir / "metadata.json").write_text(
        json.dumps(metadata, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    with (cache_dir / "segments.jsonl").open("w", encoding="utf-8") as handle:
        for row in segments:
            handle.write(json.dumps(row, sort_keys=True) + "\n")
    return metadata
