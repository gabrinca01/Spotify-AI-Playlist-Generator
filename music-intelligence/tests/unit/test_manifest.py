from __future__ import annotations

from pathlib import Path

import pytest

from music_intelligence.exceptions import DatasetUnavailableError, ManifestError
from music_intelligence.ingestion import load_manifest
from tests.conftest import manifest_row, write_manifest


def test_manifest_parses_required_fields(tmp_path: Path) -> None:
    path = write_manifest(tmp_path / "manifest.jsonl", [manifest_row("track_1", "a.wav")])
    records = load_manifest(path, tmp_path)
    assert len(records) == 1
    assert records[0].track_id == "track_1"
    assert records[0].genre_tags == ("rock",)
    assert records[0].audio_license.startswith("CC BY")
    assert records[0].metadata_license == "CC BY-NC-SA 4.0"
    assert records[0].resolved_audio_path == (tmp_path / "a.wav").resolve()


def test_missing_manifest_explains_that_audio_is_not_downloaded(tmp_path: Path) -> None:
    with pytest.raises(DatasetUnavailableError, match="does not download"):
        load_manifest(tmp_path / "missing.jsonl", tmp_path)


def test_duplicate_track_ids_are_rejected(tmp_path: Path) -> None:
    path = write_manifest(
        tmp_path / "manifest.jsonl",
        [manifest_row("track_1", "a.wav"), manifest_row("track_1", "b.wav")],
    )
    with pytest.raises(ManifestError, match="Duplicate track_id"):
        load_manifest(path, tmp_path)


def test_missing_license_is_rejected(tmp_path: Path) -> None:
    row = manifest_row("track_1", "a.wav")
    del row["audio_license"]
    path = write_manifest(tmp_path / "manifest.jsonl", [row])
    with pytest.raises(ManifestError, match="audio_license"):
        load_manifest(path, tmp_path)
