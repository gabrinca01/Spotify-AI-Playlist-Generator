"""JSONL dataset manifest parsing and validation.

JSONL is used instead of CSV because tags and extra annotations are lists and
objects. One JSON object per line stays easy to validate, diff, and stream.
"""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from music_intelligence.exceptions import DatasetUnavailableError, ManifestError

_REQUIRED = (
    "track_id",
    "dataset",
    "audio_path",
    "audio_license",
    "metadata_license",
    "source_url",
    "split",
    "audio_available",
)


@dataclass(frozen=True)
class ManifestRecord:
    track_id: str
    dataset: str
    audio_path: str
    artist_id: str | None
    album_id: str | None
    genre_tags: tuple[str, ...]
    mood_theme_tags: tuple[str, ...]
    annotations: dict[str, Any]
    audio_license: str
    metadata_license: str
    source_url: str
    split: str
    audio_available: bool
    notes: str
    line_number: int
    resolved_audio_path: Path = field(repr=False)


def load_manifest(path: Path, audio_root: Path) -> list[ManifestRecord]:
    """Load a JSONL manifest. Missing files fail with an actionable error."""
    if not path.is_file():
        raise DatasetUnavailableError(
            f"Dataset manifest not found: {path}. "
            "Create a JSONL manifest for locally downloaded recordings. "
            "This pipeline does not download audio or invent tracks."
        )
    records: list[ManifestRecord] = []
    seen: set[str] = set()
    with path.open(encoding="utf-8") as handle:
        for line_number, line in enumerate(handle, start=1):
            text = line.strip()
            if not text or text.startswith("#"):
                continue
            try:
                payload = json.loads(text)
            except json.JSONDecodeError as exc:
                raise ManifestError(f"Manifest line {line_number} is not valid JSON") from exc
            record = _parse_record(payload, line_number, audio_root)
            if record.track_id in seen:
                raise ManifestError(f"Duplicate track_id {record.track_id!r} on line {line_number}")
            seen.add(record.track_id)
            records.append(record)
    if not records:
        raise ManifestError(f"Manifest contains no records: {path}")
    return records


def _parse_record(payload: Any, line_number: int, audio_root: Path) -> ManifestRecord:
    if not isinstance(payload, dict):
        raise ManifestError(f"Manifest line {line_number} must be a JSON object")
    missing = [key for key in _REQUIRED if key not in payload]
    if missing:
        raise ManifestError(f"Manifest line {line_number} is missing {missing}")

    track_id = _text(payload, "track_id", line_number)
    audio_path = _text(payload, "audio_path", line_number)
    audio_available = payload["audio_available"]
    if not isinstance(audio_available, bool):
        raise ManifestError(f"Manifest line {line_number}: audio_available must be a boolean")

    resolved = Path(audio_path)
    if not resolved.is_absolute():
        resolved = (audio_root / resolved).resolve()

    return ManifestRecord(
        track_id=track_id,
        dataset=_text(payload, "dataset", line_number),
        audio_path=audio_path,
        artist_id=_optional_text(payload.get("artist_id"), "artist_id", line_number),
        album_id=_optional_text(payload.get("album_id"), "album_id", line_number),
        genre_tags=_string_list(payload.get("genre_tags", []), "genre_tags", line_number),
        mood_theme_tags=_string_list(payload.get("mood_theme_tags", []), "mood_theme_tags", line_number),
        annotations=_annotations(payload.get("annotations", {}), line_number),
        audio_license=_text(payload, "audio_license", line_number),
        metadata_license=_text(payload, "metadata_license", line_number),
        source_url=_text(payload, "source_url", line_number),
        split=_text(payload, "split", line_number),
        audio_available=audio_available,
        notes=_optional_text(payload.get("notes", ""), "notes", line_number) or "",
        line_number=line_number,
        resolved_audio_path=resolved,
    )


def _text(payload: dict[str, Any], key: str, line_number: int) -> str:
    value = payload.get(key)
    if not isinstance(value, str) or not value.strip():
        raise ManifestError(f"Manifest line {line_number}: {key} must be a non-empty string")
    return value.strip()


def _optional_text(value: Any, key: str, line_number: int) -> str | None:
    if value is None:
        return None
    if not isinstance(value, str):
        raise ManifestError(f"Manifest line {line_number}: {key} must be a string or null")
    text = value.strip()
    return text or None


def _string_list(value: Any, key: str, line_number: int) -> tuple[str, ...]:
    if not isinstance(value, list) or any(not isinstance(item, str) for item in value):
        raise ManifestError(f"Manifest line {line_number}: {key} must be a list of strings")
    return tuple(item.strip() for item in value if item.strip())


def _annotations(value: Any, line_number: int) -> dict[str, Any]:
    if not isinstance(value, dict):
        raise ManifestError(f"Manifest line {line_number}: annotations must be an object")
    return value
