"""Domain errors for configuration, datasets, audio, and encoders."""


class MusicIntelligenceError(Exception):
    """Base error for this subsystem."""


class ConfigurationError(MusicIntelligenceError):
    """Raised when a YAML configuration is missing or invalid."""


class ManifestError(MusicIntelligenceError):
    """Raised when a dataset manifest cannot be parsed or validated."""


class DatasetUnavailableError(MusicIntelligenceError):
    """Raised when required local dataset files are absent."""


class AudioProcessingError(MusicIntelligenceError):
    """Raised when one recording cannot be loaded or preprocessed."""

    def __init__(self, message: str, *, reason: str) -> None:
        super().__init__(message)
        self.reason = reason


class EncoderError(MusicIntelligenceError):
    """Raised when the encoder cannot be loaded or cannot run inference."""
