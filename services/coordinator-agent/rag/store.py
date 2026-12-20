import hashlib
import uuid
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional

from pgvector.psycopg import Vector

from app.db import Database
from rag.chunker import chunk_text
from rag.embeddings import EmbeddingProvider


class RagStore:
    """Versioned pgvector-backed compliance document store with citation metadata."""

    def __init__(self, db: Database, embedder: EmbeddingProvider):
        self.db = db
        self.embedder = embedder

    def ingest_document(
        self,
        doc_code: str,
        version: int,
        source_title: str,
        issuing_authority: str,
        authority_status: str,
        organ_scope: str,
        content: str,
        filename: Optional[str] = None,
    ) -> Dict[str, Any]:
        norm_code = doc_code.strip().upper()
        norm_scope = organ_scope.strip().upper()
        content_hash = hashlib.sha256(content.encode("utf-8")).hexdigest()
        chunks = chunk_text(content)
        if not chunks:
            raise ValueError("Document contains no extractable text")

        doc_id = str(uuid.uuid4())
        now = datetime.now(timezone.utc)

        with self.db.connect() as conn:
            # Skip silently if identical (doc_code, version) already exists
            existing = conn.execute(
                "SELECT id, content_hash FROM guideline_documents WHERE doc_code = %s AND version = %s",
                (norm_code, version),
            ).fetchone()
            if existing:
                return {
                    "document_id": str(existing[0]),
                    "doc_code": norm_code,
                    "version": version,
                    "status": "ALREADY_EXISTS",
                    "chunks_indexed": 0,
                }

            conn.execute(
                """
                INSERT INTO guideline_documents (
                    id, doc_code, version, source_title, issuing_authority,
                    authority_status, organ_scope, filename, content_hash, active, ingested_at
                ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,TRUE,%s)
                """,
                (doc_id, norm_code, version, source_title.strip(), issuing_authority.strip(),
                 authority_status.strip().upper(), norm_scope, filename, content_hash, now),
            )

            for idx, chunk in enumerate(chunks):
                vec = Vector(self.embedder.embed(chunk))
                conn.execute(
                    """
                    INSERT INTO guideline_chunks (
                        id, document_id, doc_code, version, chunk_index, organ_scope, content, embedding, created_at
                    ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s)
                    """,
                    (str(uuid.uuid4()), doc_id, norm_code, version, idx, norm_scope, chunk, vec, now),
                )
            conn.commit()

        return {
            "document_id": doc_id,
            "doc_code": norm_code,
            "version": version,
            "source_title": source_title.strip(),
            "authority_status": authority_status.strip().upper(),
            "chunks_indexed": len(chunks),
            "content_hash": content_hash,
            "status": "INGESTED",
        }

    def search(self, query: str, organ_scope: Optional[str] = None, top_k: int = 3) -> List[Dict[str, Any]]:
        q_vec = Vector(self.embedder.embed(query))
        scope = organ_scope.strip().upper() if organ_scope else None

        sql = """
            SELECT
                c.document_id, c.doc_code, c.version, d.source_title, d.issuing_authority,
                d.authority_status, c.chunk_index,
                1 - (c.embedding <=> %s) AS similarity,
                c.content
            FROM guideline_chunks c
            JOIN guideline_documents d ON d.id = c.document_id
            WHERE d.active = TRUE
        """
        params: List[Any] = [q_vec]
        if scope:
            sql += " AND (c.organ_scope = 'ALL' OR c.organ_scope = %s)"
            params.append(scope)
        sql += " ORDER BY c.embedding <=> %s LIMIT %s"
        params.extend([q_vec, top_k])

        results: List[Dict[str, Any]] = []
        with self.db.connect() as conn:
            rows = conn.execute(sql, params).fetchall()
            for r in rows:
                sim = float(r[7]) if r[7] is not None else 0.0
                results.append({
                    "document_id": str(r[0]),
                    "doc_code": r[1],
                    "version": int(r[2]),
                    "source_title": r[3],
                    "issuing_authority": r[4],
                    "authority_status": r[5],
                    "chunk_index": int(r[6]),
                    "similarity_score": round(max(0.0, min(1.0, sim)), 4),
                    "excerpt": r[8],
                })
        return results

    def list_documents(self) -> List[Dict[str, Any]]:
        with self.db.connect() as conn:
            rows = conn.execute(
                """
                SELECT id, doc_code, version, source_title, issuing_authority, authority_status,
                       organ_scope, content_hash, active, ingested_at
                FROM guideline_documents
                ORDER BY doc_code ASC, version DESC
                """
            ).fetchall()
            return [
                {
                    "document_id": str(r[0]),
                    "doc_code": r[1],
                    "version": int(r[2]),
                    "source_title": r[3],
                    "issuing_authority": r[4],
                    "authority_status": r[5],
                    "organ_scope": r[6],
                    "content_hash": r[7],
                    "active": bool(r[8]),
                    "ingested_at": r[9].isoformat(),
                }
                for r in rows
            ]
