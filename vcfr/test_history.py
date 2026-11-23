import tempfile
import unittest
from pathlib import Path
from .transcript_history import TranscriptHistory
from .video_notes import TranscriptWorkspace, TranscriptSegment, TranscriptionResult


class HistoryTest(unittest.TestCase):
    def test_restart_without_source_or_model(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "talk.wav"
            path.touch()
            database = Path(folder) / "records.sqlite"
            result = TranscriptionResult(str(path), "Charla", "es", (
                TranscriptSegment(0, 3, "Uno"), TranscriptSegment(3, 6, "Dos")))
            workspace = TranscriptWorkspace(lambda *args: result, TranscriptHistory(database))
            workspace.set_source(str(path))
            workspace.start().join()
            workspace.move(1)
            path.unlink()
            reopened = TranscriptWorkspace(history=TranscriptHistory(database))
            session, title = reopened.history.recent()[0]
            self.assertEqual(title, "Charla")
            self.assertEqual(reopened.reopen(session), result)
            self.assertEqual(reopened.current(), result.segments[1])
