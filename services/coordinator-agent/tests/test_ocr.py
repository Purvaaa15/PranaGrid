import io
import os
from PIL import Image, ImageDraw
import pytest

from ocr.verifier import MANDATORY_DISCLAIMER, parse_structured_fields, process_and_log_document


def test_parse_structured_fields_flags_conflicts_and_missing_consent():
    fields, anomalies = parse_structured_fields(
        "CASE-1234 DON-99 Blood group A+ listed, addendum states B- HLA-A*01 2026-12-20",
        document_type="DONOR_CONSENT",
    )
    assert fields["blood_groups_detected"] == ["A+", "B-"]
    assert "HLA-A*01" in fields["hla_markers_detected"]
    assert "CASE-1234" in fields["reference_codes"]
    assert any("CONFLICTING_BLOOD_GROUPS" in a for a in anomalies)
    assert any("CONSENT_KEYWORDS_MISSING" in a for a in anomalies)


def test_real_tesseract_ocr_extraction_on_synthetic_png():
    tess_path = r"C:\Program Files\Tesseract-OCR\tesseract.exe"
    if not os.path.exists(tess_path):
        pytest.skip("Tesseract OCR binary not installed")

    img = Image.new("RGB", (700, 180), color="white")
    draw = ImageDraw.Draw(img)
    draw.text((20, 40), "SYNTHETIC LAB REPORT CASE-7788", fill="black")
    draw.text((20, 80), "Blood Group: O+  Date: 2026-12-20", fill="black")
    draw.text((20, 120), "Donor Consent Signed Witness Verified", fill="black")
    buf = io.BytesIO()
    img.save(buf, format="PNG")

    result = process_and_log_document(
        db=None,
        filename="synthetic_lab.png",
        data=buf.getvalue(),
        document_type="LAB_REPORT",
        case_id="CASE-7788",
        uploaded_by="pytest",
        tesseract_cmd=tess_path,
    )
    assert result["ocr_engine"] == "tesseract-ocr"
    assert result["disclaimer"] == MANDATORY_DISCLAIMER
    assert result["verification_status"] in ("UNVERIFIED_REQUIRES_HUMAN_REVIEW", "FLAGGED_FOR_REVIEW")
    assert result["extracted_fields"]["text_length"] > 10
