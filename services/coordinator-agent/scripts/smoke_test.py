"""Live standalone verification for Phase 3 coordinator-agent against pgvector + Tesseract OCR."""
import io
import os
import sys
import uuid
from pathlib import Path

from fastapi.testclient import TestClient
from PIL import Image, ImageDraw


def load_root_env():
    env_path = Path(__file__).resolve().parents[3] / ".env"
    for line in env_path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            k, v = line.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip())


def main():
    load_root_env()
    # Force IPv4 loopback on Windows so libpq doesn't stall on ::1 before falling back to 127.0.0.1
    if os.environ.get("POSTGRES_HOST", "").lower() in ("", "localhost"):
        os.environ["POSTGRES_HOST"] = "127.0.0.1"
    os.environ.setdefault("COORDINATOR_KAFKA_ENABLED", "false")
    os.environ.setdefault("COORDINATOR_SEED_DEMO_DATA", "true")
    svc_dir = Path(__file__).resolve().parents[1]
    os.chdir(svc_dir)
    sys.path.insert(0, str(svc_dir))

    from app.main import app

    with TestClient(app) as client:
        # 1. Health & readiness
        assert client.get("/healthz").status_code == 200
        assert client.get("/readyz").status_code == 200
        print("[PASS] /healthz & /readyz + pgvector schema migrations + demo seed")

        # 2. RAG query returns cited SOPs
        r = client.post("/api/v1/rag/query", json={
            "query": "temperature excursion breach heart diversion approval",
            "organ_scope": "HEART",
            "top_k": 3,
        })
        assert r.status_code == 200, r.text
        cites = r.json()["citations"]
        assert len(cites) >= 1
        assert cites[0]["authority_status"] == "SYNTHETIC_DEMO_SOP"
        print(f"[PASS] pgvector RAG retrieval ({len(cites)} citations, top={cites[0]['doc_code']} sim={cites[0]['similarity_score']})")

        # 3. OCR verification on synthetic PNG using real Tesseract
        img = Image.new("RGB", (760, 180), color="white")
        draw = ImageDraw.Draw(img)
        draw.text((20, 40), "SYNTHETIC LAB REPORT CASE-OCR-01", fill="black")
        draw.text((20, 80), "Blood Group: A+  HLA-A*01  Date: 2026-12-20", fill="black")
        draw.text((20, 120), "Conflicting addendum Blood Group: B-", fill="black")
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        ocr_r = client.post(
            "/api/v1/ocr/verify",
            data={"document_type": "LAB_REPORT", "case_id": "CASE-OCR-01", "uploaded_by": "smoke-test"},
            files={"file": ("lab_report.png", buf.getvalue(), "image/png")},
        )
        assert ocr_r.status_code == 201, ocr_r.text
        ocr_data = ocr_r.json()
        assert ocr_data["ocr_engine"] == "tesseract-ocr"
        print(f"[PASS] Tesseract OCR verified (status={ocr_data['verification_status']}, anomalies={ocr_data['anomalies']})")

        # 4. Trigger LangGraph emergency workflow (hospital ICU unavailable)
        evt_id = str(uuid.uuid4())
        wf_r = client.post("/api/v1/workflows/emergency", json={
            "event_id": evt_id,
            "case_id": "SIM-CASE-BREACH-02",
            "incident_type": "telemetry.breach",
            "current_hospital_id": "HOSP-AIIMS-DEL",
            "product_type": "HEART",
            "ambulance_lat": 28.6139,
            "ambulance_lon": 77.2090,
            "remaining_window_minutes": 180.0,
            "temperature_c": 11.6,
            "breach_details": "Simulated cold-chain excursion",
        })
        assert wf_r.status_code == 201, wf_r.text
        wf = wf_r.json()
        assert wf["status"] == "AWAITING_HUMAN_APPROVAL"
        rec_id = wf["packet"]["recommended_backup_hospital"]["hospital_id"]
        assert rec_id == "HOSP-MAX-SAKET", f"Expected HOSP-MAX-SAKET, got {rec_id}"
        print(f"[PASS] LangGraph workflow paused at AWAITING_HUMAN_APPROVAL (wf={wf['workflow_id']}, recommended={rec_id})")

        # 5. Idempotent replay guard
        replay = client.post("/api/v1/workflows/emergency", json={
            "event_id": evt_id,
            "case_id": "SIM-CASE-BREACH-02",
            "incident_type": "telemetry.breach",
        }).json()
        assert replay["idempotent_replay"] is True
        print("[PASS] Idempotent replay detected and short-circuited")

        # 6. Human approval RBAC check (coordinator blocked with 403, surgeon approves)
        deny = client.post(f"/api/v1/workflows/{wf['workflow_id']}/approve", json={
            "actor": "coord@demo", "role": "HOSPITAL_COORDINATOR", "rationale": "Attempting unauthorized approval",
        })
        assert deny.status_code == 403
        ok = client.post(f"/api/v1/workflows/{wf['workflow_id']}/approve", json={
            "actor": "surgeon@demo", "role": "TRANSPLANT_SURGEON", "rationale": "Verified backup OR and ICU readiness manually",
        })
        assert ok.status_code == 200 and ok.json()["status"] == "APPROVED"
        print("[PASS] Human approval gate enforced (coordinator 403, surgeon APPROVED)")

        # 7. Checkpoints & metrics
        detail = client.get(f"/api/v1/workflows/{wf['workflow_id']}").json()
        assert len(detail["checkpoints"]) >= 8
        print(f"[PASS] Workflow checkpoints persisted ({len(detail['checkpoints'])} steps)")
        print("\nALL PHASE 3 STANDALONE VERIFICATION CHECKS PASSED!")


if __name__ == "__main__":
    main()
