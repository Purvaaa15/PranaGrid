# PranaGrid — Unified Transplant Command & Paramedic PWA (`frontend`)

React + TypeScript + Redux Toolkit + Redux Saga + Tailwind CSS + Leaflet + Recharts operational dashboard with a mobile-first Paramedic PWA.

- Supports all **6 roles**: `SUPER_ADMIN`, `HOSPITAL_COORDINATOR`, `TRANSPLANT_SURGEON`, `AMBULANCE_PARAMEDIC`, `TRAFFIC_OPERATOR`, `COMPLIANCE_AUDITOR`.
- Defaults to clearly badged **`SIMULATED DEMO DATA`** mode until local services respond on `8081`/`8082`/`8083`/`8084` (click **Check Backends**).
- Service worker (`public/sw.js`) caches static shell assets only — never caches `/api/`, JWTs, or patient records.

## Run Locally (Windows PowerShell)
```powershell
Set-Location D:\PranaGrid\frontend
npm.cmd install
npm.cmd run dev
```
Open: http://127.0.0.1:5173

## Production Build
```powershell
Set-Location D:\PranaGrid\frontend
npm.cmd run build
```
