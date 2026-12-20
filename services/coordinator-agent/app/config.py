import os
from dataclasses import dataclass


@dataclass(frozen=True)
class Settings:
    env: str = os.getenv("PRANAGRID_ENV", "development")
    port: int = int(os.getenv("COORDINATOR_SERVICE_PORT", "8083"))

    # PostgreSQL (pgvector) — default to 127.0.0.1 to avoid Windows IPv6 localhost connect_timeout stalls
    postgres_host: str = os.getenv("POSTGRES_HOST", "127.0.0.1")
    postgres_port: int = int(os.getenv("POSTGRES_PORT", "5433"))
    db_name: str = os.getenv("COORDINATOR_DB_NAME", "pranagrid_coordinator")
    db_user: str = os.getenv("COORDINATOR_DB_USER", "coordinator_user")
    db_password: str = os.getenv("COORDINATOR_DB_PASSWORD", "")
    migrations_path: str = os.getenv("COORDINATOR_MIGRATIONS_PATH", "migrations/001_init_pgvector.sql")

    # External service URLs (optional in standalone mode)
    telemetry_http_url: str = os.getenv("TELEMETRY_HTTP_URL", "http://127.0.0.1:8082")

    # Redpanda (optional background worker)
    kafka_enabled: bool = os.getenv("COORDINATOR_KAFKA_ENABLED", "false").lower() == "true"
    kafka_brokers: str = os.getenv("KAFKA_BROKERS", "localhost:19092")
    kafka_group_id: str = os.getenv("COORDINATOR_KAFKA_GROUP", "coordinator-agent-v1")

    # Cloud LLM (optional; deterministic template fallback when unset)
    llm_provider: str = os.getenv("LLM_PROVIDER", "gemini")
    gemini_api_key: str = os.getenv("GEMINI_API_KEY", "")
    groq_api_key: str = os.getenv("GROQ_API_KEY", "")

    # OCR (Tesseract binary path for Windows hosts)
    tesseract_cmd: str = os.getenv("TESSERACT_CMD", r"C:\Program Files\Tesseract-OCR\tesseract.exe")

    # Safety & reliability
    seed_demo_data: bool = os.getenv("COORDINATOR_SEED_DEMO_DATA", "true").lower() == "true"
    readiness_max_age_minutes: int = int(os.getenv("READINESS_MAX_AGE_MINUTES", "30"))
    max_retries: int = int(os.getenv("COORDINATOR_MAX_RETRIES", "2"))

    @property
    def postgres_dsn(self) -> str:
        host = "127.0.0.1" if self.postgres_host.lower() == "localhost" else self.postgres_host
        return (
            f"host={host} port={self.postgres_port} "
            f"dbname={self.db_name} user={self.db_user} password={self.db_password} "
            f"connect_timeout=10"
        )


def load_settings() -> Settings:
    return Settings()
