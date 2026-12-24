"""PocketMind local cognitive core. Python standard library only."""
from __future__ import annotations

import json
import sqlite3
import uuid
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


def utc_now() -> str:
    return datetime.now(timezone.utc).isoformat()


class JarvisCore:
    """Persistent memory and experience store; not a conscious agent."""

    def __init__(self, database: str | Path = "jarvis_mind.db") -> None:
        self.db = sqlite3.connect(str(database))
        self.db.row_factory = sqlite3.Row
        self.db.execute("PRAGMA foreign_keys = ON")
        self._initialize()

    def _initialize(self) -> None:
        self.db.executescript("""
        CREATE TABLE IF NOT EXISTS memories (
            id TEXT PRIMARY KEY, category TEXT, content TEXT, created_at TEXT
        );
        CREATE TABLE IF NOT EXISTS experiences (
            id TEXT PRIMARY KEY, task TEXT, result TEXT,
            success INTEGER, lesson TEXT, created_at TEXT
        );
        CREATE TABLE IF NOT EXISTS reflections (
            id TEXT PRIMARY KEY, question TEXT, analysis TEXT, created_at TEXT
        );
        CREATE TABLE IF NOT EXISTS goals (
            id TEXT PRIMARY KEY, description TEXT, status TEXT, created_at TEXT
        );
        """)
        self.db.commit()

    def remember(self, content: str, category: str = "general") -> str:
        if not content.strip():
            raise ValueError("Memory content cannot be empty")
        memory_id = str(uuid.uuid4())
        self.db.execute(
            "INSERT INTO memories VALUES (?, ?, ?, ?)",
            (memory_id, category, content, utc_now()),
        )
        self.db.commit()
        return memory_id

    def recall(self, category: str | None = None, limit: int = 20) -> list[dict[str, Any]]:
        if not 1 <= limit <= 500:
            raise ValueError("limit must be between 1 and 500")
        if category is None:
            rows = self.db.execute(
                "SELECT * FROM memories ORDER BY created_at DESC LIMIT ?", (limit,)
            )
        else:
            rows = self.db.execute(
                "SELECT * FROM memories WHERE category=? ORDER BY created_at DESC LIMIT ?",
                (category, limit),
            )
        return [dict(row) for row in rows]

    def learn_from_result(self, task: str, result: str, success: bool, lesson: str = "") -> str:
        experience_id = str(uuid.uuid4())
        self.db.execute(
            "INSERT INTO experiences VALUES (?, ?, ?, ?, ?, ?)",
            (experience_id, task, result, int(success), lesson, utc_now()),
        )
        self.db.commit()
        return experience_id

    def create_goal(self, description: str) -> str:
        if not description.strip():
            raise ValueError("Goal cannot be empty")
        goal_id = str(uuid.uuid4())
        self.db.execute(
            "INSERT INTO goals VALUES (?, ?, ?, ?)",
            (goal_id, description, "pending", utc_now()),
        )
        self.db.commit()
        return goal_id

    def introspect(self) -> dict[str, Any]:
        counts = {}
        for table in ("memories", "experiences", "reflections", "goals"):
            counts[table] = self.db.execute(
                f"SELECT COUNT(*) FROM {table}"
            ).fetchone()[0]
        return {
            "identity": "PocketMind JARVIS",
            "nature": "local software assistant",
            "consciousness_claim": False,
            "counts": counts,
            "status": "operational",
        }

    def reflect(self, question: str) -> dict[str, Any]:
        rows = self.db.execute(
            "SELECT task, success, lesson FROM experiences ORDER BY created_at DESC LIMIT 100"
        ).fetchall()
        failures = [dict(row) for row in rows if row["success"] == 0]
        report = {
            "question": question,
            "experiences_reviewed": len(rows),
            "failures_found": len(failures),
            "lessons": [row["lesson"] for row in rows if row["lesson"]],
            "limitations": ["Rule-based summary; not human-like understanding."],
        }
        self.db.execute(
            "INSERT INTO reflections VALUES (?, ?, ?, ?)",
            (str(uuid.uuid4()), question, json.dumps(report, ensure_ascii=False), utc_now()),
        )
        self.db.commit()
        return report

    def close(self) -> None:
        self.db.close()


if __name__ == "__main__":
    core = JarvisCore()
    try:
        print(json.dumps(core.introspect(), ensure_ascii=False, indent=2))
    finally:
        core.close()
