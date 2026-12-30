# Experiment registry

`cached-representation-registry.jsonl` and `song-level-cache-registry.jsonl`
are append-only. Each completed retrieval configuration and each
ranking-equivalence check is one JSON line.

Rules:

- Every retrieval row is labeled `five_track_source_track_identification`.
- Precision@4 uses K=4. Recall@4 uses the four remaining same-track excerpts.
- The chance Precision@4 baseline `4/24` is used only after the cache is
  confirmed to contain five tracks and five excerpts per track.
- Track-level bootstrap intervals use five tracks. 10,000 iterations do not
  make that a large sample.
- Song-level `segment_centroid` scores the query excerpt against each candidate
  song centroid. The query excerpt is excluded from its own song centroid.
- Angular-versus-cosine ranking agreement is an implementation sanity check.
- Leave-one-track-out Mahalanobis is exploratory. Each fit uses the other four
  tracks only.
- A lower Precision@4 or MRR than the same-layer mean / L2 / cosine baseline is
  a negative result. It stays in the registry.
- Re-running the script appends a new `run_id`. Earlier rows are not deleted.
- The registry does not store audio, frame tensors, or notebook outputs.

The cache used to produce these rows is
`data/processed/baseline-recovery/mert-v1-95m`. That directory is gitignored.
