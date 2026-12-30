"""Download and unpack only the MagnaTagATune clips required by the similarity subset."""

from __future__ import annotations

import hashlib
import zipfile
from pathlib import Path
from typing import Any

ARCHIVE_NAMES = ("mp3.zip.001", "mp3.zip.002", "mp3.zip.003")
ARCHIVE_BASE = "https://mirg.city.ac.uk/datasets/magnatagatune"


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def concatenate_split_zip(archive_dir: Path, destination: Path) -> Path:
    destination.parent.mkdir(parents=True, exist_ok=True)
    with destination.open("wb") as output:
        for name in ARCHIVE_NAMES:
            part = archive_dir / name
            if not part.is_file():
                raise FileNotFoundError(f"Missing archive part: {part}")
            with part.open("rb") as handle:
                for chunk in iter(lambda: handle.read(1024 * 1024), b""):
                    output.write(chunk)
    return destination


def _member_index(archive: zipfile.ZipFile) -> dict[str, str]:
    index: dict[str, str] = {}
    for name in archive.namelist():
        normalized = name.replace("\\", "/").lstrip("./")
        index[normalized] = name
        if "/" in normalized:
            index[normalized.split("/", 1)[1]] = name
    return index


def extract_required_clips(
    zip_path: Path,
    required_paths: list[str],
    audio_root: Path,
) -> dict[str, Any]:
    audio_root.mkdir(parents=True, exist_ok=True)
    extracted = 0
    missing: list[str] = []
    with zipfile.ZipFile(zip_path) as archive:
        index = _member_index(archive)
        for relative in required_paths:
            member = index.get(relative) or index.get(f"mp3/{relative}")
            if member is None:
                missing.append(relative)
                continue
            target = audio_root / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            if not target.is_file():
                with archive.open(member) as source, target.open("wb") as output:
                    output.write(source.read())
            extracted += 1
    if missing:
        raise FileNotFoundError(
            f"{len(missing)} required clips were not in the archive: {missing[:5]}"
        )
    return {
        "required_clips": len(required_paths),
        "extracted_clips": extracted,
        "audio_root": str(audio_root),
    }
