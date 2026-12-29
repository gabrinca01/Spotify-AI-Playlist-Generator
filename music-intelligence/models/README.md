# Models

Pretrained weights are not stored in Git.

The default encoder is `m-a-p/MERT-v1-95M`. The first encoder load downloads that checkpoint into the local Hugging Face cache, unless `encoder.local_files_only` is true.

To keep a copy inside this directory, download it yourself and point a later config at that local path. Do not commit the weights.

MERT-v1-95M is an audio encoder. Its published license is CC BY-NC 4.0.
