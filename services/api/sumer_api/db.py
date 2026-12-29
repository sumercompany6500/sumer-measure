"""Database connection & initialization layer for Sumer Measure API.

Executes the canonical offline SQLite schema (`database/sqlite_offline_schema.sql`)
for local/edge operation and supports switching to PostgreSQL+PostGIS in production.
"""

from __future__ import annotations

import os
import sqlite3
from contextlib import contextmanager
from pathlib import Path
from typing import Iterator

REPO_ROOT = Path(__file__).resolve().parents[3]
SQLITE_SCHEMA_PATH = REPO_ROOT / "database" / "sqlite_offline_schema.sql"
DEFAULT_DB_PATH = Path(os.environ.get("SUMER_DB_PATH", str(REPO_ROOT / "data" / "sumer_measure.db")))


def get_db_path() -> Path:
    env_val = os.environ.get("SUMER_DB_PATH")
    return Path(env_val) if env_val else DEFAULT_DB_PATH


def init_db(db_path: Path | None = None) -> Path:
    target = db_path or get_db_path()
    target.parent.mkdir(parents=True, exist_ok=True)
    schema_sql = SQLITE_SCHEMA_PATH.read_text(encoding="utf-8")
    conn = sqlite3.connect(str(target))
    try:
        conn.executescript(schema_sql)
        conn.commit()
    finally:
        conn.close()
    return target


@contextmanager
def db_connection(db_path: Path | None = None) -> Iterator[sqlite3.Connection]:
    target = db_path or get_db_path()
    if not target.exists():
        init_db(target)
    conn = sqlite3.connect(str(target), check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON;")
    try:
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()
