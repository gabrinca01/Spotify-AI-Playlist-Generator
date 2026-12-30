# Experiment registry

`fma-pilot-registry.jsonl` is append-only. Each completed retrieval
configuration is one JSON line.

`fma-pilot-subset.json` records the 40-track pilot.
It stores track identifiers, classified license families, and split labels. It does not store audio.
Classification is not a legal determination. Permission for CC BY-NC, CC BY-NC-SA,
and CC BY-NC-ND is unresolved.
The current reported metrics use all 40 tracks as one gallery. The artist-disjoint
split is reserved for later experiments and is not used to score this probe.

Rules:

- FMA pilot rows are labeled separately as source-track, artist, or genre probes.
  Genre hits are catalog-label agreement, not human musical similarity.
  Artist hits are artist-label retrieval, not human musical similarity.
- Evaluation fails if the cache is missing tracks, excerpts, layers, or aligned metadata.
- License families are classified explicitly. Unknown licenses need review.
- All 40 selected tracks stay in the subset. Permission for CC BY-NC,
  CC BY-NC-SA, and CC BY-NC-ND is unresolved. Classification is not a legal
  determination.
- 10,000 artist bootstrap draws resample 20 artists. They are not 10,000
  independent observations.
- A lower Precision or MRR than the same-layer baseline stays in the registry.
- Re-running the script appends a new `run_id`. Earlier rows are not deleted.
- The registry does not store audio, frame tensors, or embeddings.

The FMA rows use `data/processed/fma-pilot/mert-v1-95m`. That directory is gitignored.

`magnatagatune-similarity.md` records the frozen MERT odd-one-out evaluation on the MagnaTagATune similarity subset. Audio, archives, manifests, splits, and embeddings for that run stay gitignored. The recorded use is non-commercial research. Commercial rights are not claimed.
