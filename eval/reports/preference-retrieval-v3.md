# Preference retrieval abstention experiment

This is an evaluation report. It does not change production search.

- Dataset: Preference retrieval v3
- Checksum: ee31c7877e91a53816a81a426da7d7ff02e8161fe4c20f25321e05c7a0a7b8d0
- Embedding: ollama bge-m3 1024d
- Reranker: bge-reranker-v2-m3 measured=true
- Candidate sets match: true
- Generated: 2026-12-03T15:58:45.264921200Z

Thresholds and parameters are chosen on calibration only. Validation and test score frozen configurations. Reranker scores are raw logits, not probabilities. No production threshold was selected. Selected cosine using zero false-accept and highest acceptance recall on calibration. Selected embedding margin using calibration trade-off score; zero-FA recall was too low. Combined embedding parameters were selected on calibration only. Selected rerank floor using zero false-accept and highest acceptance recall on calibration. Selected rerank margin using calibration trade-off score; zero-FA recall was too low. Combined embedding+rerank parameters were selected on calibration only.

A reranker score is not a probability.

## Calibration

| Strategy | P@3 | P@5 | R@5 | MRR | nDCG@5 | Coverage | FA | FR | Acc P | Acc R |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| BGE-M3 baseline without abstention | 0.7417 | 0.6050 | 0.6488 | 0.8875 | 0.7081 | 1.0000 | 1.0000 | 0.0000 | 0.6667 | 1.0000 |
| Existing strict cosine threshold (0.167) | 0.1500 | 0.0900 | 0.0925 | 0.3500 | 0.1963 | 0.2333 | 0.0000 | 0.6500 | 1.0000 | 0.3500 |
| Existing wide cosine threshold (0.3819) | 0.7417 | 0.5950 | 0.6375 | 0.8875 | 0.7012 | 0.7833 | 0.3500 | 0.0000 | 0.8511 | 1.0000 |
| Best calibrated cosine threshold | 0.5083 | 0.3300 | 0.3488 | 0.7250 | 0.5191 | 0.5000 | 0.0000 | 0.2500 | 1.0000 | 0.7500 |
| Top-1 / Top-2 distance margin | 0.0417 | 0.0250 | 0.0275 | 0.0500 | 0.0427 | 0.0500 | 0.0500 | 0.9500 | 0.6667 | 0.0500 |
| Combined embedding confidence | 0.6583 | 0.4850 | 0.5163 | 0.8500 | 0.6291 | 0.7000 | 0.1500 | 0.0250 | 0.9286 | 0.9750 |
| Cross-encoder reranker without abstention | 0.7917 | 0.6800 | 0.7338 | 0.9000 | 0.7119 | 1.0000 | 1.0000 | 0.0000 | 0.6667 | 1.0000 |
| Cross-encoder score-floor abstention | 0.7083 | 0.5350 | 0.5775 | 0.9000 | 0.6248 | 0.6667 | 0.0000 | 0.0000 | 1.0000 | 1.0000 |
| Cross-encoder top-1 / top-2 score margin | 0.0500 | 0.0400 | 0.0400 | 0.0500 | 0.0453 | 0.0500 | 0.0500 | 0.9500 | 0.6667 | 0.0500 |
| Combined embedding + reranker | 0.7667 | 0.6350 | 0.6875 | 0.9000 | 0.6786 | 0.6667 | 0.0000 | 0.0000 | 1.0000 | 1.0000 |

## Validation

| Strategy | P@3 | P@5 | R@5 | MRR | nDCG@5 | Coverage | FA | FR | Acc P | Acc R |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| BGE-M3 baseline without abstention | 0.7167 | 0.6400 | 0.6950 | 0.9500 | 0.7938 | 1.0000 | 1.0000 | 0.0000 | 0.6667 | 1.0000 |
| Existing strict cosine threshold (0.167) | 0.0667 | 0.0400 | 0.0400 | 0.1500 | 0.0784 | 0.1000 | 0.0000 | 0.8500 | 1.0000 | 0.1500 |
| Existing wide cosine threshold (0.3819) | 0.7167 | 0.6400 | 0.6950 | 0.9500 | 0.7938 | 0.6667 | 0.0000 | 0.0000 | 1.0000 | 1.0000 |
| Best calibrated cosine threshold | 0.4333 | 0.2900 | 0.3100 | 0.7000 | 0.4896 | 0.4667 | 0.0000 | 0.3000 | 1.0000 | 0.7000 |
| Top-1 / Top-2 distance margin | 0.0167 | 0.0100 | 0.0125 | 0.0500 | 0.0323 | 0.0333 | 0.0000 | 0.9500 | 1.0000 | 0.0500 |
| Combined embedding confidence | 0.6167 | 0.5000 | 0.5300 | 0.8750 | 0.6698 | 0.6333 | 0.0000 | 0.0500 | 1.0000 | 0.9500 |
| Cross-encoder reranker without abstention | 0.8500 | 0.7400 | 0.8100 | 0.9500 | 0.7939 | 1.0000 | 1.0000 | 0.0000 | 0.6667 | 1.0000 |
| Cross-encoder score-floor abstention | 0.7500 | 0.5600 | 0.6075 | 0.9000 | 0.6600 | 0.6333 | 0.0000 | 0.0500 | 1.0000 | 0.9500 |
| Cross-encoder top-1 / top-2 score margin | 0.0500 | 0.0300 | 0.0375 | 0.0500 | 0.0434 | 0.0333 | 0.0000 | 0.9500 | 1.0000 | 0.0500 |
| Combined embedding + reranker | 0.8167 | 0.6600 | 0.7125 | 0.9500 | 0.7424 | 0.6667 | 0.0000 | 0.0000 | 1.0000 | 1.0000 |

## Test

| Strategy | P@3 | P@5 | R@5 | MRR | nDCG@5 | Coverage | FA | FR | Acc P | Acc R |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| BGE-M3 baseline without abstention | 0.7667 | 0.6700 | 0.7425 | 0.9417 | 0.7589 | 1.0000 | 1.0000 | 0.0000 | 0.6667 | 1.0000 |
| Existing strict cosine threshold (0.167) | 0.1000 | 0.0600 | 0.0675 | 0.2500 | 0.1515 | 0.1667 | 0.0000 | 0.7500 | 1.0000 | 0.2500 |
| Existing wide cosine threshold (0.3819) | 0.7667 | 0.6500 | 0.7200 | 0.9417 | 0.7495 | 0.7333 | 0.2000 | 0.0000 | 0.9091 | 1.0000 |
| Best calibrated cosine threshold | 0.5000 | 0.3100 | 0.3375 | 0.7500 | 0.4913 | 0.5333 | 0.0000 | 0.2000 | 1.0000 | 0.8000 |
| Top-1 / Top-2 distance margin | 0.0833 | 0.0500 | 0.0625 | 0.1000 | 0.0827 | 0.1000 | 0.1000 | 0.9000 | 0.6667 | 0.1000 |
| Combined embedding confidence | 0.7000 | 0.5400 | 0.5925 | 0.9167 | 0.6900 | 0.7000 | 0.1000 | 0.0000 | 0.9524 | 1.0000 |
| Cross-encoder reranker without abstention | 0.8167 | 0.7200 | 0.7975 | 0.9000 | 0.7710 | 1.0000 | 1.0000 | 0.0000 | 0.6667 | 1.0000 |
| Cross-encoder score-floor abstention | 0.7167 | 0.5400 | 0.6000 | 0.9000 | 0.6637 | 0.6667 | 0.0000 | 0.0000 | 1.0000 | 1.0000 |
| Cross-encoder top-1 / top-2 score margin | 0.0000 | 0.0000 | 0.0000 | 0.0000 | 0.0000 | 0.0000 | 0.0000 | 1.0000 |  | 0.0000 |
| Combined embedding + reranker | 0.8167 | 0.6600 | 0.7300 | 0.9000 | 0.7354 | 0.6667 | 0.0000 | 0.0000 | 1.0000 | 1.0000 |

## Strategy formulas

- **BGE-M3 baseline without abstention** (`baseline-bge-m3`): Always accept; keep cosine order
- **Existing strict cosine threshold (0.167)** (`cosine-strict-v2`): Accept candidates with distance <= 0.167 Parameters: {maxDistance=0.167}
- **Existing wide cosine threshold (0.3819)** (`cosine-wide-v2`): Accept candidates with distance <= 0.3819 Parameters: {maxDistance=0.3819}
- **Best calibrated cosine threshold** (`cosine-calibrated`): Accept candidates with distance <= T; T chosen on calibration Parameters: {maxDistance=0.2435}
- **Top-1 / Top-2 distance margin** (`embedding-margin`): Accept query if (d2 - d1) >= T; return full baseline order Parameters: {minMargin=0.115}
- **Combined embedding confidence** (`combined-embedding`): Accept if d1 <= Td and (d2 - d1) >= Tm; return distance-filtered candidates using Td Parameters: {minMargin=0.0, maxDistance=0.3}
- **Cross-encoder reranker without abstention** (`rerank-no-abstention`): Always accept; reorder by raw reranker score
- **Cross-encoder score-floor abstention** (`rerank-score-floor`): Accept candidates with score >= T; T chosen on calibration Parameters: {minScore=-1.3442}
- **Cross-encoder top-1 / top-2 score margin** (`rerank-score-margin`): Accept query if (s1 - s2) >= T; return full reranked order Parameters: {minScoreMargin=4.0}
- **Combined embedding + reranker** (`combined-embedding-rerank`): Accept if d1 <= Td and s1 >= Ts; return reranked ids with score >= Ts Parameters: {minScore=-3.0539, maxDistance=0.35}

No production threshold was selected.
