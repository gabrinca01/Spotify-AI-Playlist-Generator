# MagnaTagATune human-similarity experiment

Date: 30 December 2026, Europe/Rome.  
This run scores frozen `m-a-p/MERT-v1-95M` revision `12af15fef9d0ac838c3f475bfbbf26d2060dd4f5` against the MagnaTagATune odd-one-out similarity votes. No metric learning was trained.

## License decision and limits

The user decided to proceed with **non-commercial research** on the MagnaTagATune similarity subset, citing the original TagATune documentation that describes the dataset and audio as **CC BY-NC-SA 3.0**.

That decision is recorded here with its limits:

- The 2009 announcement, quoted on Paul Lamere’s Music Machinery page and linked from the City hosting page, says: “Everything is distributed freely under a Creative Commons Attribution – Noncommercial-Share Alike 3.0 license.”
- The current City University host still names no license. Hosting the files and asking for a citation is not a restatement of that grant.
- Magnatune catalog pages have named CC BY-NC-SA 1.0. Bogdanov et al. (2019) mark MTAT `CC-licensed: No`. Those conflicts remain unresolved.
- This run does **not** claim commercial rights.
- Audio, archives, and embedding binaries stay outside Git. They are not redistributed.
- The local manifest records the user-cited CC BY-NC-SA 3.0 label and states that the City host is silent. That label is a research-use record, not a commercial license finding.
- MERT-v1-95M’s published model license remains CC BY-NC 4.0, separate from the dataset decision.

## What was checked before download

Metadata files were downloaded first, outside Git:

| File | Bytes | SHA-256 |
| --- | ---: | --- |
| `comparisons_final.csv` | 131947 | `cf210e087ed5b3f3f8b164626e1d2857cf0ba9ae66bd9229bafe042889107a98` |
| `clip_info_final.csv` | 8608397 | `cb6108a10d3a91f0bfd7d2fbec2382559d15f20c8d28093f14e12162a47a3e78` |

Validation passed:

- 533 comparison rows, 346 unique triplets, 1,019 clips, 7,650 votes.
- Every similarity clip id is in `clip_info_final.csv`. Every comparison `mp3_path` matches `clip_info`.
- No negative or non-integer votes. No zero-vote rows. No repeated clip inside a triplet.
- 185 triplets appear twice and 1 appears three times, as clip-order permutations. Votes were summed onto clip ids before scoring.
- 87 rows have a tied row-level majority. After aggregation, 53 unique triplets have a tied majority.
- `clip_info` has an `artist` name and no `artist_id`. All 1,019 similarity clips have a non-empty artist name. No two names collide after case folding. 214 distinct artist names. Artist names were treated as reliable labels under those checks.
- All 346 unique triplets use three distinct artist names. There is no same-artist triplet in this subset.
- `clip_info` segment spans are 29 seconds for every similarity clip.

Individual clip URLs under the City host returned 404. The host offers the audio only as split archives `mp3.zip.001`, `mp3.zip.002`, and `mp3.zip.003`. Those three parts were downloaded because they are required to obtain the 1,019 clips. Only those clips were unpacked.

## Audio, manifest, and frozen split

Archive SHA-256:

- `mp3.zip.001` `f857fe185968773058cc71662c2ef5d8f2d4b7338e3c122cfd52f82dcb9760b9`
- `mp3.zip.002` `fc2e1ec441755556ed1398b1808f1b08b6034372f8bc27394510c0c58cdb52ce`
- `mp3.zip.003` `83a689824c17e82f6eb81cdbc4e4ca239a4cfc1fb41f1a5c80b861caec90450f`

All 1,019 required clips decoded. Every clip was 16 kHz and 29.124 seconds after decode, then resampled to 24 kHz for MERT.

Local files, all gitignored:

- manifest `data/manifests/magnatagatune-similarity.jsonl` SHA-256 `b2eaa8d0b675ad441d7b038f774eaa41c7a7e45080a1ec18dba17cc3d6c3b845`
- frozen split `data/splits/magnatagatune-similarity-split.json` SHA-256 `a8d8c047424838b9056f01abb2ced552431116e089c0659464507eff0ee9fd65`

The split was frozen before scoring. Clips recur across triplets: 555 clips appear in more than one comparison row, and the maximum reuse is 4. The split unit is the clip-connected component of the triplet graph. There are 327 components; the largest has 7 clips. Seed `20261230`. Target fractions 0.6 / 0.2 / 0.2.

| Split | Clips | Triplets | Components |
| --- | ---: | ---: | ---: |
| train | 612 | 207 | 198 |
| validation | 209 | 71 | 67 |
| test | 198 | 68 | 62 |

No clip crosses a split. No triplet crosses a split.

## Declared representation and scoring

These choices were fixed before scoring:

- Encoder: frozen MERT-v1-95M, revision `12af15fef9d0ac838c3f475bfbbf26d2060dd4f5`.
- Windows: 5.0 seconds, overlap 0.0, incomplete final window zero-padded, covering the full clip.
- Each 29.124-second clip produced 6 windows. Total windows: 6,114. Each window produced 13 layers × 374 frames × 768.
- Pooling: mean over frames, then mean over the clip’s windows.
- Frame tensors were not saved. Local pooled cache shape: `(1019, 13, 768)`.
- Similarity: cosine after L2 normalization.
- Odd-one-out prediction: the clip excluded from the most similar pair. Pair ties break to the lexicographically smallest excluded clip id.
- Human label: unique majority odd clip after aggregating votes. Tied majorities are excluded from accuracy and counted separately.
- Chance accuracy: 1/3.
- Layer selection: highest validation accuracy among H0–H12. Ties break to the lowest layer index. Test scores were not used to choose the layer.
- Human agreement: on triplets with a unique majority, the share of votes that name that majority clip.
- Uncertainty: 2,000 bootstrap draws of test clip-connected components, seed `20261230`, percentile 95% interval. Triplets that share clips are not treated as independent.

Extraction ran on CPU. Inference time was 6,120.7 seconds. Mean window time was 0.986 seconds.

## Results

Validation selected **H2**. Validation accuracy at H2: **38/62 = 0.613**.

| Split | Triplets | Tied excluded | Scored | Correct | Accuracy | Human agreement |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| train, H2 | 207 | 30 | 177 | 102 | 0.576 | 0.605 |
| validation, H2 | 71 | 9 | 62 | 38 | 0.613 | 0.583 |
| test, H2 | 68 | 14 | 54 | 35 | 0.648 | 0.608 |

Chance is 0.333. Test H2 accuracy is above chance. The component-bootstrap 95% interval is **[0.528, 0.759]** from 49 scored test components. The interval stays above chance. Test accuracy is close to test human agreement, and both sit well below 1.

Validation layer accuracies, used only for selection:

| Layer | Validation accuracy |
| --- | ---: |
| H0 | 0.548 |
| H1 | 0.548 |
| H2 | 0.613 |
| H3 | 0.581 |
| H4 | 0.565 |
| H5 | 0.565 |
| H6 | 0.565 |
| H7 | 0.597 |
| H8 | 0.565 |
| H9 | 0.532 |
| H10 | 0.516 |
| H11 | 0.468 |
| H12 | 0.516 |

Artist subgroups: artist names passed the reliability checks, so subgroups were eligible. Every triplet uses three distinct artist names, so the only available subgroup is different-artist. Test different-artist accuracy is the same 35/54 = 0.648. There is no same-artist subgroup to score.

Local results file SHA-256: `71accb4b39ec1913ea62b3ab38adcfa4efe7ea04903de01a41f079d8419702fc`.

Code: `scripts/run_mtat_similarity.py` and `src/music_intelligence/mtat_similarity/`.

## Limits of the result

- The score is odd-one-out agreement with aggregated TagATune votes, not a general claim about musical similarity.
- Human majority agreement is about 0.61, so the labels themselves are noisy.
- 53 unique triplets have tied majorities and are excluded from accuracy.
- Test scored n is 54. The bootstrap interval is wide.
- All scored triplets are different-artist, so this run does not measure same-artist similarity.
- The City host still does not restate the 2009 CC BY-NC-SA 3.0 announcement. Commercial use is not claimed.
