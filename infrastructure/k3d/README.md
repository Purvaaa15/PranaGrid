# PranaGrid — Lightweight Kubernetes (`k3d`) Deployment Guide

Single-server, zero-agent `k3d` cluster configuration keeping total pod memory limits tight for local 8–16 GB laptops while connecting to the existing Phase 0 Docker infrastructure via `host.k3d.internal`.

## Prerequisites
`kubectl` is installed with Docker Desktop; install `k3d` first:
```powershell
winget install -e --id k3d.k3d
```

## Deploy Step by Step
```powershell
# 1. Create cluster
k3d cluster create --config infrastructure/k3d/cluster-config.yaml

# 2. Build local images
docker build -t pranagrid/allocation-service:local services/allocation-service
docker build -t pranagrid/telemetry-service:local services/telemetry-service
docker build -t pranagrid/coordinator-agent:local services/coordinator-agent
docker build -t pranagrid/realtime-hub:local services/realtime-hub
docker build -t pranagrid/frontend:local frontend

# 3. Import images directly into k3d (no registry needed)
k3d image import `
  pranagrid/allocation-service:local `
  pranagrid/telemetry-service:local `
  pranagrid/coordinator-agent:local `
  pranagrid/realtime-hub:local `
  pranagrid/frontend:local -c pranagrid

# 4. Apply namespace/config, create secrets from .env (never commit real secrets!), apply services
kubectl apply -f infrastructure/k3d/00-namespace-config.yaml
# Copy 01-secrets.example.yaml -> 01-secrets.yaml (replace values) then:
kubectl apply -f infrastructure/k3d/01-secrets.yaml
kubectl apply -f infrastructure/k3d/10-allocation-service.yaml
kubectl apply -f infrastructure/k3d/20-telemetry-service.yaml
kubectl apply -f infrastructure/k3d/30-coordinator-agent.yaml
kubectl apply -f infrastructure/k3d/40-realtime-hub.yaml
kubectl apply -f infrastructure/k3d/50-frontend.yaml

# 5. Check rollout & test pod restart recovery
kubectl -n pranagrid get pods
kubectl -n pranagrid rollout restart deployment/telemetry-service
```

## Tear Down
```powershell
k3d cluster delete pranagrid
```
