# Music Intelligence Engine

This directory is an independent Python subsystem. It does not import or modify the Java Spring Boot application in the repository root.

The long-term goal is a music understanding and retrieval engine. This milestone only builds the foundation and a reproducible proof of concept that extracts audio embeddings with a pretrained encoder.

The vectors produced here are learned audio representations. They are not predictions of mood, genre, valence, arousal, or any other semantic attribute.

## Relationship to the Java application

The existing application remains the playlist and Spotify service. This subsystem is not called by Spring Boot yet, and it does not call Spotify. A later milestone may expose an API. Nothing in this directory changes the Java build, dependencies, or configuration.

## Current scope

Implemented:

- YAML experiment configuration
- JSONL dataset manifests
- Audio loading, mono conversion, resampling, validation, and fixed windows
- A MERT-v1-95M encoder wrapper
- Recording-level embeddings stored as NumPy archives plus JSONL metadata
- Environment, dataset, and extraction scripts
- Offline unit tests

Not implemented: training, fine-tuning, classification or regression heads, text-audio retrieval, vector search, FastAPI, Spotify, or playlist generation.

## Architecture

```text
manifest JSONL
    -> audio load / mono / resample / validate
    -> 5-second windows
    -> MERT window embeddings
    -> mean-pooled recording embedding
    -> embeddings.npz + tracks.jsonl + windows.jsonl
```

`src/music_intelligence/` separates configuration, ingestion, audio, encoders, and embedding storage. Scripts are thin command-line entry points.

One small structural addition beyond the requested layout is `embeddings/pipeline.py`, which keeps the extraction sequence out of the script.

## MERT requirements

These values were checked against the published model card, `config.json`, and `preprocessor_config.json` for `m-a-p/MERT-v1-95M`:

- input sample rate: 24 kHz
- pre-training context: 5 seconds
- hidden size: 768
- feature rate: 75 Hz
- loading uses `Wav2Vec2FeatureExtractor` and `AutoModel` with `trust_remote_code=True`
- the current preprocessor sets `do_normalize: true`, so this pipeline does not normalise the waveform itself

MERT is an audio encoder, not a joint text-audio model. The default window is 5 seconds and is configurable. A shorter final window is zero-padded, and pooling uses only the frames that belong to the unpadded samples.

Pooling is `mean_last_hidden_state`: mean over time of the last hidden state, then an equal-weight mean over windows. This is the existing baseline. It discards within-window time order, and the last layer is not guaranteed to be the best layer for every later task. Duration-weighted window averaging is a separate future experiment and is not part of this baseline.

`transformers` is pinned to 4.47.1 because later 4.x releases broke this custom MERT code until the model repository added `conv_pos_batch_norm`.

## Setup

Python 3.11 is required.

```powershell
cd music-intelligence
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install -U pip
pip install -e ".[dev]"
```

The pinned PyTorch wheels from PyPI are the CPU builds on Windows. For CUDA, install the matching CUDA wheels from the official PyTorch index after creating the environment, then reinstall the remaining pins if needed.

MP3 decoding may require FFmpeg on the system path. WAV files used by the unit tests do not.

Copy `.env.example` to `.env` only if you need the optional variables. The Java application's `.env` is separate.

## Dataset preparation

Follow [data/README.md](data/README.md). Do not download the full MTG-Jamendo corpus for the first experiment. Place a small local sample under `data/raw/mtg-jamendo/` and write `data/manifests/mtg-jamendo-sample.jsonl`.

Metadata and audio licenses must be recorded separately. The metadata license does not apply to the audio files.

## Validate

```powershell
python scripts/validate_environment.py --config configs/default.yaml
python scripts/validate_dataset.py --config configs/default.yaml
```

To check that the encoder can be loaded from the local cache:

```powershell
python scripts/validate_environment.py --config configs/default.yaml --load-encoder
```

Add `--allow-download` only when you intend to download the checkpoint.

## Extract embeddings

```powershell
python scripts/extract_embeddings.py --config configs/default.yaml --limit 100
```

The command supports CPU, CUDA when the installed PyTorch build can see a GPU, and the configured batch size. A second run with the same manifest, audio files, and configuration skips tracks that already succeeded. The fingerprint includes SHA-256 hashes of the selected audio files and every setting that can change embeddings. If the output directory belongs to a different fingerprint, the command stops unless `--force` is passed. Default and CPU smoke configs pin MERT to the immutable revision `12af15fef9d0ac838c3f475bfbbf26d2060dd4f5`. Run metadata records both the requested revision and the revision resolved from the loaded checkpoint.

Outputs are written to `data/processed/embeddings/mert-v1-95m/`:

- `embeddings.npz` — track ids and recording vectors
- `windows.npz` — window vectors
- `tracks.jsonl` — track id, encoder, dimension, window count, pooling, timestamp, status, failure reason
- `windows.jsonl` — window boundaries and padding
- `run_metadata.json` — fingerprint and configuration summary

Failed recordings stay in `tracks.jsonl` with a failure reason. They are not dropped silently.

## Notebook baseline recovery

The historical Colab notebook used five relative 5-second excerpts, all 13 MERT representations H0–H12, mean pooling, and source-track retrieval. That path is separate from the default last-layer contiguous-window extractor.

```powershell
python scripts/recover_baseline.py --audio-dir C:\Users\gabri\Downloads --device cpu
python scripts/recompute_baseline.py --from-frames
```

`recover_baseline.py` writes frame tensors, pooled vectors, and JSON metadata under `data/processed/baseline-recovery/`. Those arrays stay out of git. `recompute_baseline.py` rebuilds pooling, cosine scores, layer gaps, and retrieval metrics from the cache without loading MERT again.

## Cached representation experiments

After the recovery cache exists, pooling, normalization, and distance comparisons run from `frames.npz` only:

```powershell
python scripts/run_cached_experiments.py
```

The script evaluates H0–H12 with mean, max, std, and mean+std pooling, L2 on and off, and cosine versus Euclidean retrieval. Every row is five-track source-track identification. Precision@4 divides same-track hits in the top 4 by 4. Recall@4 divides those hits by the four remaining same-track excerpts, so the two scores stay equal on this five-track layout. The cache must contain exactly five tracks and five excerpts per track before the chance Precision@4 baseline `4/24` is used. Track-level bootstrap intervals stay coarse because there are only five tracks; 10,000 iterations do not increase that sample. The append-only registry is `experiments/cached-representation-registry.jsonl`. Negative results stay in that file.

Distance and song-level follow-ups also run from the same cache:

```powershell
python scripts/run_song_level_cache.py
```

That script compares Manhattan, angular, and leave-one-track-out regularized Mahalanobis rankings with cosine and Euclidean, then scores five song-level aggregation methods. The registry is `experiments/song-level-cache-registry.jsonl`. Angular-versus-cosine ranking agreement is an implementation sanity check, not evidence that angular distance is a better metric. Mahalanobis stays an exploratory comparison: each fit uses 20 correlated excerpts from four tracks in 768 dimensions.

Song-level methods all use one query excerpt. The query excerpt is removed from its own song before that song is scored. Other songs keep every available excerpt.

- `mean_song_vector`: cosine between the query excerpt and the mean of the candidate song's remaining excerpts.
- `segment_centroid`: cosine between the query excerpt and the centroid of the candidate song's remaining excerpts. After the self-comparison fix this is the same scoring rule as `mean_song_vector`. The previous query-song centroid used the same members as the own-song candidate centroid and scored 1.0 by construction.
- `max_segment_similarity`: maximum cosine between the query excerpt and a remaining candidate excerpt.
- `topk_segment_average`: mean of the top-k excerpt cosines, with `k=2`. If fewer than `k` excerpts remain, `k` is reduced to the remaining count.
- `mean_segment_similarity`: mean cosine over the remaining candidate excerpts.

## Tests

```powershell
pytest
ruff check src tests scripts
```

Unit tests generate synthetic WAV files and use a fake encoder. They do not download models, datasets, or audio, and they do not need a GPU or a network connection.

The integration test runs only when a local checkpoint and sample file are available:

```powershell
$env:MUSIC_INTELLIGENCE_RUN_INTEGRATION = "1"
$env:MUSIC_INTELLIGENCE_SAMPLE_AUDIO = "C:\path\to\sample.wav"
pytest tests/integration -m integration
```

## Limitations

- No semantic labels are predicted.
- Mean pooling is a baseline, not a tuned representation.
- The first experiment is a small local sample, not the full dataset.
- CUDA depends on the installed PyTorch build.
- Re-running without `--force` keeps previously successful tracks even if `--limit` is smaller.

## Before the first real extraction

1. Install Python 3.11 and the package.
2. Download a small MTG-Jamendo sample and its per-track audio licenses.
3. Create the JSONL manifest.
4. Validate the dataset.
5. Allow the MERT checkpoint to download, or place it in the local cache.
6. Run extraction and inspect `tracks.jsonl` for failures.
