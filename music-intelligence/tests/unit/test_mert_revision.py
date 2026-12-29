from __future__ import annotations

from music_intelligence.encoders.mert import _resolved_revision


class _Config:
    def __init__(self, commit: str | None) -> None:
        self._commit_hash = commit


class _Model:
    def __init__(self, commit: str | None) -> None:
        self.config = _Config(commit)


def test_resolved_revision_uses_the_loaded_commit_hash() -> None:
    assert _resolved_revision(_Model("12af15fef9d0ac838c3f475bfbbf26d2060dd4f5"), "main") == (
        "12af15fef9d0ac838c3f475bfbbf26d2060dd4f5"
    )


def test_resolved_revision_falls_back_to_the_requested_revision() -> None:
    assert _resolved_revision(_Model(None), "12af15fef9d0ac838c3f475bfbbf26d2060dd4f5") == (
        "12af15fef9d0ac838c3f475bfbbf26d2060dd4f5"
    )
