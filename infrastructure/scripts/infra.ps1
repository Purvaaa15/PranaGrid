# =============================================================================
# PranaGrid Infrastructure Management Script (Windows PowerShell)
# =============================================================================
# Equivalent of Makefile targets for machines without GNU make installed.
#
# Usage:
#   .\infrastructure\scripts\infra.ps1 <command>
# Commands: up | down | status | logs | stats | topics | verify | reset
# =============================================================================

param(
    [Parameter(Mandatory = $true, Position = 0)]
    [ValidateSet("up", "down", "status", "logs", "stats", "topics", "verify", "reset")]
    [string]$Command
)

$ErrorActionPreference = "Stop"

$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$ComposeFile = Join-Path $RepoRoot "infrastructure\docker\docker-compose.yml"
$EnvFile = Join-Path $RepoRoot ".env"

function Ensure-Docker {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        Write-Error "Docker CLI not found. Install Docker Desktop (WSL2 backend) and restart PowerShell before running infrastructure commands."
        exit 1
    }
}

function Ensure-EnvFile {
    if (-not (Test-Path $EnvFile)) {
        Write-Host "[infra] .env not found; creating from .env.example (review passwords/ports before production use)."
        Copy-Item (Join-Path $RepoRoot ".env.example") $EnvFile
    }
}

switch ($Command) {
    "up" {
        Ensure-Docker
        Ensure-EnvFile
        docker compose --env-file $EnvFile -f $ComposeFile up -d --wait
    }
    "down" {
        Ensure-Docker
        Ensure-EnvFile
        docker compose --env-file $EnvFile -f $ComposeFile down
    }
    "status" {
        Ensure-Docker
        Ensure-EnvFile
        docker compose --env-file $EnvFile -f $ComposeFile ps
    }
    "logs" {
        Ensure-Docker
        Ensure-EnvFile
        docker compose --env-file $EnvFile -f $ComposeFile logs -f --tail=100
    }
    "stats" {
        Ensure-Docker
        docker stats --no-stream pranagrid-redpanda pranagrid-postgres pranagrid-redis
    }
    "topics" {
        Ensure-Docker
        & (Join-Path $PSScriptRoot "create-topics.ps1")
    }
    "verify" {
        Ensure-Docker
        Ensure-EnvFile
        & (Join-Path $PSScriptRoot "verify-infra.ps1") -EnvFile $EnvFile
    }
    "reset" {
        Ensure-Docker
        Ensure-EnvFile
        Write-Warning "This will DELETE all persistent Docker volumes (Redpanda, PostgreSQL, Redis)."
        $confirm = Read-Host "Type 'DELETE' to confirm"
        if ($confirm -eq "DELETE") {
            docker compose --env-file $EnvFile -f $ComposeFile down -v
        } else {
            Write-Host "[infra] Aborted."
        }
    }
}
