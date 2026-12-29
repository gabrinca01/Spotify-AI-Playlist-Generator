from __future__ import annotations

import numpy as np

from music_intelligence.recovery.cache import load_cache, repool_cache, save_cache
from music_intelligence.recovery.metrics import (
    cosine_similarity_matrix,
    layer_separation_table,
    retrieval_metrics,
    sklearn_cosine_matrix,
)


def test_cosine_implementations_agree() -> None:
    rng = np.random.default_rng(0)
    vectors = rng.normal(size=(6, 8)).astype(np.float32)
    custom = cosine_similarity_matrix(vectors)
    sklearn_matrix = sklearn_cosine_matrix(vectors)
    np.testing.assert_allclose(custom, sklearn_matrix, atol=1e-6)


def test_layer_gap_and_retrieval_on_separated_tracks() -> None:
    # Two tracks, two segments, two layers. Same-track vectors are close.
    pooled = np.array(
        [
            [[1.0, 0.0], [1.0, 0.1]],
            [[0.9, 0.1], [0.9, 0.0]],
            [[0.0, 1.0], [0.1, 1.0]],
            [[0.1, 0.9], [0.0, 0.9]],
        ],
        dtype=np.float32,
    )
    track_ids = ["a", "a", "b", "b"]
    segment_ids = ["S1", "S2", "S1", "S2"]
    separation = layer_separation_table(pooled, track_ids)
    assert separation[0]["within_pairs"] == 2
    assert separation[0]["between_pairs"] == 4
    assert separation[0]["similarity_gap"] > 0
    retrieval = retrieval_metrics(
        pooled,
        track_ids,
        segment_ids,
        layers=(0, 1),
        k=1,
        stored_ranks=3,
    )
    assert retrieval["layers"][0]["mrr"] == 1.0
    assert retrieval["layers"][0]["precision_at_4"] == 1.0


def test_cache_roundtrip_and_repool(tmp_path) -> None:
    frames = np.arange(2 * 2 * 3 * 4, dtype=np.float32).reshape(2, 2, 3, 4)
    pooled = frames.mean(axis=2)
    save_cache(
        tmp_path,
        frames=frames,
        pooled=pooled,
        metadata={"model_id": "test"},
        segments=[
            {"track_id": "a", "segment_id": "S1"},
            {"track_id": "b", "segment_id": "S1"},
        ],
    )
    cache = load_cache(tmp_path)
    np.testing.assert_allclose(repool_cache(cache), pooled)
