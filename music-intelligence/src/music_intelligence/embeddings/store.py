"""Persist recording and window embeddings without CSV vector strings."""

from __future__ import annotations

import json
import shutil
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import numpy as np

from music_intelligence.exceptions import MusicIntelligenceError


@dataclass(frozen=True)
class TrackEmbeddingRecord:
    track_id: str
    encoder_name: str
    encoder_revision: str
    embedding_dimension: int
    window_count: int
    pooling: str
    extracted_at: str
    status: str
    failure_reason: str | None = None


@dataclass(frozen=True)
class WindowEmbeddingRecord:
    track_id: str
    window_index: int
    start_sample: int
    end_sample: int
    valid_samples: int
    padded: bool
    status: str


class EmbeddingStore:
    """Read and atomically replace one extraction output directory."""

    def __init__(self, directory: Path) -> None:
        self.directory = directory

    @property
    def metadata_path(self) -> Path:
        return self.directory / "run_metadata.json"

    def exists(self) -> bool:
        self.recover_interrupted_write()
        return self.metadata_path.is_file()

    def read_metadata(self) -> dict[str, Any]:
        if not self.exists():
            raise MusicIntelligenceError(f"No extraction metadata in {self.directory}")
        return json.loads(self.metadata_path.read_text(encoding="utf-8"))

    def completed_track_ids(self) -> set[str]:
        path = self.directory / "tracks.jsonl"
        if not path.is_file():
            return set()
        completed: set[str] = set()
        for line in path.read_text(encoding="utf-8").splitlines():
            if not line.strip():
                continue
            payload = json.loads(line)
            if payload.get("status") == "ok":
                completed.add(str(payload["track_id"]))
        return completed

    def load_successes(self) -> tuple[list[TrackEmbeddingRecord], np.ndarray, list[str]]:
        records = _read_jsonl(self.directory / "tracks.jsonl")
        ok = [TrackEmbeddingRecord(**_track_fields(item)) for item in records if item.get("status") == "ok"]
        archive = self.directory / "embeddings.npz"
        if not ok:
            return [], np.zeros((0, 0), dtype=np.float32), []
        if not archive.is_file():
            raise MusicIntelligenceError(f"Missing embedding archive: {archive}")
        with np.load(archive, allow_pickle=False) as payload:
            track_ids = [str(item) for item in payload["track_ids"].tolist()]
            vectors = np.asarray(payload["embeddings"], dtype=np.float32)
        return ok, vectors, track_ids

    def write(
        self,
        *,
        metadata: dict[str, Any],
        tracks: list[TrackEmbeddingRecord],
        track_ids: list[str],
        embeddings: np.ndarray,
        windows: list[WindowEmbeddingRecord],
        window_track_ids: list[str],
        window_vectors: np.ndarray,
    ) -> None:
        """Write a complete output set through a temporary directory."""
        self.directory.parent.mkdir(parents=True, exist_ok=True)
        self.recover_interrupted_write()
        staging = self._staging_path()
        backup = self._backup_path()
        if staging.exists():
            shutil.rmtree(staging)
        staging.mkdir(parents=True)
        try:
            (staging / "run_metadata.json").write_text(
                json.dumps(metadata, indent=2, sort_keys=True) + "\n",
                encoding="utf-8",
            )
            _write_jsonl(staging / "tracks.jsonl", [asdict(item) for item in tracks])
            _write_jsonl(staging / "windows.jsonl", [asdict(item) for item in windows])
            np.savez_compressed(
                staging / "embeddings.npz",
                track_ids=np.asarray(track_ids),
                embeddings=np.asarray(embeddings, dtype=np.float32),
            )
            np.savez_compressed(
                staging / "windows.npz",
                track_ids=np.asarray(window_track_ids),
                window_index=np.asarray([item.window_index for item in windows], dtype=np.int32),
                embeddings=np.asarray(window_vectors, dtype=np.float32),
            )
            if self.directory.exists():
                if backup.exists():
                    shutil.rmtree(backup)
                self.directory.rename(backup)
                try:
                    staging.rename(self.directory)
                except Exception:
                    if not self.directory.exists() and backup.exists():
                        backup.rename(self.directory)
                    raise
                shutil.rmtree(backup)
            else:
                staging.rename(self.directory)
        except Exception:
            if staging.exists():
                shutil.rmtree(staging)
            if not self.directory.exists() and backup.exists():
                backup.rename(self.directory)
            raise

    def recover_interrupted_write(self) -> None:
        """Restore the previous cache if a replacement stopped mid-rename."""
        backup = self._backup_path()
        if not self.directory.exists() and backup.exists():
            backup.rename(self.directory)
        staging = self._staging_path()
        if staging.exists() and self.directory.exists():
            shutil.rmtree(staging)

    def _staging_path(self) -> Path:
        return self.directory.parent / f".{self.directory.name}.tmp"

    def _backup_path(self) -> Path:
        return self.directory.parent / f".{self.directory.name}.bak"


def utc_now() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat()


def _write_jsonl(path: Path, rows: list[dict[str, Any]]) -> None:
    with path.open("w", encoding="utf-8") as handle:
        for row in rows:
            handle.write(json.dumps(row, sort_keys=True) + "\n")


def _read_jsonl(path: Path) -> list[dict[str, Any]]:
    if not path.is_file():
        return []
    rows: list[dict[str, Any]] = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip():
            rows.append(json.loads(line))
    return rows


def _track_fields(payload: dict[str, Any]) -> dict[str, Any]:
    return {
        "track_id": payload["track_id"],
        "encoder_name": payload["encoder_name"],
        "encoder_revision": payload["encoder_revision"],
        "embedding_dimension": payload["embedding_dimension"],
        "window_count": payload["window_count"],
        "pooling": payload["pooling"],
        "extracted_at": payload["extracted_at"],
        "status": payload["status"],
        "failure_reason": payload.get("failure_reason"),
    }
