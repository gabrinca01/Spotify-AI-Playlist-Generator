"""Cache-only representation experiments. No encoder inference."""

from music_intelligence.experiments.bootstrap import track_bootstrap_interval
from music_intelligence.experiments.distances import (
    cosine_scores,
    euclidean_scores,
    l2_normalize,
    prepare_vectors,
    rank_candidates,
)
from music_intelligence.experiments.pooling import POOLING_METHODS, pool_frames, pool_layer_frames
from music_intelligence.experiments.retrieval import (
    source_track_retrieval,
    validate_five_track_cache,
)

__all__ = [
    "POOLING_METHODS",
    "cosine_scores",
    "euclidean_scores",
    "l2_normalize",
    "pool_frames",
    "pool_layer_frames",
    "prepare_vectors",
    "rank_candidates",
    "source_track_retrieval",
    "track_bootstrap_interval",
    "validate_five_track_cache",
]
