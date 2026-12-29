"""Extract recording embeddings from a local manifest."""

from __future__ import annotations

import json
import logging
import random
from dataclasses import dataclass

import numpy as np
import torch

from music_intelligence.audio.preprocess import preprocess_recording
from music_intelligence.config.models import ExperimentConfig
from music_intelligence.embeddings.store import (
    EmbeddingStore,
    TrackEmbeddingRecord,
    WindowEmbeddingRecord,
    utc_now,
)
from music_intelligence.encoders.base import AudioEncoder
from music_intelligence.encoders.pooling import mean_pool_windows
from music_intelligence.exceptions import (
    AudioProcessingError,
    DatasetUnavailableError,
    MusicIntelligenceError,
)
from music_intelligence.ingestion.manifest import ManifestRecord, load_manifest
from music_intelligence.utils.device import resolve_device
from music_intelligence.utils.hashing import sha256_file, sha256_text

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class ExtractionSummary:
    selected: int
    succeeded: int
    failed: int
    skipped_existing: int
    output_directory: str
    failures: tuple[tuple[str, str], ...]


def run_extraction(
    config: ExperimentConfig,
    encoder: AudioEncoder,
    *,
    limit: int | None = None,
    force: bool = False,
) -> ExtractionSummary:
    """Validate local audio and write embeddings for up to ``limit`` recordings."""
    _seed(config.runtime.seed)
    if config.audio.sample_rate != encoder.sample_rate:
        raise MusicIntelligenceError(
            f"Config sample rate {config.audio.sample_rate} does not match "
            f"encoder sample rate {encoder.sample_rate}"
        )

    records = load_manifest(config.dataset.manifest_path, config.dataset.audio_root)
    selected = _select(records, limit)
    if not selected:
        raise DatasetUnavailableError(
            "No manifest records are marked audio_available. "
            "Download a small local sample and set audio_available to true. "
            "The pipeline does not download audio or create placeholder tracks."
        )

    fingerprint = _fingerprint(config, encoder, selected)
    store = EmbeddingStore(config.output.directory)
    previous_tracks: list[TrackEmbeddingRecord] = []
    previous_vectors = np.zeros((0, encoder.embedding_dimension), dtype=np.float32)
    previous_ids: list[str] = []
    previous_windows: list[WindowEmbeddingRecord] = []
    previous_window_ids: list[str] = []
    previous_window_vectors = np.zeros((0, encoder.embedding_dimension), dtype=np.float32)
    skip_ids: set[str] = set()

    if store.exists() and not force:
        metadata = store.read_metadata()
        if metadata.get("fingerprint") != fingerprint:
            raise MusicIntelligenceError(
                f"Output directory {config.output.directory} already contains a run with a "
                "different configuration or manifest. Re-run with --force to replace it."
            )
        previous_tracks, previous_vectors, previous_ids = store.load_successes()
        previous_windows, previous_window_ids, previous_window_vectors = _load_windows(store)
        skip_ids = set(previous_ids)

    track_records = list(previous_tracks)
    track_ids = list(previous_ids)
    vectors = [previous_vectors[index] for index in range(len(previous_ids))]
    window_records = list(previous_windows)
    window_ids = list(previous_window_ids)
    window_vectors = [previous_window_vectors[index] for index in range(len(previous_window_ids))]
    failures: list[tuple[str, str]] = []
    skipped = 0
    succeeded_now = 0

    for position, record in enumerate(selected, start=1):
        if record.track_id in skip_ids:
            skipped += 1
            logger.info("Skipping already extracted track_id=%s", record.track_id)
            continue
        logger.info("Processing %s/%s track_id=%s", position, len(selected), record.track_id)
        try:
            processed = preprocess_recording(record.resolved_audio_path, config.audio)
            encoded = encoder.encode_windows(
                [window.samples for window in processed.windows],
                config.runtime.batch_size,
                valid_samples=[window.valid_samples for window in processed.windows],
            )
            window_embeddings = [item.vector for item in encoded]
            recording = mean_pool_windows(window_embeddings)
        except AudioProcessingError as exc:
            failures.append((record.track_id, exc.reason))
            track_records.append(_failed(record.track_id, encoder, exc.reason))
            logger.warning("Failed track_id=%s reason=%s", record.track_id, exc.reason)
            continue
        except Exception as exc:
            failures.append((record.track_id, "encoder_failure"))
            track_records.append(_failed(record.track_id, encoder, "encoder_failure"))
            logger.warning("Failed track_id=%s reason=encoder_failure detail=%s", record.track_id, exc)
            continue

        extracted_at = utc_now()
        track_records.append(
            TrackEmbeddingRecord(
                track_id=record.track_id,
                encoder_name=encoder.name,
                encoder_revision=encoder.revision,
                embedding_dimension=int(recording.shape[0]),
                window_count=len(processed.windows),
                pooling=encoder.pooling,
                extracted_at=extracted_at,
                status="ok",
            )
        )
        track_ids.append(record.track_id)
        vectors.append(recording)
        for window, vector in zip(processed.windows, window_embeddings, strict=True):
            window_records.append(
                WindowEmbeddingRecord(
                    track_id=record.track_id,
                    window_index=window.index,
                    start_sample=window.start_sample,
                    end_sample=window.end_sample,
                    valid_samples=window.valid_samples,
                    padded=window.padded,
                    status="ok",
                )
            )
            window_ids.append(record.track_id)
            window_vectors.append(vector)
        succeeded_now += 1

    embedding_matrix = (
        np.stack(vectors, axis=0).astype(np.float32)
        if vectors
        else np.zeros((0, encoder.embedding_dimension), dtype=np.float32)
    )
    window_matrix = (
        np.stack(window_vectors, axis=0).astype(np.float32)
        if window_vectors
        else np.zeros((0, encoder.embedding_dimension), dtype=np.float32)
    )
    store.write(
        metadata={
            "fingerprint": fingerprint,
            "encoder_name": encoder.name,
            "encoder_revision": encoder.revision,
            "encoder_requested_revision": getattr(encoder, "requested_revision", encoder.revision),
            "pooling": encoder.pooling,
            "sample_rate": encoder.sample_rate,
            "device": _resolved_device(encoder, config),
            "requested_device": config.runtime.device,
            "segment_duration_seconds": config.audio.segment_duration_seconds,
            "segment_overlap_seconds": config.audio.segment_overlap_seconds,
            "incomplete_window": config.audio.incomplete_window,
            "manifest_path": str(config.dataset.manifest_path),
            "manifest_sha256": sha256_file(config.dataset.manifest_path),
            "config_path": str(config.source_path),
            "written_at": utc_now(),
            "track_count": len(track_ids),
        },
        tracks=track_records,
        track_ids=track_ids,
        embeddings=embedding_matrix,
        windows=window_records,
        window_track_ids=window_ids,
        window_vectors=window_matrix,
    )

    succeeded = len(track_ids)
    summary = ExtractionSummary(
        selected=len(selected),
        succeeded=succeeded,
        failed=len(failures),
        skipped_existing=skipped,
        output_directory=str(config.output.directory),
        failures=tuple(failures),
    )
    if succeeded == 0:
        raise DatasetUnavailableError(
            "No embeddings were written. Check that the manifest points at readable local audio. "
            f"Failures: {failures or 'none recorded'}."
        )
    return summary


def _select(records: list[ManifestRecord], limit: int | None) -> list[ManifestRecord]:
    available = [record for record in records if record.audio_available]
    if limit is None:
        return available
    if limit < 1:
        raise MusicIntelligenceError("limit must be at least 1")
    return available[:limit]


def _fingerprint(
    config: ExperimentConfig,
    encoder: AudioEncoder,
    selected: list[ManifestRecord],
) -> str:
    """Hash every setting and audio file that can change extracted embeddings.

    Log level, output directory, and config path do not affect embeddings and
    are omitted. Audio bytes are hashed so replacing a file at the same path
    invalidates the cache. Device is the resolved cpu or cuda value, not auto.
    """
    audio_files = []
    for record in selected:
        path = record.resolved_audio_path
        audio_files.append(
            {
                "track_id": record.track_id,
                "audio_sha256": sha256_file(path) if path.is_file() else "missing",
            }
        )
    payload = {
        "audio": {
            "channels": config.audio.channels,
            "incomplete_window": config.audio.incomplete_window,
            "max_duration_seconds": config.audio.max_duration_seconds,
            "min_duration_seconds": config.audio.min_duration_seconds,
            "sample_rate": config.audio.sample_rate,
            "segment_duration_seconds": config.audio.segment_duration_seconds,
            "segment_overlap_seconds": config.audio.segment_overlap_seconds,
        },
        "audio_files": audio_files,
        "encoder": {
            "name": encoder.name,
            "pooling": encoder.pooling,
            "requested_revision": config.encoder.revision,
            "revision": encoder.revision,
            "trust_remote_code": config.encoder.trust_remote_code,
        },
        "manifest_sha256": sha256_file(config.dataset.manifest_path),
        "runtime": {
            "batch_size": config.runtime.batch_size,
            "device": _resolved_device(encoder, config),
            "seed": config.runtime.seed,
        },
        "selected_track_ids": [record.track_id for record in selected],
    }
    return sha256_text(json.dumps(payload, sort_keys=True, separators=(",", ":")))


def _resolved_device(encoder: AudioEncoder, config: ExperimentConfig) -> str:
    """Return cpu or cuda. Never fingerprint the unresolved value auto."""
    exposed = getattr(encoder, "device", None)
    if isinstance(exposed, str) and exposed.strip() and exposed.strip().lower() != "auto":
        return exposed.strip().lower()
    return resolve_device(config.runtime.device).type


def _failed(track_id: str, encoder: AudioEncoder, reason: str) -> TrackEmbeddingRecord:
    return TrackEmbeddingRecord(
        track_id=track_id,
        encoder_name=encoder.name,
        encoder_revision=encoder.revision,
        embedding_dimension=encoder.embedding_dimension,
        window_count=0,
        pooling=encoder.pooling,
        extracted_at=utc_now(),
        status="failed",
        failure_reason=reason,
    )


def _load_windows(
    store: EmbeddingStore,
) -> tuple[list[WindowEmbeddingRecord], list[str], np.ndarray]:
    path = store.directory / "windows.jsonl"
    archive = store.directory / "windows.npz"
    if not path.is_file() or not archive.is_file():
        return [], [], np.zeros((0, 0), dtype=np.float32)
    records: list[WindowEmbeddingRecord] = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip():
            payload = json.loads(line)
            records.append(WindowEmbeddingRecord(**payload))
    with np.load(archive, allow_pickle=False) as payload:
        track_ids = [str(item) for item in payload["track_ids"].tolist()]
        vectors = np.asarray(payload["embeddings"], dtype=np.float32)
    return records, track_ids, vectors


def _seed(seed: int) -> None:
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    if torch.cuda.is_available():
        torch.cuda.manual_seed_all(seed)
