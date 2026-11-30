"""Exercise transcript menu actions without a graphical display."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

from .video_notes import TranscriptSegment, TranscriptWorkspace, TranscriptionResult
from .video_ui import VideoNotesWindow


class TranscriptMenuTests(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.window = VideoNotesWindow.__new__(VideoNotesWindow)
        self.window.top, self.window.status, self.window.listing = Mock(), Mock(), Mock()
        from .transcript_history import TranscriptHistory
        history = TranscriptHistory(Path(self.folder.name) / "sessions.db")
        self.workspace = self.window.workspace = TranscriptWorkspace(history=history)
        segments = (TranscriptSegment(5, 7, "A --> B"), TranscriptSegment(9, 10, "Árbol"))
        result = TranscriptionResult("audio.wav", "Prueba", "es", segments)
        self.workspace.reopen(history.save(result))

    def test_export_utf8_and_literal_arrow(self):
        target = Path(self.folder.name) / "audio.srt"
        with patch("vcfr.video_ui.filedialog.asksaveasfilename", return_value=str(target)):
            self.window.export_subtitles()
        self.assertEqual(target.read_text(encoding="utf-8"),
                         "1\n00:00:05,000 --> 00:00:07,000\nA --> B\n\n"
                         "2\n00:00:09,000 --> 00:00:10,000\nÁrbol\n")

    def test_search_and_repeat(self):
        self.window.last_query = ""
        with patch("vcfr.video_ui.simpledialog.askstring", return_value="arbol"):
            self.window.search_text()
        self.assertEqual(self.workspace.current().text, "Árbol")
        self.window.find_next()
        self.assertEqual(self.workspace.current().text, "Árbol")
        self.window.last_query = "casa"
        self.window.find_next()
        self.window.status.set.assert_called_with("Sin coincidencias para «casa».")

    def test_jump_to_silence_and_before_start(self):
        with patch("vcfr.video_ui.simpledialog.askstring", side_effect=["8", "0"]):
            self.window.jump_to_time()
            self.assertEqual(self.workspace.current().text, "Árbol")
            self.window.jump_to_time()
            self.assertEqual(self.workspace.current().text, "Árbol")
            self.window.status.set.assert_called_with("El tiempo indicado es anterior al primer fragmento.")

    def test_bookmark_navigation_and_removal(self):
        self.window.toggle_bookmark()
        self.workspace.select(1)
        self.window.next_bookmark()
        self.assertEqual(self.workspace.current().text, "A --> B")
        self.window.toggle_bookmark()
        self.window.next_bookmark()
        self.window.status.set.assert_called_with("Esta transcripción todavía no tiene marcadores.")
