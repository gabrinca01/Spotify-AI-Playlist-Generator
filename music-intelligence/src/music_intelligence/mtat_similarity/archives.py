"""Download and unpack only the MagnaTagATune clips required by the similarity subset."""

from __future__ import annotations

import hashlib
import zipfile
from pathlib import Path, PurePosixPath
from typing import Any

ARCHIVE_NAMES = ("mp3.zip.001", "mp3.zip.002", "mp3.zip.003")
ARCHIVE_BASE = "https://mirg.city.ac.uk/datasets/magnatagatune"
_SYMLINK_MODE = 0o120000


class ArchiveSafetyError(RuntimeError):
    """Raised when an archive member or destination path is unsafe."""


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


def normalize_archive_path(name: str) -> str:
    raw = name.replace("\\", "/")
    if raw.startswith("/") or (len(raw) >= 2 and raw[1] == ":"):
        raise ArchiveSafetyError(f"Archive path is absolute: {name}")
    parts: list[str] = []
    for part in raw.split("/"):
        if part in {"", "."}:
            continue
        if part == "..":
            raise ArchiveSafetyError(f"Archive path escapes the archive root: {name}")
        parts.append(part)
    if not parts:
        raise ArchiveSafetyError(f"Archive path is empty: {name}")
    return "/".join(parts)


def _is_symlink(info: zipfile.ZipInfo) -> bool:
    mode = (info.external_attr >> 16) & 0o170000
    return mode == _SYMLINK_MODE


def _member_index(archive: zipfile.ZipFile) -> dict[str, str]:
    index: dict[str, str] = {}
    for info in archive.infolist():
        if info.is_dir():
            continue
        if _is_symlink(info):
            raise ArchiveSafetyError(f"Archive contains a symlink: {info.filename}")
        normalized = normalize_archive_path(info.filename)
        if normalized in index:
            raise ArchiveSafetyError(f"Archive contains duplicate path {normalized}")
        index[normalized] = info.filename
        stripped = normalized.split("/", 1)[1] if "/" in normalized else None
        if stripped:
            if stripped in index and index[stripped] != info.filename:
                raise ArchiveSafetyError(f"Archive contains duplicate path {stripped}")
            index[stripped] = info.filename
    return index


def _safe_destination(audio_root: Path, relative: str) -> Path:
    normalized = normalize_archive_path(relative)
    root = audio_root.resolve()
    target = (root / Path(*PurePosixPath(normalized).parts)).resolve()
    if not target.is_relative_to(root):
        raise ArchiveSafetyError(f"Destination escapes the audio root: {relative}")
    return target


def extract_required_clips(
    zip_path: Path,
    required_paths: list[str],
    audio_root: Path,
) -> dict[str, Any]:
    audio_root.mkdir(parents=True, exist_ok=True)
    extracted = 0
    skipped_existing = 0
    missing: list[str] = []
    with zipfile.ZipFile(zip_path) as archive:
        index = _member_index(archive)
        for relative in required_paths:
            normalized = normalize_archive_path(relative)
            member = index.get(normalized) or index.get(f"mp3/{normalized}")
            if member is None:
                missing.append(relative)
                continue
            target = _safe_destination(audio_root, normalized)
            target.parent.mkdir(parents=True, exist_ok=True)
            if target.exists():
                if not target.is_file():
                    raise ArchiveSafetyError(f"Refusing to overwrite non-file path: {target}")
                skipped_existing += 1
                extracted += 1
                continue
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
        "skipped_existing": skipped_existing,
        "audio_root": str(audio_root),
    }
