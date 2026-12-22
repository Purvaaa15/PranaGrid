import logging
from contextlib import asynccontextmanager
from typing import List, Optional

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import PlainTextResponse

from agents.readiness import list_readiness, seed_demo_hospitals, upsert_readiness
from agents.workflow import CoordinatorWorkflowService
from app.broker import RedpandaWorker
from app.config import load_settings
from app.db import Database
from app.models import (
    ApprovalDecisionRequest,
    EmergencyEventRequest,
    GuidelineIngestRequest,
    HospitalReadinessInput,
    RagQueryRequest,
)
from ocr.verifier import process_and_log_document
from rag.embeddings import HashEmbeddingProvider
from rag.pdf_extractor import extract_pdf_text
from rag.seed_sops import seed_demo_sops
from rag.store import RagStore

logging.basicConfig(
    level=logging.INFO,
    format='{"ts":"%(asctime)s","level":"%(levelname)s","logger":"%(name)s","msg":"%(message)s"}',
)
logger = logging.getLogger("coordinator.main")

settings = load_settings()
db = Database(settings.postgres_dsn, settings.migrations_path)
embedder = HashEmbeddingProvider()
rag_store = RagStore(db, embedder)
workflow_service = CoordinatorWorkflowService(
    db=db,
    rag_store=rag_store,
    telemetry_http_url=settings.telemetry_http_url,
    gemini_api_key=settings.gemini_api_key,
    max_retries=settings.max_retries,
)
redpanda_worker: Optional[RedpandaWorker] = None


@asynccontextmanager
async def lifespan(_app: FastAPI):
    global redpanda_worker
    if settings.db_password:
        db.run_migrations()
        if settings.seed_demo_data:
            seeded_sops = seed_demo_sops(rag_store)
            seeded_hosps = seed_demo_hospitals(db) if not list_readiness(db) else 0
            logger.info("Coordinator startup ready (seeded_sops=%d, seeded_hospitals=%d)", seeded_sops, seeded_hosps)
    else:
        logger.warning("COORDINATOR_DB_PASSWORD not set; skipping automatic DB migrations")

    if settings.kafka_enabled:
        redpanda_worker = RedpandaWorker(settings.kafka_brokers, settings.kafka_group_id, db, workflow_service)
        redpanda_worker.start()

    yield

    if redpanda_worker is not None:
        redpanda_worker.stop()


app = FastAPI(
    title="PranaGrid Coordinator Agent Service",
    version="1.0.0",
    description=(
        "AI-assisted emergency coordination service using LangGraph, citation-aware pgvector RAG, "
        "and OCR-assisted document extraction. Critical actions always require human approval."
    ),
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://127.0.0.1:5173", "http://localhost:5173"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/healthz")
def healthz():
    return {"status": "ok", "service": "coordinator-agent"}


@app.get("/readyz")
def readyz():
    if not db.ping():
        raise HTTPException(status_code=503, detail="Database unavailable")
    return {"status": "ready", "service": "coordinator-agent"}


@app.get("/metrics", response_class=PlainTextResponse)
def metrics():
    wf_count = 0
    doc_count = 0
    if db.ping():
        with db.connect() as conn:
            wf_count = conn.execute("SELECT count(*) FROM coordinator_workflows").fetchone()[0]
            doc_count = conn.execute("SELECT count(*) FROM guideline_documents").fetchone()[0]
    return (
        "# TYPE pranagrid_coordinator_workflows_total gauge\n"
        f"pranagrid_coordinator_workflows_total {wf_count}\n"
        "# TYPE pranagrid_coordinator_guidelines_total gauge\n"
        f"pranagrid_coordinator_guidelines_total {doc_count}\n"
    )


# --- Hospital Readiness ---
@app.put("/api/v1/hospitals/readiness")
def put_readiness(req: HospitalReadinessInput):
    return upsert_readiness(db, req.model_dump())


@app.get("/api/v1/hospitals/readiness")
def get_readiness():
    rows = list_readiness(db)
    for r in rows:
        r["confirmed_at"] = r["confirmed_at"].isoformat()
        r["expires_at"] = r["expires_at"].isoformat()
    return {"items": rows}


# --- RAG Compliance Engine ---
@app.post("/api/v1/rag/guidelines", status_code=201)
def ingest_guideline(req: GuidelineIngestRequest):
    try:
        return rag_store.ingest_document(
            doc_code=req.doc_code,
            version=req.version,
            source_title=req.source_title,
            issuing_authority=req.issuing_authority,
            authority_status=req.authority_status,
            organ_scope=req.organ_scope,
            content=req.content,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))


@app.post("/api/v1/rag/guidelines/pdf", status_code=201)
async def ingest_guideline_pdf(
    doc_code: str = Form(...),
    version: int = Form(...),
    source_title: str = Form(...),
    issuing_authority: str = Form(...),
    authority_status: str = Form("OFFICIAL_UPLOAD"),
    organ_scope: str = Form("ALL"),
    file: UploadFile = File(...),
):
    if not (file.filename or "").lower().endswith(".pdf"):
        raise HTTPException(status_code=400, detail="Only PDF files are accepted")
    data = await file.read()
    text = extract_pdf_text(data)
    if not text.strip():
        raise HTTPException(status_code=400, detail="No extractable text found in PDF")
    return rag_store.ingest_document(
        doc_code=doc_code, version=version, source_title=source_title,
        issuing_authority=issuing_authority, authority_status=authority_status,
        organ_scope=organ_scope, content=text, filename=file.filename,
    )


@app.get("/api/v1/rag/guidelines")
def list_guidelines():
    return {"items": rag_store.list_documents()}


@app.post("/api/v1/rag/query")
def query_guidelines(req: RagQueryRequest):
    matches = rag_store.search(req.query, organ_scope=req.organ_scope, top_k=req.top_k)
    return {
        "query": req.query,
        "embedding_backend": "local-hash-384 (dev)",
        "citations": matches,
    }


# --- OCR Document Verification ---
@app.post("/api/v1/ocr/verify", status_code=201)
async def verify_document(
    document_type: str = Form("LAB_REPORT"),
    case_id: Optional[str] = Form(None),
    uploaded_by: str = Form("coordinator-dev"),
    file: UploadFile = File(...),
):
    data = await file.read()
    if not data or len(data) > 10 * 1024 * 1024:
        raise HTTPException(status_code=400, detail="File must be non-empty and <= 10 MB")
    try:
        return process_and_log_document(
            db=db,
            filename=file.filename or "upload.png",
            data=data,
            document_type=document_type,
            case_id=case_id,
            uploaded_by=uploaded_by,
            tesseract_cmd=settings.tesseract_cmd,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))


# --- LangGraph Emergency Workflows & Human Approval ---
@app.post("/api/v1/workflows/emergency", status_code=201)
def trigger_emergency(req: EmergencyEventRequest):
    try:
        return workflow_service.run_emergency_workflow(req.model_dump())
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc))


@app.get("/api/v1/workflows")
def list_workflows(status: Optional[str] = None, limit: int = 20):
    sql = """
        SELECT workflow_id, event_id, case_id, incident_type, status,
               current_hospital_id, recommended_hospital_id, approval_actor, created_at, decided_at
        FROM coordinator_workflows
    """
    params: List = []
    if status:
        sql += " WHERE status = %s"
        params.append(status.upper())
    sql += " ORDER BY created_at DESC LIMIT %s"
    params.append(min(limit, 100))

    with db.connect() as conn:
        rows = conn.execute(sql, params).fetchall()
    return {
        "items": [
            {
                "workflow_id": str(r[0]), "event_id": str(r[1]), "case_id": r[2],
                "incident_type": r[3], "status": r[4], "current_hospital_id": r[5],
                "recommended_hospital_id": r[6], "approval_actor": r[7],
                "created_at": r[8].isoformat(),
                "decided_at": r[9].isoformat() if r[9] else None,
            }
            for r in rows
        ]
    }


@app.get("/api/v1/workflows/{workflow_id}")
def get_workflow(workflow_id: str):
    with db.connect() as conn:
        row = conn.execute(
            """
            SELECT workflow_id, event_id, case_id, incident_type, status, packet_json,
                   state_json, approval_actor, approval_rationale, created_at, decided_at
            FROM coordinator_workflows WHERE workflow_id = %s
            """,
            (workflow_id,),
        ).fetchone()
        if not row:
            raise HTTPException(status_code=404, detail="Workflow not found")
        cps = conn.execute(
            "SELECT step_order, step_name, created_at FROM workflow_checkpoints WHERE workflow_id = %s ORDER BY step_order ASC",
            (workflow_id,),
        ).fetchall()
    return {
        "workflow_id": str(row[0]), "event_id": str(row[1]), "case_id": row[2],
        "incident_type": row[3], "status": row[4], "packet": row[5],
        "state": row[6], "approval_actor": row[7], "approval_rationale": row[8],
        "created_at": row[9].isoformat(), "decided_at": row[10].isoformat() if row[10] else None,
        "checkpoints": [{"step_order": c[0], "step_name": c[1], "created_at": c[2].isoformat()} for c in cps],
    }


@app.post("/api/v1/workflows/{workflow_id}/approve")
def approve_workflow(workflow_id: str, req: ApprovalDecisionRequest):
    try:
        return workflow_service.decide_workflow(workflow_id, True, req.actor, req.role, req.rationale)
    except PermissionError as exc:
        raise HTTPException(status_code=403, detail=str(exc))
    except LookupError as exc:
        raise HTTPException(status_code=404, detail=str(exc))
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc))


@app.post("/api/v1/workflows/{workflow_id}/reject")
def reject_workflow(workflow_id: str, req: ApprovalDecisionRequest):
    try:
        return workflow_service.decide_workflow(workflow_id, False, req.actor, req.role, req.rationale)
    except PermissionError as exc:
        raise HTTPException(status_code=403, detail=str(exc))
    except LookupError as exc:
        raise HTTPException(status_code=404, detail=str(exc))
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc))
