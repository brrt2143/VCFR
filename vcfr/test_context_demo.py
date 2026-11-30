"""Integración EPUB → narración controlada → chat HTTP local → reanudación."""
from pathlib import Path
from queue import Queue
import subprocess
import sys
import tempfile
import threading
import unittest
import zipfile

from demo.context_server import DEMO_MODEL, DEMO_REPLY, DemoServer
from .context_session import ContextSession
from .context_settings import read_context
from .narration import Narrator
from .prepare_book import extract_all, spine_items


class Speech:
    """Reproduce una unidad solo cuando la prueba confirma su finalización."""

    def __init__(self, text, voice):
        self.text = text
        self.voice = voice
        self.ended = threading.Event()
        self.suspended = threading.Event()
        self.continued = threading.Event()

    def poll(self):
        return 0 if self.ended.is_set() else None

    def pause(self):
        self.suspended.set()

    def resume(self):
        self.suspended.clear()
        self.continued.set()

    def close(self):
        self.ended.set()


class ContextDemoTest(unittest.TestCase):
    def test_explain_completed_paragraph_then_resume_the_interrupted_voice(self):
        project = Path(__file__).resolve().parents[1]
        with tempfile.TemporaryDirectory() as folder:
            epub = Path(folder) / "demo.epub"
            subprocess.run([sys.executable, str(project / "demo/make_context_epub.py"),
                            str(epub)], check=True, capture_output=True)
            with zipfile.ZipFile(epub) as archive:
                book = extract_all(archive, spine_items(archive))

        first, second = book["paragraphs"]
        notes = list(book["footnotes"].values())
        submitted = []
        played = Queue()
        finished = threading.Event()

        def speaker(text, voice):
            handle = Speech(text, voice)
            played.put(handle)
            return handle

        def observe(kind, value):
            if kind == "end":
                finished.set()

        reader = Narrator(book, mode="inline", main_voice="es", secondary_voice="es+f3",
                          backend=speaker, on_event=observe)
        answer_done = threading.Event()
        def notify(kind, value):
            if kind == "state" and value.startswith("Explicación terminada"):
                answer_done.set()

        session = ContextSession(reader, notify)
        self.addCleanup(session.stop)
        session.start(0)
        # Avanzar por las unidades de voz reales que decide el lector. Detener
        # la prueba en el segundo párrafo, aún sin confirmar su finalización.
        first_parts = []
        spoken_notes = []
        while True:
            speech = played.get(timeout=3)
            if speech.text.strip() == second:
                break
            if speech.voice == "es+f3":
                spoken_notes.append(speech.text.strip())
            else:
                first_parts.append(speech.text.strip())
            speech.ended.set()
        self.assertEqual(" ".join(first_parts), first)
        self.assertEqual(spoken_notes, notes)
        with DemoServer(on_request=submitted.append) as server:
            thread = threading.Thread(target=server.serve_forever,
                                      kwargs={"poll_interval": 0.05}, daemon=True)
            thread.start()
            try:
                preferences = read_context({})
                preferences.update(provider="lmstudio", model=DEMO_MODEL, depth="breve",
                                   endpoint=f"http://127.0.0.1:{server.server_port}/v1")
                session.request(preferences)
                explanation = played.get(timeout=4)
                self.assertTrue(speech.suspended.is_set())
                self.assertEqual((explanation.text, explanation.voice), (DEMO_REPLY, "es+f3"))
                self.assertEqual(len(submitted), 1)
                self.assertEqual(submitted[0]["messages"][-1]["content"], first)
                explanation.ended.set()
                self.assertTrue(answer_done.wait(timeout=3))
            finally:
                server.shutdown()
                thread.join(timeout=3)
        session.cancel(resume=True)
        self.assertTrue(speech.continued.wait(timeout=3))
        speech.ended.set()
        self.assertTrue(finished.wait(timeout=3))
        self.assertTrue(played.empty(), "La reanudación volvió a iniciar un fragmento.")
