# Experiment registry

`cached-representation-registry.jsonl` is append-only. Each completed retrieval
configuration and each ranking-equivalence check is one JSON line.

Rules:

- Every retrieval row is labeled `five_track_source_track_identification`.
- A lower Precision@4 or MRR than the same-layer mean / L2 / cosine baseline is
  a negative result. It stays in the registry.
- Re-running the script appends a new `run_id`. Earlier rows are not deleted.
- The registry does not store audio, frame tensors, or notebook outputs.

The cache used to produce these rows is
`data/processed/baseline-recovery/mert-v1-95m`. That directory is gitignored.
