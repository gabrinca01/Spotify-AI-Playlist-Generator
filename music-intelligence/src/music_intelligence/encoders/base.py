"""Encoder abstraction used by the extraction pipeline."""

from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass

import numpy as np


@dataclass(frozen=True)
class WindowEmbedding:
    vector: np.ndarray
    pooling: str


class AudioEncoder(ABC):
    """Pretrained audio encoder. Implementations must not train or fine-tune."""

    @property
    @abstractmethod
    def name(self) -> str:
        raise NotImplementedError

    @property
    @abstractmethod
    def revision(self) -> str:
        raise NotImplementedError

    @property
    @abstractmethod
    def sample_rate(self) -> int:
        raise NotImplementedError

    @property
    @abstractmethod
    def embedding_dimension(self) -> int:
        raise NotImplementedError

    @property
    @abstractmethod
    def pooling(self) -> str:
        raise NotImplementedError

    @abstractmethod
    def encode_windows(
        self,
        windows: list[np.ndarray],
        batch_size: int,
        valid_samples: list[int] | None = None,
    ) -> list[WindowEmbedding]:
        """Encode mono windows already resampled to ``sample_rate``.

        ``valid_samples`` is the unpadded length of each window. When omitted,
        the full window length is treated as valid.
        """
        raise NotImplementedError
