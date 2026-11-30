import unittest

from .subtitles import render_srt
from .video_notes import TranscriptSegment


class SubtitleTests(unittest.TestCase):
    def test_numbering_rounding_and_multiline(self):
        segments = [TranscriptSegment(0, 1, " "), TranscriptSegment(59.9999, 61.2, "¡Sí!\n\nHola")]
        self.assertEqual(render_srt(segments), "1\n00:01:00,000 --> 00:01:01,200\n¡Sí!\nHola\n")


class SearchTests(unittest.TestCase):
    def test_wrap_and_accents(self):
        from .segment_search import find_next

        parts = [TranscriptSegment(i, i + 1, s) for i, s in enumerate(("Árbol", "dos", "árboles"))]
        self.assertEqual(find_next(parts, 0, " arbol "), 2)
        self.assertEqual(find_next(parts, 2, "ÁRBOL"), 0)
        self.assertIsNone(find_next(parts, 0, " "))
        self.assertIsNone(find_next([], 0, "uno"))


class TimeNavigationTests(unittest.TestCase):
    def test_boundaries_and_silence(self):
        from .time_navigation import segment_at_time

        parts = [TranscriptSegment(59, 61, "uno"), TranscriptSegment(63, 66, "dos")]
        for value, index in [("59", 0), ("1:00", 0), ("61", 1), ("0:01:03", 1)]:
            self.assertEqual(segment_at_time(parts, value), index)
        with self.assertRaisesRegex(ValueError, "anterior"):
            segment_at_time(parts, "30")
        with self.assertRaisesRegex(ValueError, "no tiene fragmentos"):
            segment_at_time([], "30")
        for invalid in ("1:60", "-1", "66", ""):
            with self.assertRaises(ValueError):
                segment_at_time(parts, invalid)


class BookmarkTests(unittest.TestCase):
    def test_reopen_old_database_and_toggle(self):
        import sqlite3
        import tempfile
        from pathlib import Path
        from .transcript_history import TranscriptHistory

        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "history.db"
            with sqlite3.connect(path) as db:
                db.execute("CREATE TABLE sessions(id INTEGER PRIMARY KEY, title TEXT, transcript TEXT, position INTEGER)")
                db.execute("INSERT INTO sessions VALUES(1, 'Uno', '{}', 4)")
            history = TranscriptHistory(path)
            self.assertTrue(history.toggle_bookmark(1, 4))
            self.assertTrue(history.toggle_bookmark(1, 1))
            reopened = TranscriptHistory(path)
            self.assertEqual(reopened.bookmarks(1), [1, 4])
            self.assertEqual(reopened.bookmarks(2), [])
            self.assertFalse(reopened.toggle_bookmark(1, 4))
            self.assertEqual(history.bookmarks(1), [1])
            self.assertEqual(history.recent(), [(1, "Uno")])

    def test_migration_and_concurrent_toggle(self):
        import sqlite3
        import tempfile
        from concurrent.futures import ThreadPoolExecutor
        from pathlib import Path
        from threading import Barrier
        from .transcript_history import TranscriptHistory

        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "sessions.db"
            with sqlite3.connect(path) as db:
                db.executescript("""
                    CREATE TABLE sessions(id INTEGER PRIMARY KEY, title TEXT, transcript TEXT, position INTEGER);
                    INSERT INTO sessions VALUES(1, 'Uno', '{}', 0);
                    CREATE TABLE bookmarks(session_id INTEGER, segment_index INTEGER, PRIMARY KEY(session_id, segment_index));
                    INSERT INTO bookmarks VALUES(1, 0), (99, 0);
                """)
            history = TranscriptHistory(path)
            start = Barrier(2)
            def toggle():
                start.wait(timeout=5)
                return history.toggle_bookmark(1, 1)

            with ThreadPoolExecutor(max_workers=2) as pool:
                futures = [pool.submit(toggle) for _ in range(2)]
                self.assertEqual(sorted(f.result(timeout=10) for f in futures), [False, True])
            self.assertEqual(history.bookmarks(1), [0])
            self.assertEqual(history.bookmarks(99), [])
            with self.assertRaises(sqlite3.IntegrityError):
                history.toggle_bookmark(99, 0)
            with history.connection() as db:
                db.execute("DELETE FROM sessions WHERE id=1")
            self.assertEqual(history.bookmarks(1), [])
