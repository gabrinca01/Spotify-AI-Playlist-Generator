"""Per-track FMA audio license checks for research use."""

from __future__ import annotations

# FMA metadata README: each mp3 is licensed by its artist.
# Research use is allowed for Creative Commons, CC0, public-domain, and
# Free Art / Music Sharing grants that permit copying for research.
# Sampling Plus licenses are excluded: they govern sampling, not a clear
# research-use grant for the full recording.
# Missing licenses are excluded.

_RESEARCH_TOKENS = (
    "attribution",
    "cc0",
    "public domain",
    "art libre",
    "music sharing",
)


def normalize_license(value: object) -> str:
    if value is None:
        return ""
    text = str(value).strip()
    if text.lower() in {"", "nan", "none", "<na>"}:
        return ""
    return text


def allows_research_use(value: object) -> bool:
    text = normalize_license(value).lower()
    if not text:
        return False
    if "sampling plus" in text:
        return False
    return any(token in text for token in _RESEARCH_TOKENS)


def license_family(value: object) -> str:
    text = normalize_license(value)
    lowered = text.lower()
    if not text:
        return "missing"
    if "sampling plus" in lowered:
        return "sampling_plus"
    if "cc0" in lowered or "public domain" in lowered:
        return "public_domain"
    if "art libre" in lowered:
        return "art_libre"
    compact = lowered.replace("-", "").replace(" ", "")
    if "noderivative" in compact or "noderivs" in compact:
        return "cc_nd"
    if "noncommercial" in lowered or "non-commercial" in lowered or "non commercial" in lowered:
        return "cc_nc"
    if "sharealike" in lowered or "share alike" in lowered:
        return "cc_sa"
    if "attribution" in lowered or "music sharing" in lowered:
        return "cc_by"
    return "other"
