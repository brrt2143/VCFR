"""Desktop command routing, consent lifetime and legacy reader handoff."""
import json
import os
from pathlib import Path
from queue import Queue
from tempfile import TemporaryDirectory
from threading import Event, RLock
import unittest
from unittest.mock import Mock, patch

from .app import App
from .context_controls import ContextControls
from .context_session import ContextSession
from .context_settings import read_context


class ContextCommandsTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.app = App.__new__(App)
        self.app.q, self.app.tasks = Queue(), Queue()
        self.app.input_lock, self.app.snapshot_lock = RLock(), RLock()
        self.app.speaking = Event()
        self.app.current = None
        self.app.language, self.app.wake_phrase = "es", "VCFR"
        self.app.preview = Mock()
        self.reader_action = Mock()
        self.book = {"paragraphs": ["A.", "B.", "Último del libro abierto."]}
        self.app.context = self.controls = ContextControls(
            self.app, self.book, {}, Path(directory.name) / "config.json",
            lambda name: "Playing", self.reader_action)
        self.addCleanup(self.controls.session.stop)

    def say(self, text):
        self.app.submit(text, voice=True)
        while not self.app.q.empty():
            kind, value = self.app.q.get_nowait()
            if kind.startswith("context_"):
                self.controls.handle(kind, value)

    def test_spoken_mode_and_voice_changes_persist(self):
        self.say("VCFR leer notas")
        self.assertEqual(self.controls.narrator.mode, "inline")
        self.say("VCFR leer notas al final del párrafo")
        self.assertEqual(self.controls.narrator.mode, "end")
        original = self.controls.narrator.secondary_voice
        self.say("VCFR cambiar voz de notas")
        self.assertNotEqual(self.controls.narrator.secondary_voice, original)
        self.assertEqual(self.controls.narrator.main_voice, "es")
        self.say("VCFR omitir notas")
        self.assertEqual(self.controls.config["contextual_reading"]["mode"], "omit")

    def test_preview_uses_selected_book_and_start_pauses_selected_player(self):
        self.controls.narrator.start = Mock()
        self.app.current = 2
        self.say("VCFR inicia lectura local")
        self.reader_action.assert_called_once_with("Pause")
        self.controls.narrator.start.assert_called_once_with(2)
        self.controls.handle("context_paragraph", 2)
        self.app.preview.set.assert_called_once_with("Párrafo 3 · Último del libro abierto.")

    def test_busy_external_reader_cannot_be_taken_over(self):
        self.app.tasks.put("pending")
        with self.assertRaisesRegex(ValueError, "en curso"):
            self.controls.handle("context_control", "local_start")
        self.reader_action.assert_not_called()

    def test_explanation_does_not_use_external_metadata(self):
        self.app.submit("VCFR explícame esto", voice=True)
        kind, msg = self.app.q.get_nowait()
        self.assertEqual(kind, "state")
        self.assertIn("no confirma", msg)
        self.assertTrue(self.app.tasks.empty())


class ConsentTests(unittest.TestCase):
    def test_cancelled_consent_cannot_send_next_paragraph(self):
        reader, notify, send = Mock(), Mock(), Mock()
        session = ContextSession(reader, notify, send)
        session.start(0)
        prefs = read_context({"contextual_reading": {"provider": "hermes",
                              "endpoint": "http://127.0.0.1:8642/v1", "model": "libro"}})
        reader.hold_last.side_effect = [(0, "Primero."), (1, "Segundo.")]
        session.request(prefs)
        first = session.pending
        session.authorize(first, False)
        session.request(prefs)
        second = session.pending
        self.assertIsNot(first, second)
        session.authorize(first, True)
        self.assertIs(session.pending, second)
        send.assert_not_called()
        session.cancel(resume=True)
        reader.resume.assert_called_once()
        self.assertIsNone(session.pending)

class BookEntryTest(unittest.TestCase):
    def test_book_cli_regenerates_index_from_epub_and_hands_it_to_app(self):
        import hashlib
        from . import app
        from demo.make_context_epub import write_epub

        with TemporaryDirectory() as work:
            root = Path(work)
            epub = root / "aves.epub"
            write_epub(epub)
            caches = root / "vcfr/books"
            caches.mkdir(parents=True)
            old = caches / (hashlib.sha256(str(epub).encode()).hexdigest()[:20] + ".json")
            old.write_text('{"paragraphs":["antiguo"]}')
            # Keep the real CLI/indexer; only replace the final Tk window.
            with patch.dict(os.environ, XDG_CACHE_HOME=work), patch("sys.argv", ["vcfr", "--book", str(epub)]), \
                    patch.multiple(app, PROJECT=root, BOOK_PATH=None, BOOK_DATA={}, BOOK_TITLE="",
                                   PARAS=[], CHAPTER="", CHAPTERS=[]), patch.object(app, "App") as gui:
                app.main()
                gui.return_value.root.mainloop.assert_called_once()
                self.assertEqual(len(app.PARAS), 2)
                self.assertEqual(len(app.BOOK_DATA["footnotes"]), 1)
                self.assertEqual(json.loads(app.BOOK_PATH.read_text()), app.BOOK_DATA)
                self.assertNotEqual(app.BOOK_PATH, old)
