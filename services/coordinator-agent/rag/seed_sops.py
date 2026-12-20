from rag.store import RagStore

# Strictly labeled synthetic demo SOPs for standalone local testing.
# NEVER treat these placeholders as official NOTTO/ROTTO regulations.
DEMO_SOPS = [
    {
        "doc_code": "DEMO-SOP-TEMP-EXCURSION",
        "version": 1,
        "source_title": "SYNTHETIC DEMO SOP: Cold-Chain Temperature Excursion Escalation",
        "issuing_authority": "PranaGrid Dev Sandbox (NON-OFFICIAL)",
        "authority_status": "SYNTHETIC_DEMO_SOP",
        "organ_scope": "ALL",
        "content": (
            "SYNTHETIC DEMO PROCEDURE ONLY — replace with official authorized NOTTO/ROTTO/state SOPs. "
            "When a cold-chain temperature excursion breach or sensor offline event is reported during organ "
            "or blood transport, coordinators must immediately notify the receiving transplant team and "
            "verify secondary storage packaging integrity. No autonomous rerouting may be executed without "
            "explicit authorization from the designated transplant surgeon or authorized nodal officer. "
            "Backup hospital evaluation must verify fresh ICU availability, operating-room readiness, "
            "surgeon confirmation, and transport ETA against the approved operational deadline."
        ),
    },
    {
        "doc_code": "DEMO-SOP-ICU-DIVERSION",
        "version": 1,
        "source_title": "SYNTHETIC DEMO SOP: Destination Hospital ICU Unavailability & Diversion",
        "issuing_authority": "PranaGrid Dev Sandbox (NON-OFFICIAL)",
        "authority_status": "SYNTHETIC_DEMO_SOP",
        "organ_scope": "ALL",
        "content": (
            "SYNTHETIC DEMO PROCEDURE ONLY — replace with official authorized NOTTO/ROTTO/state SOPs. "
            "If the destination hospital reports ICU beds unavailable, operating room blocked, or surgical "
            "team unavailable, the coordination packet must identify ranked backup transplant-capable "
            "hospitals with non-expired readiness confirmations. Any proposed hospital diversion must record "
            "timestamped readiness sources, updated ETA, supporting guideline references, and require "
            "documented human approval prior to dispatching a route change."
        ),
    },
    {
        "doc_code": "DEMO-SOP-HEART-LOGISTICS",
        "version": 1,
        "source_title": "SYNTHETIC DEMO SOP: Cardiac Transport Time-Sensitivity Coordination",
        "issuing_authority": "PranaGrid Dev Sandbox (NON-OFFICIAL)",
        "authority_status": "SYNTHETIC_DEMO_SOP",
        "organ_scope": "HEART",
        "content": (
            "SYNTHETIC DEMO PROCEDURE ONLY — replace with official authorized cardiac transplant protocols. "
            "Heart transports are highly time-sensitive. Escalate immediately if estimated remaining "
            "operational window approaches transport ETA or if a temperature excursion occurs. Preserve full "
            "chain-of-custody logs, handover timestamps, and surgeon authorization records."
        ),
    },
]


def seed_demo_sops(store: RagStore) -> int:
    count = 0
    for doc in DEMO_SOPS:
        res = store.ingest_document(**doc)
        if res.get("status") == "INGESTED":
            count += 1
    return count
