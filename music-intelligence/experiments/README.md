# Experiment registry

`fma-pilot-registry.jsonl` is append-only. Each completed retrieval
configuration is one JSON line.

`fma-pilot-subset.json` records the licensed 40-track artist-disjoint pilot.
It stores track identifiers, licenses, and split labels. It does not store audio.

Rules:

- FMA pilot rows are labeled separately as source-track, artist, or genre probes.
  Genre hits are catalog-label agreement, not human musical similarity.
- A lower Precision or MRR than the same-layer baseline stays in the registry.
- Re-running the script appends a new `run_id`. Earlier rows are not deleted.
- The registry does not store audio, frame tensors, or embeddings.

The FMA rows use `data/processed/fma-pilot/mert-v1-95m`. That directory is gitignored.
