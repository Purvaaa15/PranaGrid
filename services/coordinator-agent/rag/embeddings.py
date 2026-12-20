import hashlib
import math
import re
from typing import List, Protocol

EMBEDDING_DIM = 384
_TOKEN_RE = re.compile(r"[a-z0-9]+")


class EmbeddingProvider(Protocol):
    dimension: int

    def embed(self, text: str) -> List[float]:
        ...


class HashEmbeddingProvider:
    """
    Lightweight, deterministic 384-dim hashed bag-of-words + bigram embedding.
    Designed for laptop-friendly offline development without PyTorch/GPU.
    Replace with a cloud embedding provider (e.g., Gemini text-embedding) for production RAG.
    """

    dimension = EMBEDDING_DIM

    def embed(self, text: str) -> List[float]:
        vec = [0.0] * self.dimension
        tokens = _TOKEN_RE.findall((text or "").lower())
        if not tokens:
            return vec

        features = list(tokens)
        for i in range(len(tokens) - 1):
            features.append(f"{tokens[i]}_{tokens[i + 1]}")

        for feat in features:
            digest = hashlib.blake2b(feat.encode("utf-8"), digest_size=8).digest()
            idx = int.from_bytes(digest[:4], "little") % self.dimension
            sign = 1.0 if (digest[4] & 1) == 0 else -1.0
            vec[idx] += sign

        norm = math.sqrt(sum(v * v for v in vec))
        if norm > 0:
            vec = [round(v / norm, 6) for v in vec]
        return vec
