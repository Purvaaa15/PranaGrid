from typing import List


def chunk_text(text: str, chunk_words: int = 120, overlap_words: int = 25) -> List[str]:
    """Splits text into overlapping word chunks preserving sentence readability."""
    words = (text or "").split()
    if not words:
        return []
    if len(words) <= chunk_words:
        return [" ".join(words)]

    chunks: List[str] = []
    step = max(1, chunk_words - overlap_words)
    for start in range(0, len(words), step):
        slice_words = words[start:start + chunk_words]
        if not slice_words:
            break
        chunks.append(" ".join(slice_words))
        if start + chunk_words >= len(words):
            break
    return chunks
