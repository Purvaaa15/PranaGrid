import uuid
from datetime import datetime, timezone
from typing import Any, Callable, Dict, List, Optional

import httpx
from langgraph.graph import END, StateGraph
from psycopg.types.json import Jsonb

from agents.readiness import evaluate_backup_hospitals, list_readiness
from agents.state import CoordinatorState
from app.db import Database
from app.llm import generate_rationale
from rag.store import RagStore


class CoordinatorWorkflowService:
    """
    Explicit LangGraph state-machine emergency coordinator with:
      - Idempotent execution by event_id
      - Per-step PostgreSQL checkpointing
      - Citation-aware pgvector SOP retrieval
      - Mandatory AWAITING_HUMAN_APPROVAL gate before any reroute execution
      - Outbox event persistence for Phase 5 Redpanda publishing
    """

    def __init__(
        self,
        db: Database,
        rag_store: RagStore,
        telemetry_http_url: str = "http://127.0.0.1:8082",
        gemini_api_key: str = "",
        max_retries: int = 2,
        readiness_loader: Optional[Callable[[], List[Dict[str, Any]]]] = None,
    ):
        self.db = db
        self.rag_store = rag_store
        self.telemetry_http_url = telemetry_http_url.rstrip("/")
        self.gemini_api_key = gemini_api_key
        self.max_retries = max_retries
        self.readiness_loader = readiness_loader
        self.graph = self._build_graph()

    def _build_graph(self):
        g = StateGraph(CoordinatorState)
        g.add_node("validate_event", self._validate_event)
        g.add_node("fetch_telemetry", self._fetch_telemetry)
        g.add_node("query_hospitals", self._query_hospitals)
        g.add_node("evaluate_readiness_and_eta", self._evaluate_readiness_and_eta)
        g.add_node("retrieve_sops", self._retrieve_sops)
        g.add_node("recommend_backup", self._recommend_backup)
        g.add_node("build_packet", self._build_packet)
        g.add_node("request_approval", self._request_approval)

        g.set_entry_point("validate_event")
        g.add_edge("validate_event", "fetch_telemetry")
        g.add_edge("fetch_telemetry", "query_hospitals")
        g.add_edge("query_hospitals", "evaluate_readiness_and_eta")
        g.add_edge("evaluate_readiness_and_eta", "retrieve_sops")
        g.add_edge("retrieve_sops", "recommend_backup")
        g.add_edge("recommend_backup", "build_packet")
        g.add_edge("build_packet", "request_approval")
        g.add_edge("request_approval", END)
        return g.compile()

    def _record_step(self, state: CoordinatorState, step_name: str) -> None:
        steps = list(state.get("steps_completed") or [])
        steps.append(step_name)
        state["steps_completed"] = steps
        if self.db is not None and state.get("workflow_id"):
            with self.db.connect() as conn:
                conn.execute(
                    """
                    INSERT INTO workflow_checkpoints (id, workflow_id, step_name, step_order, state_snapshot, created_at)
                    VALUES (%s,%s,%s,%s,%s,%s)
                    """,
                    (
                        str(uuid.uuid4()),
                        state["workflow_id"],
                        step_name,
                        len(steps),
                        Jsonb({"step": step_name, "status": state.get("status", "RUNNING"), "case_id": state.get("case_id")}),
                        datetime.now(timezone.utc),
                    ),
                )
                conn.commit()

    def _validate_event(self, state: CoordinatorState) -> CoordinatorState:
        errors = list(state.get("errors") or [])
        if not state.get("case_id") or not state.get("incident_type"):
            errors.append("Missing required case_id or incident_type")
        state["errors"] = errors
        state["status"] = "RUNNING"
        self._record_step(state, "validate_event")
        return state

    def _fetch_telemetry(self, state: CoordinatorState) -> CoordinatorState:
        snapshot: Dict[str, Any] = {
            "source": "event_payload",
            "temperature_c": state.get("temperature_c"),
            "remaining_window_minutes": state.get("remaining_window_minutes"),
            "breach_details": state.get("breach_details"),
        }
        # Best-effort bounded fetch from telemetry-service HTTP status API (optional in standalone mode)
        for _ in range(max(1, self.max_retries)):
            try:
                resp = httpx.get(f"{self.telemetry_http_url}/api/v1/cases/{state['case_id']}/status", timeout=2.0)
                if resp.status_code == 200:
                    data = resp.json()
                    snapshot["source"] = "telemetry-service-live"
                    snapshot["live"] = data
                    viab = data.get("viability") or {}
                    if viab.get("estimated_remaining_window_minutes") is not None:
                        state["remaining_window_minutes"] = float(viab["estimated_remaining_window_minutes"])
                    latest = data.get("latest") or {}
                    if latest.get("latitude") is not None:
                        state["ambulance_lat"] = float(latest["latitude"])
                        state["ambulance_lon"] = float(latest["longitude"])
                    if latest.get("temperature_c") is not None:
                        state["temperature_c"] = float(latest["temperature_c"])
                break
            except Exception:
                continue
        state["telemetry_snapshot"] = snapshot
        self._record_step(state, "fetch_telemetry")
        return state

    def _query_hospitals(self, state: CoordinatorState) -> CoordinatorState:
        if self.readiness_loader is not None:
            state["hospitals"] = self.readiness_loader()
        elif self.db is not None:
            state["hospitals"] = list_readiness(self.db)
        else:
            state["hospitals"] = []
        self._record_step(state, "query_hospitals")
        return state

    def _evaluate_readiness_and_eta(self, state: CoordinatorState) -> CoordinatorState:
        now = datetime.now(timezone.utc)
        evaluated = evaluate_backup_hospitals(
            hospitals=state.get("hospitals") or [],
            current_hospital_id=state.get("current_hospital_id"),
            amb_lat=float(state.get("ambulance_lat", 28.6139)),
            amb_lon=float(state.get("ambulance_lon", 77.2090)),
            remaining_window_minutes=state.get("remaining_window_minutes"),
            now=now,
        )
        state["evaluated_candidates"] = evaluated
        self._record_step(state, "evaluate_readiness_and_eta")
        return state

    def _retrieve_sops(self, state: CoordinatorState) -> CoordinatorState:
        query = f"{state.get('incident_type', '')} {state.get('product_type', '')} backup hospital diversion approval cold chain"
        citations = self.rag_store.search(query=query, organ_scope=state.get("product_type"), top_k=3) if self.rag_store else []
        state["sop_citations"] = citations
        self._record_step(state, "retrieve_sops")
        return state

    def _recommend_backup(self, state: CoordinatorState) -> CoordinatorState:
        feasible = [c for c in (state.get("evaluated_candidates") or []) if c.get("feasible")]
        recommended = feasible[0] if feasible else None
        rationale, source = generate_rationale(
            incident_type=state.get("incident_type", "UNKNOWN"),
            product_type=state.get("product_type", "UNKNOWN"),
            recommended=recommended,
            citations=state.get("sop_citations") or [],
            gemini_api_key=self.gemini_api_key,
        )
        state["recommended_hospital"] = recommended
        state["recommendation_rationale"] = rationale
        state["rationale_source"] = source
        self._record_step(state, "recommend_backup")
        return state

    def _build_packet(self, state: CoordinatorState) -> CoordinatorState:
        now = datetime.now(timezone.utc).isoformat()
        packet = {
            "workflow_id": state.get("workflow_id"),
            "case_id": state.get("case_id"),
            "incident_type": state.get("incident_type"),
            "current_hospital_id": state.get("current_hospital_id"),
            "recommended_backup_hospital": state.get("recommended_hospital"),
            "candidate_backup_hospitals": state.get("evaluated_candidates") or [],
            "condition_monitoring_status": state.get("telemetry_snapshot") or {},
            "applicable_sop_references": state.get("sop_citations") or [],
            "recommendation_rationale": state.get("recommendation_rationale"),
            "rationale_source": state.get("rationale_source"),
            "outstanding_approvals": ["AUTHORIZED_TRANSPLANT_SURGEON_OR_NODAL_OFFICER"],
            "ai_advisory_disclaimer": (
                "AI-assisted recommendation only; NOT a verified medical/legal decision. "
                "Explicit human authorization is required before any reroute is executed."
            ),
            "generated_at": now,
        }
        state["coordination_packet"] = packet
        self._record_step(state, "build_packet")
        return state

    def _request_approval(self, state: CoordinatorState) -> CoordinatorState:
        # Critical medical safety invariant: NEVER auto-approve or auto-dispatch reroutes.
        state["status"] = "AWAITING_HUMAN_APPROVAL"
        self._record_step(state, "request_approval")
        return state

    def run_emergency_workflow(self, event: Dict[str, Any]) -> Dict[str, Any]:
        event_id = str(event["event_id"])
        # Validate UUID format
        uuid.UUID(event_id)

        # Idempotent replay guard
        if self.db is not None:
            with self.db.connect() as conn:
                existing = conn.execute(
                    "SELECT workflow_id, status, packet_json FROM coordinator_workflows WHERE event_id = %s",
                    (event_id,),
                ).fetchone()
                if existing:
                    return {
                        "workflow_id": str(existing[0]),
                        "status": existing[1],
                        "idempotent_replay": True,
                        "packet": existing[2],
                    }

        wf_id = str(uuid.uuid4())
        corr_id = event.get("correlation_id") or str(uuid.uuid4())
        now = datetime.now(timezone.utc)

        # Insert placeholder row first so FK constraints on workflow_checkpoints succeed
        if self.db is not None:
            with self.db.connect() as conn:
                conn.execute(
                    """
                    INSERT INTO coordinator_workflows (
                        workflow_id, event_id, case_id, incident_type, correlation_id,
                        status, current_hospital_id, packet_json, state_json, created_at, updated_at
                    ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
                    """,
                    (
                        wf_id, event_id, event["case_id"], event["incident_type"], corr_id,
                        "RUNNING", event.get("current_hospital_id"), Jsonb({}), Jsonb({}), now, now,
                    ),
                )
                conn.commit()

        initial_state: CoordinatorState = {
            "workflow_id": wf_id,
            "event_id": event_id,
            "case_id": event["case_id"],
            "incident_type": event["incident_type"],
            "correlation_id": corr_id,
            "current_hospital_id": event.get("current_hospital_id"),
            "product_type": str(event.get("product_type", "HEART")).upper(),
            "ambulance_lat": float(event.get("ambulance_lat", 28.6139)),
            "ambulance_lon": float(event.get("ambulance_lon", 77.2090)),
            "remaining_window_minutes": event.get("remaining_window_minutes"),
            "temperature_c": event.get("temperature_c"),
            "breach_details": event.get("breach_details"),
            "steps_completed": [],
            "errors": [],
        }

        final_state = self.graph.invoke(initial_state)
        packet = final_state["coordination_packet"]
        rec_hosp_id = (final_state.get("recommended_hospital") or {}).get("hospital_id")

        if self.db is not None:
            with self.db.connect() as conn:
                conn.execute(
                    """
                    UPDATE coordinator_workflows
                    SET status = %s,
                        recommended_hospital_id = %s,
                        packet_json = %s,
                        state_json = %s,
                        updated_at = %s
                    WHERE workflow_id = %s
                    """,
                    (
                        final_state["status"], rec_hosp_id, Jsonb(packet),
                        Jsonb({"steps_completed": final_state.get("steps_completed", []), "errors": final_state.get("errors", [])}),
                        datetime.now(timezone.utc), wf_id,
                    ),
                )
                conn.execute(
                    "INSERT INTO processed_events (event_id, processed_at) VALUES (%s,%s) ON CONFLICT (event_id) DO NOTHING",
                    (event_id, datetime.now(timezone.utc)),
                )
                # Persist standard event envelopes to outbox (published to Redpanda when broker worker active)
                self._enqueue_event(conn, "compliance.verified", event["case_id"], corr_id, event_id, {
                    "workflow_id": wf_id, "citations_count": len(final_state.get("sop_citations") or []),
                })
                self._enqueue_event(conn, "hospital.readiness_requested", event["case_id"], corr_id, event_id, {
                    "workflow_id": wf_id, "candidate_count": len(final_state.get("evaluated_candidates") or []),
                })
                self._enqueue_event(conn, "reroute.proposed", event["case_id"], corr_id, event_id, {
                    "workflow_id": wf_id, "recommended_hospital_id": rec_hosp_id, "status": "AWAITING_HUMAN_APPROVAL",
                })
                conn.commit()

        return {
            "workflow_id": wf_id,
            "status": final_state["status"],
            "idempotent_replay": False,
            "steps_completed": final_state.get("steps_completed", []),
            "packet": packet,
        }

    def decide_workflow(self, workflow_id: str, approved: bool, actor: str, role: str, rationale: str) -> Dict[str, Any]:
        if role.upper() not in ("TRANSPLANT_SURGEON", "SUPER_ADMIN"):
            raise PermissionError("Only TRANSPLANT_SURGEON or SUPER_ADMIN can approve/reject emergency reroutes")

        now = datetime.now(timezone.utc)
        new_status = "APPROVED" if approved else "REJECTED"

        with self.db.connect() as conn:
            row = conn.execute(
                "SELECT case_id, correlation_id, event_id, status, recommended_hospital_id FROM coordinator_workflows WHERE workflow_id = %s",
                (workflow_id,),
            ).fetchone()
            if not row:
                raise LookupError(f"Workflow not found: {workflow_id}")
            if row[3] != "AWAITING_HUMAN_APPROVAL":
                raise ValueError(f"Workflow is not AWAITING_HUMAN_APPROVAL (current: {row[3]})")

            conn.execute(
                """
                UPDATE coordinator_workflows
                SET status = %s, approval_actor = %s, approval_rationale = %s, decided_at = %s, updated_at = %s
                WHERE workflow_id = %s
                """,
                (new_status, f"{actor} ({role})", rationale, now, now, workflow_id),
            )
            conn.execute(
                """
                INSERT INTO workflow_checkpoints (id, workflow_id, step_name, step_order, state_snapshot, created_at)
                VALUES (%s,%s,%s,%s,%s,%s)
                """,
                (str(uuid.uuid4()), workflow_id, f"human_decision_{new_status.lower()}", 99,
                 Jsonb({"actor": actor, "role": role, "rationale": rationale, "status": new_status}), now),
            )
            event_topic = "reroute.approved" if approved else "reroute.rejected"
            self._enqueue_event(conn, event_topic, row[0], row[1], str(row[2]), {
                "workflow_id": workflow_id, "recommended_hospital_id": row[4],
                "approved": approved, "decided_by": actor, "role": role, "rationale": rationale,
            })
            self._enqueue_event(conn, "emergency.workflow_completed", row[0], row[1], str(row[2]), {
                "workflow_id": workflow_id, "final_status": new_status,
            })
            conn.commit()

        return {"workflow_id": workflow_id, "status": new_status, "decided_by": actor, "decided_at": now.isoformat()}

    def _enqueue_event(self, conn, topic: str, case_id: str, corr_id: str, causation_id: str, payload: Dict[str, Any]) -> None:
        evt_id = str(uuid.uuid4())
        now = datetime.now(timezone.utc).isoformat()
        env = {
            "event_id": evt_id,
            "event_type": topic,
            "event_version": 1,
            "occurred_at": now,
            "producer": "coordinator-agent",
            "correlation_id": corr_id,
            "case_id": case_id,
            "causation_id": causation_id,
            "payload": payload,
        }
        conn.execute(
            "INSERT INTO coordinator_events_outbox (id, topic, partition_key, envelope_json, published, created_at) VALUES (%s,%s,%s,%s,FALSE,%s)",
            (evt_id, topic, case_id, Jsonb(env), datetime.now(timezone.utc)),
        )
