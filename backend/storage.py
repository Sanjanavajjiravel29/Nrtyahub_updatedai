"""Isolated SQLite storage inside AI_Updated/data/practice_progress.db."""

import json
import sqlite3
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, Iterator, List, Optional

from . import config


class IsolatedPracticeStorage:
    def __init__(self, db_path: Optional[Path] = None):
        self.db_path = Path(db_path) if db_path else config.DB_PATH
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._init_db()

    @contextmanager
    def _connect(self) -> Iterator[sqlite3.Connection]:
        conn = sqlite3.connect(str(self.db_path))
        conn.row_factory = sqlite3.Row
        try:
            yield conn
            conn.commit()
        except Exception:
            conn.rollback()
            raise
        finally:
            conn.close()

    def _init_db(self) -> None:
        with self._connect() as conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS lesson_progress (
                    lesson_number INTEGER PRIMARY KEY,
                    best_stars INTEGER NOT NULL DEFAULT 0,
                    latest_stars INTEGER NULL,
                    attempts_count INTEGER NOT NULL DEFAULT 0,
                    unlocked_next_step INTEGER NOT NULL DEFAULT 0,
                    last_status TEXT NOT NULL DEFAULT 'NOT_STARTED',
                    updated_at TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS practice_attempts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    lesson_number INTEGER NOT NULL,
                    video_filename TEXT NOT NULL,
                    assessment_status TEXT NOT NULL,
                    confidence_status TEXT NOT NULL,
                    detection_confidence REAL NULL,
                    stars_awarded INTEGER NULL,
                    overall_score REAL NULL,
                    step_passed INTEGER NOT NULL DEFAULT 0,
                    snapshot_url TEXT NULL,
                    result_json TEXT NOT NULL,
                    created_at TEXT NOT NULL
                );
                """
            )

    def record_attempt(
        self,
        lesson_number: int,
        video_filename: str,
        eval_result: Dict[str, Any],
        snapshot_url: Optional[str],
    ) -> Dict[str, Any]:
        now = datetime.now(timezone.utc).isoformat()
        assessment_status = eval_result["assessment_status"]
        stars = eval_result.get("stars_awarded")
        step_passed = 1 if eval_result.get("step_passed") else 0

        with self._connect() as conn:
            cur = conn.execute(
                """
                INSERT INTO practice_attempts (
                    lesson_number, video_filename, assessment_status, confidence_status,
                    detection_confidence, stars_awarded, overall_score, step_passed,
                    snapshot_url, result_json, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    lesson_number,
                    video_filename,
                    assessment_status,
                    eval_result["confidence_status"],
                    eval_result.get("detection_confidence"),
                    stars,
                    eval_result.get("overall_score"),
                    step_passed,
                    snapshot_url,
                    json.dumps(eval_result),
                    now,
                ),
            )
            attempt_id = cur.lastrowid

            row = conn.execute(
                "SELECT * FROM lesson_progress WHERE lesson_number = ?",
                (lesson_number,),
            ).fetchone()

            old_best = int(row["best_stars"]) if row else 0
            old_latest = row["latest_stars"] if row else None
            old_unlocked = bool(row["unlocked_next_step"]) if row else False

            if assessment_status == "UNCERTAIN" or stars is None:
                # Never penalize or lower best_stars on uncertain detection
                new_best = old_best
                new_latest = old_latest
                new_unlocked = old_unlocked
                last_status = "UNCERTAIN"
            else:
                new_best = max(old_best, int(stars))
                new_latest = int(stars)
                new_unlocked = old_unlocked or (new_best >= config.MIN_STARS_TO_UNLOCK)
                last_status = "UNLOCKED_NEXT" if new_unlocked else "RETRY_SAME_STEP"

            conn.execute(
                """
                INSERT INTO lesson_progress (
                    lesson_number, best_stars, latest_stars, attempts_count,
                    unlocked_next_step, last_status, updated_at
                ) VALUES (?, ?, ?, 1, ?, ?, ?)
                ON CONFLICT(lesson_number) DO UPDATE SET
                    best_stars = excluded.best_stars,
                    latest_stars = excluded.latest_stars,
                    attempts_count = lesson_progress.attempts_count + 1,
                    unlocked_next_step = excluded.unlocked_next_step,
                    last_status = excluded.last_status,
                    updated_at = excluded.updated_at
                """,
                (lesson_number, new_best, new_latest, 1 if new_unlocked else 0, last_status, now),
            )

        return {
            "attempt_id": attempt_id,
            "best_stars": new_best,
            "latest_stars": new_latest,
            "unlocked_next_step": new_unlocked,
            "last_status": last_status,
        }

    def get_best_stars_map(self) -> Dict[int, int]:
        with self._connect() as conn:
            rows = conn.execute("SELECT lesson_number, best_stars FROM lesson_progress").fetchall()
        return {int(r["lesson_number"]): int(r["best_stars"]) for r in rows}

    def get_lesson_progress(self, lesson_number: int) -> Dict[str, Any]:
        with self._connect() as conn:
            row = conn.execute(
                "SELECT * FROM lesson_progress WHERE lesson_number = ?",
                (lesson_number,),
            ).fetchone()
        if not row:
            return {
                "lesson_number": lesson_number,
                "best_stars": 0,
                "latest_stars": None,
                "attempts_count": 0,
                "unlocked_next_step": False,
                "last_status": "NOT_STARTED",
            }
        return {
            "lesson_number": int(row["lesson_number"]),
            "best_stars": int(row["best_stars"]),
            "latest_stars": int(row["latest_stars"]) if row["latest_stars"] is not None else None,
            "attempts_count": int(row["attempts_count"]),
            "unlocked_next_step": bool(row["unlocked_next_step"]),
            "last_status": row["last_status"],
            "updated_at": row["updated_at"],
        }

    def list_recent_attempts(self, lesson_number: int = 1, limit: int = 10) -> List[Dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                """
                SELECT id, lesson_number, assessment_status, confidence_status,
                       detection_confidence, stars_awarded, overall_score,
                       step_passed, snapshot_url, created_at
                FROM practice_attempts
                WHERE lesson_number = ?
                ORDER BY id DESC
                LIMIT ?
                """,
                (lesson_number, limit),
            ).fetchall()
        return [
            {
                "id": int(r["id"]),
                "lesson_number": int(r["lesson_number"]),
                "assessment_status": r["assessment_status"],
                "confidence_status": r["confidence_status"],
                "detection_confidence": r["detection_confidence"],
                "stars_awarded": r["stars_awarded"],
                "overall_score": r["overall_score"],
                "step_passed": bool(r["step_passed"]),
                "snapshot_url": r["snapshot_url"],
                "created_at": r["created_at"],
            }
            for r in rows
        ]
