# PranaGrid — Autonomous Multi-Hospital Coordinator Agent (`coordinator-agent`)

Python + FastAPI + LangGraph + citation-aware **pgvector RAG** + **Tesseract OCR** emergency coordination service.

> **Medical & Regulatory Safety:** Seeded SOP documents are strictly labeled `SYNTHETIC_DEMO_SOP`. Replace with official authorized NOTTO/ROTTO/state PDFs before any pilot. OCR outputs are always flagged as **unverified extracted data**, and emergency reroute recommendations **always pause at `AWAITING_HUMAN_APPROVAL`**.

## Key Features
- **LangGraph state-machine workflow** (`agents/workflow.py`) with per-step PostgreSQL checkpointing, idempotency by `event_id`, bounded telemetry fetch, hospital readiness expiration checks, ETA feasibility, cited SOP retrieval, and mandatory human approval.
- **Citation-aware pgvector RAG** (`rag/`) using lightweight 384-dim deterministic hashed embeddings (zero PyTorch/GPU download; pluggable for cloud embeddings).
- **OCR document verification** (`ocr/`) using Tesseract (`C:\Program Files\Tesseract-OCR\tesseract.exe`) + `pypdf`, conflict/anomaly flagging, and `document_access_logs`.
- **Pluggable rationale generation** (`app/llm.py`) — uses Gemini cloud API when `GEMINI_API_KEY` is set; deterministic template fallback otherwise.
- **Optional Redpanda worker** (`app/broker.py`) — disabled by default for standalone dev (`COORDINATOR_KAFKA_ENABLED=false`).

## Setup & Test (Windows PowerShell)
```powershell
Set-Location D:\PranaGrid\services\coordinator-agent
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\pytest.exe -v
.\.venv\Scripts\python.exe scripts\smoke_test.py
```

## Run Locally
```powershell
Set-Location D:\PranaGrid\services\coordinator-agent
Get-Content D:\PranaGrid\.env | ForEach-Object {
    if ($_ -match '^([^#][^=]+)=(.*)$') { [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process') }
}
.\.venv\Scripts\uvicorn.exe app.main:app --host 127.0.0.1 --port 8083 --reload
```
Swagger UI: http://localhost:8083/docs | Health: http://localhost:8083/healthz | Metrics: http://localhost:8083/metrics
