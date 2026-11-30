"""Private local history for completed transcriptions and their reading positions."""
import json
import os
import sqlite3
from contextlib import contextmanager, closing
from dataclasses import asdict
from pathlib import Path

from .video_notes import TranscriptSegment, TranscriptionResult


class TranscriptHistory:
    def __init__(self, path):
        self.path = Path(path)

    @contextmanager
    def connection(self):
        self.path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        os.close(os.open(self.path, os.O_CREAT | os.O_WRONLY, 0o600))
        with closing(sqlite3.connect(self.path)) as db, db:
            db.execute("""CREATE TABLE IF NOT EXISTS sessions
                (id INTEGER PRIMARY KEY, title TEXT NOT NULL, transcript TEXT NOT NULL,
                 position INTEGER NOT NULL DEFAULT 0)""")
            yield db

    def save(self, result):
        with self.connection() as db:
            return db.execute("INSERT INTO sessions(title, transcript) VALUES (?, ?)",
                              (result.title, json.dumps(asdict(result), ensure_ascii=False))).lastrowid

    def recent(self):
        with self.connection() as db:
            return db.execute("SELECT id, title FROM sessions ORDER BY id DESC").fetchall()

    def open(self, session_id):
        with self.connection() as db:
            row = db.execute("SELECT transcript, position FROM sessions WHERE id=?", (session_id,)).fetchone()
        if row is None:
            raise ValueError("No se encontró esa transcripción.")
        data = json.loads(row[0])
        data["segments"] = tuple(TranscriptSegment(**part) for part in data["segments"])
        return TranscriptionResult(**data), row[1]

    def position(self, session_id, index):
        with self.connection() as db:
            db.execute("UPDATE sessions SET position=? WHERE id=?", (index, session_id))
