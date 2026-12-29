# Dataset layout

This directory holds local dataset files. Audio, manifests derived from a download, and generated embeddings are not committed.

```text
data/
  raw/mtg-jamendo/          unpacked audio, for example 14/214.mp3
  manifests/                JSONL manifests you create
  splits/                   optional split lists
  processed/embeddings/     extraction outputs
```

## Manifest format

The pipeline reads JSONL: one JSON object per line. JSONL is used because tags and extra annotations are lists and objects, and each line can be validated on its own.

Required fields:

| Field | Meaning |
|---|---|
| `track_id` | Stable track identifier |
| `dataset` | Dataset name, for example `mtg-jamendo` |
| `audio_path` | Path relative to `dataset.audio_root`, or an absolute path |
| `audio_license` | License of that recording, copied from the dataset's per-track license file |
| `metadata_license` | License of the metadata record |
| `source_url` | Source page for the track |
| `split` | Split assignment, for example `train`, `validation`, or `test` |
| `audio_available` | `true` only when the audio file is present locally |

Optional fields: `artist_id`, `album_id`, `genre_tags`, `mood_theme_tags`, `annotations`, `notes`.

Example line:

```json
{"track_id":"track_0000214","dataset":"mtg-jamendo","audio_path":"14/214.mp3","artist_id":"artist_000014","album_id":"album_000031","genre_tags":["punkrock"],"mood_theme_tags":[],"annotations":{"duration_seconds":124.6},"audio_license":"COPY-FROM-audio_licenses.txt","metadata_license":"CC BY-NC-SA 4.0","source_url":"https://www.jamendo.com/track/214","split":"train","audio_available":true,"notes":""}
```

Replace `COPY-FROM-audio_licenses.txt` with the license recorded for that file. Do not copy the metadata license into `audio_license`.

## Obtaining MTG-Jamendo

The pipeline never downloads the dataset.

1. Read the dataset page and repository: https://github.com/MTG/mtg-jamendo-dataset
2. Download metadata from that repository. Useful files include `data/autotagging.tsv` or a subset TSV, `data/raw.meta.tsv`, the split files, and `audio_licenses.txt`.
3. Download audio yourself with the dataset's own download script, or copy a small manually chosen subset. The full `raw_30s` audio release is hundreds of gigabytes. The first experiment needs about 100–200 recordings, not the full corpus.
4. Unpack audio under `data/raw/mtg-jamendo/` so a metadata path such as `14/214.mp3` resolves from `dataset.audio_root`.
5. Write `data/manifests/mtg-jamendo-sample.jsonl` with one line per selected track.
6. Run `python scripts/validate_dataset.py --config configs/default.yaml`.

If the manifest or audio is missing, validation and extraction stop with an error. They do not create placeholder recordings.

## Licensing

Record metadata licensing and audio licensing separately.

- The MTG-Jamendo repository states that its metadata is licensed under CC BY-NC-SA 4.0.
- Each audio file has its own Creative Commons license. Those licenses are listed per track in `audio_licenses.txt` and can differ by track, including non-commercial and no-derivatives terms.
- The dataset is offered for non-commercial research. Commercial use requires separate authorization from Jamendo.

A metadata license does not grant rights to the audio. Keep both values on every manifest row, and keep the source URL so the recording can be attributed.

MERT-v1-95M is published under CC BY-NC 4.0. Check that license before any use beyond this research foundation.
