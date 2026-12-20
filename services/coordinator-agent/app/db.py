from pathlib import Path
import psycopg
from pgvector.psycopg import register_vector


class Database:
    """Simple psycopg3 wrapper registering pgvector types per connection."""

    def __init__(self, dsn: str, migrations_path: str = "migrations/001_init_pgvector.sql"):
        self.dsn = dsn
        self.migrations_path = migrations_path

    def connect(self) -> psycopg.Connection:
        conn = psycopg.connect(self.dsn, autocommit=False)
        register_vector(conn)
        return conn

    def run_migrations(self) -> None:
        sql_path = Path(self.migrations_path)
        if not sql_path.exists():
            raise FileNotFoundError(f"Migration file not found: {sql_path}")
        sql_text = sql_path.read_text(encoding="utf-8")
        with psycopg.connect(self.dsn, autocommit=True) as conn:
            conn.execute(sql_text)

    def ping(self) -> bool:
        try:
            with psycopg.connect(self.dsn, autocommit=True) as conn:
                conn.execute("SELECT 1")
            return True
        except Exception:
            return False
