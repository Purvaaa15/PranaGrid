import uuid
from datetime import datetime, timedelta, timezone

from agents.readiness import evaluate_backup_hospitals
from agents.workflow import CoordinatorWorkflowService


class FakeRagStore:
    def search(self, query, organ_scope=None, top_k=3):
        return [{
            "document_id": "doc-1",
            "doc_code": "DEMO-SOP-TEMP-EXCURSION",
            "version": 1,
            "source_title": "SYNTHETIC DEMO SOP",
            "issuing_authority": "PranaGrid Dev Sandbox",
            "authority_status": "SYNTHETIC_DEMO_SOP",
            "chunk_index": 0,
            "similarity_score": 0.87,
            "excerpt": "Require explicit human approval before diversion.",
        }]


def _sample_hospitals():
    now = datetime.now(timezone.utc)
    return [
        {
            "hospital_id": "H-CURR", "hospital_name": "Current Hosp", "city": "Delhi", "region_code": "NORTH",
            "latitude": 28.5672, "longitude": 77.2100, "icu_beds_available": 0, "or_available": False,
            "surgeon_available": False, "transplant_team_ready": False, "blood_bank_ready": True,
            "operational_status": "ACTIVE", "confirmed_at": now, "expires_at": now + timedelta(minutes=30),
        },
        {
            "hospital_id": "H-STALE", "hospital_name": "Stale Hosp", "city": "Noida", "region_code": "NORTH",
            "latitude": 28.5355, "longitude": 77.3910, "icu_beds_available": 10, "or_available": True,
            "surgeon_available": True, "transplant_team_ready": True, "blood_bank_ready": True,
            "operational_status": "ACTIVE", "confirmed_at": now - timedelta(hours=2), "expires_at": now - timedelta(hours=1),
        },
        {
            "hospital_id": "H-READY", "hospital_name": "Ready Backup Hosp", "city": "Delhi", "region_code": "NORTH",
            "latitude": 28.5274, "longitude": 77.2121, "icu_beds_available": 4, "or_available": True,
            "surgeon_available": True, "transplant_team_ready": True, "blood_bank_ready": True,
            "operational_status": "ACTIVE", "confirmed_at": now, "expires_at": now + timedelta(minutes=45),
        },
    ]


def test_readiness_rejects_expired_and_picks_fresh_feasible_hospital():
    evaluated = evaluate_backup_hospitals(
        hospitals=_sample_hospitals(),
        current_hospital_id="H-CURR",
        amb_lat=28.6139,
        amb_lon=77.2090,
        remaining_window_minutes=120.0,
        now=datetime.now(timezone.utc),
    )
    assert len(evaluated) == 2  # H-CURR excluded
    assert evaluated[0]["hospital_id"] == "H-READY"
    assert evaluated[0]["feasible"] is True
    stale = [c for c in evaluated if c["hospital_id"] == "H-STALE"][0]
    assert stale["feasible"] is False
    assert "READINESS_EXPIRED" in stale["blockers"]


def test_langgraph_workflow_pauses_for_human_approval_with_citations():
    svc = CoordinatorWorkflowService(
        db=None,
        rag_store=FakeRagStore(),
        telemetry_http_url="http://127.0.0.1:19999",  # Force graceful fallback
        max_retries=1,
        readiness_loader=_sample_hospitals,
    )
    result = svc.run_emergency_workflow({
        "event_id": str(uuid.uuid4()),
        "case_id": "CASE-TEST-01",
        "incident_type": "telemetry.breach",
        "current_hospital_id": "H-CURR",
        "product_type": "HEART",
        "ambulance_lat": 28.6139,
        "ambulance_lon": 77.2090,
        "remaining_window_minutes": 180.0,
        "temperature_c": 12.1,
    })
    assert result["status"] == "AWAITING_HUMAN_APPROVAL"
    packet = result["packet"]
    assert packet["recommended_backup_hospital"]["hospital_id"] == "H-READY"
    assert len(packet["applicable_sop_references"]) == 1
    assert packet["applicable_sop_references"][0]["doc_code"] == "DEMO-SOP-TEMP-EXCURSION"
    assert "validate_event" in result["steps_completed"]
    assert "request_approval" in result["steps_completed"]
