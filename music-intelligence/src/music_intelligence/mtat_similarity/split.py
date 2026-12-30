"""Clip-disjoint split frozen before any similarity scoring."""

from __future__ import annotations

import hashlib
from collections import defaultdict
from typing import Any

from music_intelligence.mtat_similarity.metadata import TripletRecord

SPLIT_SEED = 20261230
SPLIT_FRACTIONS = {"train": 0.6, "validation": 0.2, "test": 0.2}
SPLIT_NAMES = ("train", "validation", "test")


def connected_components(triplets: list[TripletRecord]) -> list[tuple[str, ...]]:
    parent: dict[str, str] = {}

    def find(clip_id: str) -> str:
        parent.setdefault(clip_id, clip_id)
        while parent[clip_id] != clip_id:
            parent[clip_id] = parent[parent[clip_id]]
            clip_id = parent[clip_id]
        return clip_id

    def union(left: str, right: str) -> None:
        root_left, root_right = find(left), find(right)
        if root_left != root_right:
            parent[root_right] = root_left

    for triplet in triplets:
        union(triplet.clip_ids[0], triplet.clip_ids[1])
        union(triplet.clip_ids[1], triplet.clip_ids[2])

    groups: dict[str, set[str]] = defaultdict(set)
    for triplet in triplets:
        for clip_id in triplet.clip_ids:
            groups[find(clip_id)].add(clip_id)
    components = [tuple(sorted(members)) for members in groups.values()]
    components.sort(key=lambda members: (members[0], len(members)))
    return components


def _component_id(members: tuple[str, ...]) -> str:
    return members[0]


def assign_component_splits(
    triplets: list[TripletRecord],
    *,
    seed: int = SPLIT_SEED,
    fractions: dict[str, float] | None = None,
) -> dict[str, Any]:
    """Assign whole clip-connected components so no clip crosses a split."""
    fractions = dict(fractions or SPLIT_FRACTIONS)
    if abs(sum(fractions[name] for name in SPLIT_NAMES) - 1.0) > 1e-9:
        raise ValueError("Split fractions must sum to 1")
    components = connected_components(triplets)
    clip_to_component = {
        clip_id: _component_id(members) for members in components for clip_id in members
    }
    component_triplets: dict[str, list[str]] = defaultdict(list)
    for triplet in triplets:
        component_ids = {clip_to_component[clip_id] for clip_id in triplet.clip_ids}
        if len(component_ids) != 1:
            raise RuntimeError("A triplet crossed connected components")
        component_triplets[next(iter(component_ids))].append(triplet.triplet_id)

    ranked = sorted(
        components,
        key=lambda members: hashlib.sha256(f"{seed}:{_component_id(members)}".encode()).hexdigest(),
    )
    targets = {name: fractions[name] * len(triplets) for name in SPLIT_NAMES}
    assigned_triplets = {name: 0 for name in SPLIT_NAMES}
    component_split: dict[str, str] = {}
    for members in ranked:
        component_id = _component_id(members)
        deficits = {name: targets[name] - assigned_triplets[name] for name in SPLIT_NAMES}
        chosen = max(SPLIT_NAMES, key=lambda name: (deficits[name], -SPLIT_NAMES.index(name)))
        component_split[component_id] = chosen
        assigned_triplets[chosen] += len(component_triplets[component_id])

    clip_split = {
        clip_id: component_split[clip_to_component[clip_id]]
        for members in components
        for clip_id in members
    }
    triplet_split = {}
    for triplet in triplets:
        splits = {clip_split[clip_id] for clip_id in triplet.clip_ids}
        if len(splits) != 1:
            raise RuntimeError(f"Triplet {triplet.triplet_id} is not clip-disjoint")
        triplet_split[triplet.triplet_id] = next(iter(splits))

    return {
        "seed": seed,
        "fractions": fractions,
        "unit": "clip_connected_component",
        "n_components": len(components),
        "clip_split": clip_split,
        "triplet_split": triplet_split,
        "component_split": component_split,
        "counts": {
            name: {
                "clips": sum(1 for split in clip_split.values() if split == name),
                "triplets": sum(1 for split in triplet_split.values() if split == name),
                "components": sum(1 for split in component_split.values() if split == name),
            }
            for name in SPLIT_NAMES
        },
    }


def assert_clip_disjoint(split: dict[str, Any], triplets: list[TripletRecord]) -> None:
    clip_split = split["clip_split"]
    seen: dict[str, str] = {}
    for triplet in triplets:
        splits = {clip_split[clip_id] for clip_id in triplet.clip_ids}
        if len(splits) != 1:
            raise AssertionError(f"Triplet {triplet.triplet_id} spans splits {sorted(splits)}")
        for clip_id in triplet.clip_ids:
            previous = seen.get(clip_id)
            if previous is not None and previous != clip_split[clip_id]:
                raise AssertionError(f"Clip {clip_id} appears in two splits")
            seen[clip_id] = clip_split[clip_id]
