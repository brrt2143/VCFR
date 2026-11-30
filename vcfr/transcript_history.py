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
            db.execute("PRAGMA foreign_keys = ON")
            db.execute("""CREATE TABLE IF NOT EXISTS sessions
                (id INTEGER PRIMARY KEY, title TEXT NOT NULL, transcript TEXT NOT NULL,
                 position INTEGER NOT NULL DEFAULT 0)""")
            schema = """CREATE TABLE IF NOT EXISTS bookmarks
                (session_id INTEGER NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
                 segment_index INTEGER NOT NULL, PRIMARY KEY(session_id, segment_index))"""
            db.execute(schema)
            if not db.execute("PRAGMA foreign_key_list(bookmarks)").fetchone():
                db.execute("BEGIN IMMEDIATE")
                # Another connection may have completed the migration while we waited.
                if not db.execute("PRAGMA foreign_key_list(bookmarks)").fetchone():
                    db.execute("ALTER TABLE bookmarks RENAME TO bookmarks_legacy")
                    db.execute(schema)
                    db.execute("""INSERT INTO bookmarks SELECT b.session_id, b.segment_index
                                  FROM bookmarks_legacy b JOIN sessions s ON s.id=b.session_id""")
                    db.execute("DROP TABLE bookmarks_legacy")
                db.commit()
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

    def bookmarks(self, session_id):
        with self.connection() as db:
            rows = db.execute("SELECT segment_index FROM bookmarks WHERE session_id=? ORDER BY segment_index",
                              (session_id,))
            return [row[0] for row in rows]

    def toggle_bookmark(self, session_id, index):
        with self.connection() as db:
            removed = db.execute("DELETE FROM bookmarks WHERE session_id=? AND segment_index=?",
                                 (session_id, index)).rowcount
            if removed:
                return False
            db.execute("INSERT INTO bookmarks(session_id, segment_index) VALUES (?, ?)", (session_id, index))
            return True
