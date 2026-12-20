from typing import Any, Dict, List, Optional, Tuple
import httpx


def generate_rationale(
    incident_type: str,
    product_type: str,
    recommended: Optional[Dict[str, Any]],
    citations: List[Dict[str, Any]],
    gemini_api_key: str = "",
) -> Tuple[str, str]:
    """
    Produces a structured explanation with explicit citation references.
    Uses Gemini REST API if GEMINI_API_KEY is configured; otherwise returns a
    deterministic structured rationale clearly labeled as template-generated.
    """
    cite_refs = ", ".join(f"{c['doc_code']}:v{c['version']}#chunk{c['chunk_index']}" for c in citations) or "NONE"

    if recommended is None:
        fallback = (
            f"No feasible backup hospital with fresh readiness confirmation was found for {incident_type} "
            f"({product_type}). Immediate manual escalation to nodal transplant authority is required. "
            f"Referenced SOPs: {cite_refs}."
        )
        return fallback, "DETERMINISTIC_TEMPLATE"

    base_text = (
        f"AI-assisted recommendation (REQUIRES HUMAN APPROVAL): Redirect {product_type} transport to "
        f"{recommended['hospital_name']} ({recommended['hospital_id']}), which holds a fresh readiness "
        f"confirmation ({recommended['icu_beds_available']} ICU beds, OR ready, surgeon & transplant team ready) "
        f"and an estimated ETA of {recommended['estimated_eta_minutes']} min "
        f"({recommended['distance_km']} km). Trigger: {incident_type}. Cited sources: {cite_refs}."
    )

    if not gemini_api_key:
        return base_text, "DETERMINISTIC_TEMPLATE"

    try:
        prompt = (
            "Write a concise 2-sentence emergency logistics coordination summary based strictly on the facts below. "
            "Do NOT invent any clinical or regulatory rules. Explicitly mention human approval is required and cite the SOP IDs.\n"
            f"Facts: {base_text}"
        )
        url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key={gemini_api_key}"
        resp = httpx.post(
            url,
            json={"contents": [{"parts": [{"text": prompt}]}]},
            timeout=8.0,
        )
        if resp.status_code == 200:
            data = resp.json()
            text = data["candidates"][0]["content"]["parts"][0]["text"].strip()
            if text:
                return text, "GEMINI_CLOUD_LLM"
    except Exception:
        pass
    return base_text, "DETERMINISTIC_TEMPLATE_FALLBACK"
