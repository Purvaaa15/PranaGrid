import math
from datetime import datetime, timedelta, timezone
from typing import Any, Dict, List, Optional

from app.db import Database


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0088
    dlat = math.radians(lat2 - lat1)
    dlon = math.radians(lon2 - lon1)
    a = (
        math.sin(dlat / 2) ** 2
        + math.cos(math.radians(lat1)) * math.cos(math.radians(lat2)) * math.sin(dlon / 2) ** 2
    )
    return round(r * 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a)), 2)


def estimate_eta_minutes(distance_km: float, avg_speed_kmph: float = 50.0) -> float:
    if avg_speed_kmph <= 0:
        return 999.0
    return round((distance_km / avg_speed_kmph) * 60.0 + 4.0, 1)


def evaluate_backup_hospitals(
    hospitals: List[Dict[str, Any]],
    current_hospital_id: Optional[str],
    amb_lat: float,
    amb_lon: float,
    remaining_window_minutes: Optional[float],
    now: datetime,
) -> List[Dict[str, Any]]:
    """Evaluates freshness, ICU/OR/surgeon readiness, and ETA feasibility."""
    evaluated: List[Dict[str, Any]] = []
    for h in hospitals:
        if current_hospital_id and h["hospital_id"] == current_hospital_id:
            continue

        expires_at = h["expires_at"]
        if isinstance(expires_at, str):
            expires_at = datetime.fromisoformat(expires_at.replace("Z", "+00:00"))
        fresh = expires_at > now

        distance_km = haversine_km(amb_lat, amb_lon, float(h["latitude"]), float(h["longitude"]))
        eta_min = estimate_eta_minutes(distance_km)

        blockers: List[str] = []
        if str(h["operational_status"]).upper() != "ACTIVE":
            blockers.append(f"operational_status={h['operational_status']}")
        if not fresh:
            blockers.append("READINESS_EXPIRED")
        if int(h["icu_beds_available"]) <= 0:
            blockers.append("NO_ICU_BEDS")
        if not bool(h["or_available"]):
            blockers.append("OR_UNAVAILABLE")
        if not bool(h["surgeon_available"]):
            blockers.append("SURGEON_UNAVAILABLE")
        if not bool(h["transplant_team_ready"]):
            blockers.append("TRANSPLANT_TEAM_NOT_READY")
        if remaining_window_minutes is not None and eta_min > remaining_window_minutes:
            blockers.append(f"ETA_{eta_min}m_EXCEEDS_WINDOW_{remaining_window_minutes}m")

        feasible = len(blockers) == 0
        # Transparent ranking key: feasible first, then lowest ETA, then most ICU beds
        score = round(
            (1000.0 if feasible else 0.0) - eta_min * 2.0 + min(int(h["icu_beds_available"]), 10) * 5.0,
            2,
        )
        evaluated.append({
            "hospital_id": h["hospital_id"],
            "hospital_name": h["hospital_name"],
            "city": h["city"],
            "region_code": h["region_code"],
            "distance_km": distance_km,
            "estimated_eta_minutes": eta_min,
            "icu_beds_available": int(h["icu_beds_available"]),
            "or_available": bool(h["or_available"]),
            "surgeon_available": bool(h["surgeon_available"]),
            "transplant_team_ready": bool(h["transplant_team_ready"]),
            "blood_bank_ready": bool(h.get("blood_bank_ready", True)),
            "readiness_fresh": fresh,
            "confirmed_at": h["confirmed_at"].isoformat() if isinstance(h["confirmed_at"], datetime) else str(h["confirmed_at"]),
            "expires_at": expires_at.isoformat(),
            "feasible": feasible,
            "blockers": blockers,
            "ranking_score": score,
        })

    evaluated.sort(key=lambda x: (-x["ranking_score"], x["estimated_eta_minutes"], x["hospital_id"]))
    return evaluated


def upsert_readiness(db: Database, payload: Dict[str, Any]) -> Dict[str, Any]:
    now = datetime.now(timezone.utc)
    confirmed_at = payload.get("confirmed_at") or now
    if isinstance(confirmed_at, str):
        confirmed_at = datetime.fromisoformat(confirmed_at.replace("Z", "+00:00"))
    ttl_min = int(payload.get("ttl_minutes", 30))
    expires_at = confirmed_at + timedelta(minutes=ttl_min)

    with db.connect() as conn:
        conn.execute(
            """
            INSERT INTO hospital_readiness (
                hospital_id, hospital_name, city, region_code, latitude, longitude,
                icu_beds_available, or_available, surgeon_available, transplant_team_ready,
                blood_bank_ready, operational_status, confirmed_at, expires_at
            ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
            ON CONFLICT (hospital_id) DO UPDATE SET
                hospital_name = EXCLUDED.hospital_name,
                city = EXCLUDED.city,
                region_code = EXCLUDED.region_code,
                latitude = EXCLUDED.latitude,
                longitude = EXCLUDED.longitude,
                icu_beds_available = EXCLUDED.icu_beds_available,
                or_available = EXCLUDED.or_available,
                surgeon_available = EXCLUDED.surgeon_available,
                transplant_team_ready = EXCLUDED.transplant_team_ready,
                blood_bank_ready = EXCLUDED.blood_bank_ready,
                operational_status = EXCLUDED.operational_status,
                confirmed_at = EXCLUDED.confirmed_at,
                expires_at = EXCLUDED.expires_at
            """,
            (
                payload["hospital_id"], payload["hospital_name"], payload["city"], payload["region_code"].upper(),
                float(payload["latitude"]), float(payload["longitude"]),
                int(payload["icu_beds_available"]), bool(payload["or_available"]),
                bool(payload["surgeon_available"]), bool(payload["transplant_team_ready"]),
                bool(payload.get("blood_bank_ready", True)), str(payload.get("operational_status", "ACTIVE")).upper(),
                confirmed_at, expires_at,
            ),
        )
        conn.commit()
    return {
        "hospital_id": payload["hospital_id"],
        "confirmed_at": confirmed_at.isoformat(),
        "expires_at": expires_at.isoformat(),
        "status": "UPDATED",
    }


def list_readiness(db: Database) -> List[Dict[str, Any]]:
    with db.connect() as conn:
        rows = conn.execute(
            """
            SELECT hospital_id, hospital_name, city, region_code, latitude, longitude,
                   icu_beds_available, or_available, surgeon_available, transplant_team_ready,
                   blood_bank_ready, operational_status, confirmed_at, expires_at
            FROM hospital_readiness
            ORDER BY hospital_id ASC
            """
        ).fetchall()
    return [
        {
            "hospital_id": r[0], "hospital_name": r[1], "city": r[2], "region_code": r[3],
            "latitude": float(r[4]), "longitude": float(r[5]), "icu_beds_available": int(r[6]),
            "or_available": bool(r[7]), "surgeon_available": bool(r[8]),
            "transplant_team_ready": bool(r[9]), "blood_bank_ready": bool(r[10]),
            "operational_status": r[11], "confirmed_at": r[12], "expires_at": r[13],
        }
        for r in rows
    ]


def seed_demo_hospitals(db: Database) -> int:
    now = datetime.now(timezone.utc)
    demo_hospitals = [
        {
            "hospital_id": "HOSP-AIIMS-DEL", "hospital_name": "AIIMS New Delhi (Demo)",
            "city": "New Delhi", "region_code": "NORTH", "latitude": 28.5672, "longitude": 77.2100,
            "icu_beds_available": 0, "or_available": False, "surgeon_available": True,
            "transplant_team_ready": False, "blood_bank_ready": True, "operational_status": "ACTIVE",
            "confirmed_at": now, "ttl_minutes": 60,
        },
        {
            "hospital_id": "HOSP-MAX-SAKET", "hospital_name": "Max Super Speciality Saket (Demo)",
            "city": "New Delhi", "region_code": "NORTH", "latitude": 28.5274, "longitude": 77.2121,
            "icu_beds_available": 4, "or_available": True, "surgeon_available": True,
            "transplant_team_ready": True, "blood_bank_ready": True, "operational_status": "ACTIVE",
            "confirmed_at": now, "ttl_minutes": 60,
        },
        {
            "hospital_id": "HOSP-FORTIS-GGN", "hospital_name": "Fortis Memorial Gurugram (Demo)",
            "city": "Gurugram", "region_code": "NORTH", "latitude": 28.4595, "longitude": 77.0725,
            "icu_beds_available": 6, "or_available": True, "surgeon_available": True,
            "transplant_team_ready": True, "blood_bank_ready": True, "operational_status": "ACTIVE",
            "confirmed_at": now, "ttl_minutes": 60,
        },
        {
            "hospital_id": "HOSP-STALE-OLD", "hospital_name": "Expired Readiness Hospital (Demo)",
            "city": "Noida", "region_code": "NORTH", "latitude": 28.5355, "longitude": 77.3910,
            "icu_beds_available": 10, "or_available": True, "surgeon_available": True,
            "transplant_team_ready": True, "blood_bank_ready": True, "operational_status": "ACTIVE",
            "confirmed_at": now - timedelta(hours=3), "ttl_minutes": 30,
        },
    ]
    for h in demo_hospitals:
        upsert_readiness(db, h)
    return len(demo_hospitals)
