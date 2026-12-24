"""Offline memory consolidation for PocketMind JARVIS."""
from collections import Counter
import json
import re
import uuid

from jarvis_core import JarvisCore, utc_now


def normalize(value: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"[^\w\s]", " ", value.lower())).strip()


class DreamEngine(JarvisCore):
    def dream(self) -> dict:
        experiences = self.db.execute(
            "SELECT task, success, lesson FROM experiences ORDER BY created_at DESC LIMIT 500"
        ).fetchall()
        memories = self.db.execute(
            "SELECT category, content FROM memories ORDER BY created_at DESC LIMIT 500"
        ).fetchall()

        failed_tasks = Counter(
            normalize(row["task"] or "")
            for row in experiences
            if row["success"] == 0 and row["task"]
        )
        repeated = [
            {"task": task, "count": count}
            for task, count in failed_tasks.most_common(10)
            if count >= 2
        ]
        lessons = Counter(
            normalize(row["lesson"])
            for row in experiences
            if row["lesson"]
        )
        categories = Counter(row["category"] or "general" for row in memories)

        report = {
            "engine": "PocketMind Dream Engine",
            "experiences_reviewed": len(experiences),
            "memories_reviewed": len(memories),
            "repeated_failure_candidates": repeated,
            "frequent_lessons": [
                {"lesson": lesson, "count": count}
                for lesson, count in lessons.most_common(10)
            ],
            "memory_categories": dict(categories.most_common(10)),
            "requires_review": True,
            "note": "Pattern discovery only; findings are not verified facts.",
        }

        self.db.execute(
            "INSERT INTO reflections VALUES (?, ?, ?, ?)",
            (str(uuid.uuid4()), "DREAM_ENGINE", json.dumps(report, ensure_ascii=False), utc_now()),
        )
        self.db.commit()
        return report


if __name__ == "__main__":
    engine = DreamEngine()
    try:
        print(json.dumps(engine.dream(), ensure_ascii=False, indent=2))
    finally:
        engine.close()
