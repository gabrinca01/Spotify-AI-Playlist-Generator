"""Per-track FMA audio license classification for local research use.

This is a conservative engineering classification of the license string.
It is not a legal determination.
"""

from __future__ import annotations

# Families required by the FMA pilot review, plus Art Libre because that
# grant appears in FMA metadata. Unknown strings are never treated as
# research-permitted.
LICENSE_FAMILIES = (
    "cc0_public_domain",
    "cc_by",
    "cc_by_sa",
    "cc_by_nc",
    "cc_by_nc_sa",
    "cc_by_nd",
    "cc_by_nc_nd",
    "sampling_plus",
    "missing",
    "unknown",
    "art_libre",
)

# Local research on this machine keeps the existing 40-track subset,
# including NC and ND grants. Audio and embeddings are not redistributed.
# This allow-list is an engineering choice for that local probe.
_LOCAL_RESEARCH_FAMILIES = frozenset(
    {
        "cc0_public_domain",
        "cc_by",
        "cc_by_sa",
        "cc_by_nc",
        "cc_by_nc_sa",
        "cc_by_nd",
        "cc_by_nc_nd",
        "art_libre",
    }
)


def normalize_license(value: object) -> str:
    if value is None:
        return ""
    text = str(value).strip()
    if text.lower() in {"", "nan", "none", "<na>"}:
        return ""
    return text


def _compact(text: str) -> str:
    lowered = text.lower()
    for char in "-_.,;:()[]/'\"+":
        lowered = lowered.replace(char, " ")
    return "".join(lowered.split())


def license_family(value: object) -> str:
    text = normalize_license(value)
    if not text:
        return "missing"
    compact = _compact(text)
    if "samplingplus" in compact:
        return "sampling_plus"
    if "cc0" in compact or "publicdomain" in compact:
        return "cc0_public_domain"
    if "artlibre" in compact:
        return "art_libre"

    looks_like_cc = (
        compact.startswith("attribution")
        or compact.startswith("creativecommons")
        or compact.startswith("ccby")
    )
    has_by = looks_like_cc and (
        "attribution" in compact
        or compact.startswith("ccby")
        or "creativecommonsby" in compact
        or compact.startswith("creativecommons")
    )
    has_nc = "noncommercial" in compact or "ccbync" in compact
    has_nd = (
        "noderivative" in compact
        or "noderivs" in compact
        or "ccbynd" in compact
        or "ccbyncnd" in compact
    )
    has_sa = "sharealike" in compact or "ccbysa" in compact or "ccbyncsa" in compact

    if not has_by:
        return "unknown"
    if has_nc and has_nd:
        return "cc_by_nc_nd"
    if has_nc and has_sa:
        return "cc_by_nc_sa"
    if has_nc:
        return "cc_by_nc"
    if has_nd:
        return "cc_by_nd"
    if has_sa:
        return "cc_by_sa"
    return "cc_by"


def allows_research_use(value: object) -> bool:
    return license_family(value) in _LOCAL_RESEARCH_FAMILIES


def needs_license_review(value: object) -> bool:
    return license_family(value) == "unknown"
