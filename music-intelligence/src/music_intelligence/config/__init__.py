"""Configuration loading."""

from music_intelligence.config.loader import load_config
from music_intelligence.config.models import ExperimentConfig

__all__ = ["ExperimentConfig", "load_config"]
