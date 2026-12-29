"""Check Python, audio libraries, CUDA, and optional encoder loading."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src"
if str(SRC) not in sys.path:
    sys.path.insert(0, str(SRC))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--config", default=str(ROOT / "configs" / "default.yaml"))
    parser.add_argument(
        "--load-encoder",
        action="store_true",
        help="Load the configured encoder. Uses local files only unless --allow-download is set.",
    )
    parser.add_argument(
        "--allow-download",
        action="store_true",
        help="Allow the encoder check to download weights that are not already cached.",
    )
    args = parser.parse_args(argv)

    failures: list[str] = []
    print(f"python: {sys.version.split()[0]}")
    if sys.version_info[:2] != (3, 11):
        failures.append("Python 3.11 is required")

    try:
        import torch
        import torchaudio

        print(f"torch: {torch.__version__}")
        print(f"torchaudio: {torchaudio.__version__}")
        print(f"cuda_available: {torch.cuda.is_available()}")
        if torch.cuda.is_available():
            print(f"cuda_device: {torch.cuda.get_device_name(0)}")
    except Exception as exc:
        failures.append(f"PyTorch or torchaudio import failed: {exc}")
        torch = None  # noqa: F841

    for module_name in ("transformers", "librosa", "numpy", "pandas", "sklearn", "yaml", "soundfile"):
        try:
            module = __import__(module_name)
            version = getattr(module, "__version__", "unknown")
            print(f"{module_name}: {version}")
        except Exception as exc:
            failures.append(f"{module_name} import failed: {exc}")

    try:
        from music_intelligence.config import load_config

        config = load_config(args.config)
        print(f"config: {config.source_path}")
        print(f"encoder: {config.encoder.name}@{config.encoder.revision}")
        print(f"configured_sample_rate: {config.audio.sample_rate}")
        print(f"configured_device: {config.runtime.device}")
    except Exception as exc:
        failures.append(f"Configuration could not be loaded: {exc}")
        config = None

    if args.load_encoder and config is not None:
        from dataclasses import replace

        from music_intelligence.encoders import MertEncoder
        from music_intelligence.exceptions import EncoderError

        encoder_config = config.encoder
        if not args.allow_download:
            encoder_config = replace(encoder_config, local_files_only=True)
        try:
            encoder = MertEncoder(encoder_config, config.runtime.device)
            print(f"encoder_loaded: {encoder.name}")
            print(f"encoder_sample_rate: {encoder.sample_rate}")
            print(f"encoder_dimension: {encoder.embedding_dimension}")
        except EncoderError as exc:
            failures.append(str(exc))

    if failures:
        print("environment: FAILED")
        for item in failures:
            print(f"- {item}")
        return 1
    print("environment: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
