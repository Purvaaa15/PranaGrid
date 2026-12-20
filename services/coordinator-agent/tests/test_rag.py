from rag.chunker import chunk_text
from rag.embeddings import EMBEDDING_DIM, HashEmbeddingProvider


def test_chunker_splits_with_overlap():
    text = " ".join(f"w{i}" for i in range(250))
    chunks = chunk_text(text, chunk_words=100, overlap_words=20)
    assert len(chunks) == 3
    assert chunks[0].split()[-1] == "w99"
    assert chunks[1].split()[0] == "w80"


def test_hash_embeddings_are_deterministic_and_normalized():
    emb = HashEmbeddingProvider()
    v1 = emb.embed("cold chain temperature excursion breach heart")
    v2 = emb.embed("cold chain temperature excursion breach heart")
    v3 = emb.embed("unrelated garden flowers sunshine")
    assert len(v1) == EMBEDDING_DIM
    assert v1 == v2
    # Dot product of matching texts > unrelated texts
    dot_same = sum(a * b for a, b in zip(v1, v2))
    dot_diff = sum(a * b for a, b in zip(v1, v3))
    assert dot_same > 0.99
    assert dot_diff < dot_same
