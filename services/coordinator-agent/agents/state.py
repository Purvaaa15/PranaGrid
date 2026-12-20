from typing import Any, Dict, List, Optional, TypedDict


class CoordinatorState(TypedDict, total=False):
    workflow_id: str
    event_id: str
    case_id: str
    incident_type: str
    correlation_id: str
    current_hospital_id: Optional[str]
    product_type: str
    ambulance_lat: float
    ambulance_lon: float
    remaining_window_minutes: Optional[float]
    temperature_c: Optional[float]
    breach_details: Optional[str]
    telemetry_snapshot: Dict[str, Any]
    hospitals: List[Dict[str, Any]]
    evaluated_candidates: List[Dict[str, Any]]
    sop_citations: List[Dict[str, Any]]
    recommended_hospital: Optional[Dict[str, Any]]
    recommendation_rationale: str
    rationale_source: str
    coordination_packet: Dict[str, Any]
    status: str
    steps_completed: List[str]
    errors: List[str]
