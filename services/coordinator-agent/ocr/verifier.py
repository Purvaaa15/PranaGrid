import hashlib
import io
import os
import re
import uuid
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional, Tuple

from PIL import Image
import pytesseract

from rag.pdf_extractor import extract_pdf_text

MANDATORY_DISCLAIMER = (
    "UNVERIFIED OCR-EXTRACTED DATA ONLY. Never treat automated extraction as legal consent "
    "verification or clinical compatibility determination. Authorized human review is mandatory."
)

_BLOOD_GROUP_RE = re.compile(r"\b(AB|A|B|O)\s*([+-])(?![A-Za-z0-9])", re.IGNORECASE)
_HLA_RE = re.compile(r"\b(?:HLA-)?([ABC]|DRB1|DQB1)\*\d{2}(?::\d{2})?\b", re.IGNORECASE)
_CASE_RE = re.compile(r"\b(CASE-[A-Z0-9-]+|DON-[A-Z0-9-]+|MRN-[A-Z0-9-]+)\b", re.IGNORECASE)
_DATE_RE = re.compile(r"\b(\d{4}-\d{2}-\d{2})\b")
_CONSENT_RE = re.compile(r"\b(consent|signature|witness|authorized|signed)\b", re.IGNORECASE)


def extract_text_from_bytes(filename: str, data: bytes, tesseract_cmd: str = "") -> Tuple[str, str]:
    """Returns (extracted_text, engine_used)."""
    lower = filename.lower()
    if lower.endswith(".pdf"):
        return extract_pdf_text(data), "pypdf"
    if lower.endswith((".txt", ".md", ".csv")):
        return data.decode("utf-8", errors="replace"), "utf8-text"
    if lower.endswith((".png", ".jpg", ".jpeg", ".bmp", ".tiff", ".webp")):
        if tesseract_cmd and os.path.exists(tesseract_cmd):
            pytesseract.pytesseract.tesseract_cmd = tesseract_cmd
        img = Image.open(io.BytesIO(data))
        text = pytesseract.image_to_string(img)
        return text, "tesseract-ocr"
    raise ValueError(f"Unsupported document file type: {filename}")


def parse_structured_fields(text: str, document_type: str) -> Tuple[Dict[str, Any], List[str]]:
    """Extracts structured candidate fields and flags conflicts/anomalies for human review."""
    anomalies: List[str] = []
    clean_text = (text or "").strip()
    if len(clean_text) < 10:
        anomalies.append("LOW_TEXT_VOLUME: Extracted text is very short; manual inspection required.")

    blood_matches = sorted({f"{m.group(1).upper()}{m.group(2)}" for m in _BLOOD_GROUP_RE.finditer(clean_text)})
    if len(blood_matches) > 1:
        anomalies.append(f"CONFLICTING_BLOOD_GROUPS: Multiple blood groups detected ({', '.join(blood_matches)}).")

    hla_matches = sorted({m.group(0).upper() for m in _HLA_RE.finditer(clean_text)})
    ref_codes = sorted({m.group(1).upper() for m in _CASE_RE.finditer(clean_text)})
    dates = sorted({m.group(1) for m in _DATE_RE.finditer(clean_text)})
    consent_terms = sorted({m.group(1).lower() for m in _CONSENT_RE.finditer(clean_text)})

    if document_type.upper() == "DONOR_CONSENT" and not consent_terms:
        anomalies.append("CONSENT_KEYWORDS_MISSING: No consent/signature/witness terms found.")

    if not blood_matches and document_type.upper() in ("LAB_REPORT", "BLOOD_GROUP_REPORT"):
        anomalies.append("BLOOD_GROUP_NOT_DETECTED: Expected blood group not found in extracted text.")

    fields: Dict[str, Any] = {
        "blood_groups_detected": blood_matches,
        "hla_markers_detected": hla_matches,
        "reference_codes": ref_codes,
        "dates_detected": dates,
        "consent_keywords_detected": consent_terms,
        "text_length": len(clean_text),
        "raw_text_preview": clean_text[:600],
    }
    return fields, anomalies


def process_and_log_document(
    db,
    filename: str,
    data: bytes,
    document_type: str,
    case_id: Optional[str],
    uploaded_by: str,
    tesseract_cmd: str = "",
) -> Dict[str, Any]:
    safe_name = re.sub(r"[^a-zA-Z0-9._-]", "_", filename or "document")
    content_hash = hashlib.sha256(data).hexdigest()
    text, engine = extract_text_from_bytes(safe_name, data, tesseract_cmd)
    fields, anomalies = parse_structured_fields(text, document_type)
    status = "FLAGGED_FOR_REVIEW" if anomalies else "UNVERIFIED_REQUIRES_HUMAN_REVIEW"
    doc_id = str(uuid.uuid4())
    now = datetime.now(timezone.utc)

    if db is not None:
        from psycopg.types.json import Jsonb

        with db.connect() as conn:
            conn.execute(
                """
                INSERT INTO document_verifications (
                    id, case_id, document_type, filename, content_hash, verification_status,
                    extracted_json, anomalies_json, disclaimer, uploaded_by, created_at
                ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                """,
                (
                    doc_id, case_id, document_type.upper(), safe_name, content_hash,
                    status, Jsonb(fields), Jsonb(anomalies), MANDATORY_DISCLAIMER, uploaded_by, now,
                ),
            )
            conn.execute(
                """
                INSERT INTO document_access_logs (id, document_id, actor, action, accessed_at)
                VALUES (%s,%s,%s,%s,%s)
                """,
                (str(uuid.uuid4()), doc_id, uploaded_by, "UPLOAD_AND_OCR_EXTRACT", now),
            )
            conn.commit()

    return {
        "document_id": doc_id,
        "case_id": case_id,
        "document_type": document_type.upper(),
        "filename": safe_name,
        "content_hash": content_hash,
        "verification_status": status,
        "ocr_engine": engine,
        "extracted_fields": fields,
        "anomalies": anomalies,
        "disclaimer": MANDATORY_DISCLAIMER,
    }
