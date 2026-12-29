"""Notebook-faithful MERT baseline recovery."""

from music_intelligence.recovery.cache import BaselineCache, load_cache
from music_intelligence.recovery.metrics import (
    cosine_similarity_matrix,
    layer_separation_table,
    retrieval_metrics,
)
from music_intelligence.recovery.segments import (
    RELATIVE_POSITIONS,
    SAMPLE_RATE,
    SEGMENT_DURATION_SECONDS,
    notebook_segment_starts,
)

__all__ = [
    "BaselineCache",
    "RELATIVE_POSITIONS",
    "SAMPLE_RATE",
    "SEGMENT_DURATION_SECONDS",
    "cosine_similarity_matrix",
    "layer_separation_table",
    "load_cache",
    "notebook_segment_starts",
    "retrieval_metrics",
]
