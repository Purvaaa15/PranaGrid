from datetime import datetime
from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field


class HospitalReadinessInput(BaseModel):
    hospital_id: str = Field(..., min_length=1, max_length=64)
    hospital_name: str = Field(..., min_length=1, max_length=200)
    city: str = Field(..., min_length=1, max_length=100)
    region_code: str = Field(..., min_length=1, max_length=32)
    latitude: float = Field(..., ge=-90, le=90)
    longitude: float = Field(..., ge=-180, le=180)
    icu_beds_available: int = Field(..., ge=0)
    or_available: bool
    surgeon_available: bool
    transplant_team_ready: bool
    blood_bank_ready: bool = True
    operational_status: str = Field(default="ACTIVE")
    confirmed_at: Optional[datetime] = None
    ttl_minutes: int = Field(default=30, ge=1, le=240)


class EmergencyEventRequest(BaseModel):
    event_id: str
    case_id: str
    incident_type: str = Field(..., examples=["telemetry.breach", "viability.warning", "hospital.icu_unavailable"])
    correlation_id: Optional[str] = None
    current_hospital_id: Optional[str] = None
    product_type: str = "HEART"
    ambulance_lat: float = Field(default=28.6139, ge=-90, le=90)
    ambulance_lon: float = Field(default=77.2090, ge=-180, le=180)
    remaining_window_minutes: Optional[float] = None
    temperature_c: Optional[float] = None
    breach_details: Optional[str] = None
    metadata: Dict[str, Any] = Field(default_factory=dict)


class GuidelineIngestRequest(BaseModel):
    doc_code: str = Field(..., min_length=2, max_length=64)
    version: int = Field(..., ge=1)
    source_title: str = Field(..., min_length=3, max_length=255)
    issuing_authority: str = Field(..., min_length=2, max_length=120)
    authority_status: str = Field(default="OFFICIAL_UPLOAD", examples=["OFFICIAL_UPLOAD", "SYNTHETIC_DEMO_SOP"])
    organ_scope: str = Field(default="ALL")
    content: str = Field(..., min_length=20)


class RagQueryRequest(BaseModel):
    query: str = Field(..., min_length=3)
    organ_scope: Optional[str] = None
    top_k: int = Field(default=3, ge=1, le=10)


class ApprovalDecisionRequest(BaseModel):
    actor: str = Field(..., min_length=2, max_length=120)
    role: str = Field(default="TRANSPLANT_SURGEON")
    rationale: str = Field(..., min_length=5, max_length=1000)


class RagCitation(BaseModel):
    document_id: str
    doc_code: str
    version: int
    source_title: str
    issuing_authority: str
    authority_status: str
    chunk_index: int
    similarity_score: float
    excerpt: str


class OcrVerificationResponse(BaseModel):
    document_id: str
    case_id: Optional[str]
    document_type: str
    filename: str
    content_hash: str
    verification_status: str
    ocr_engine: str
    extracted_fields: Dict[str, Any]
    anomalies: List[str]
    disclaimer: str
