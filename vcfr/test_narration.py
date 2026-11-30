import json
import shutil
import threading
import time
import unittest

from .narration import LocalSpeech, Narrator


class Clip:
    def __init__(self, block):
        self.done = threading.Event()
        if not block:
            self.done.set()
        self.closed = self.paused = False
        self.pauses = self.resumes = 0

    def poll(self):
        return 0 if self.done.is_set() else None

    def pause(self):
        self.pauses += 1
        self.paused = True

    def resume(self):
        self.resumes += 1
        self.paused = False

    def close(self):
        self.closed = True


class NarrationTests(unittest.TestCase):
    book = {"paragraphs": ["Ana lee.", "Otro párrafo."],
            "references": [[{"offset": 3, "id": "a"}, {"offset": 3, "id": "a"}],
                           [{"offset": 13, "id": "a"}]],
            "footnotes": {"a": "Una nota."}}

    def reader(self, mode, blocked=()):
        self.clips = []
        self.finished = threading.Event()
        self.events = []

        def speak(text, voice):
            clip = Clip(text in blocked)
            self.clips.append((text, voice, clip))
            return clip

        def receive(kind, value):
            self.events.append((kind, value))
            if kind in ("end", "error"):
                self.finished.set()

        r = Narrator(self.book, mode=mode, backend=speak, on_event=receive)
        self.addCleanup(r.stop)
        return r

    def wait_for(self, predicate):
        deadline = time.monotonic() + 2
        while not predicate() and time.monotonic() < deadline:
            time.sleep(.005)
        self.assertTrue(predicate())

    def test_order_voice_and_dedup_across_paragraphs(self):
        for mode, expected in (
                ("omit", ["Ana", " lee.", "Otro párrafo."]),
                ("inline", ["Ana", "Una nota.", " lee.", "Otro párrafo."]),
                ("end", ["Ana", " lee.", "Una nota.", "Otro párrafo."])):
            with self.subTest(mode=mode):
                r = self.reader(mode)
                r.set_voices("es+m1", "es+f4")
                r.start()
                self.assertTrue(self.finished.wait(1))
                self.assertEqual([x[0] for x in self.clips], expected)
                for text, voice, _ in self.clips:
                    self.assertEqual(voice, "es+f4" if text == "Una nota." else "es+m1")
                self.assertEqual([v for k,v in self.events if k == "completed"], [0, 1])
                self.assertEqual(r.hold_last(), (1, self.book["paragraphs"][1]))

    def test_pause_explanation_and_return_to_same_clip(self):
        r = self.reader("omit", {"Otro párrafo.", "Respuesta"})
        r.start()
        self.wait_for(lambda: len(self.clips) == 3)
        live = self.clips[-1][2]
        self.assertEqual(r.hold_last(), (0, "Ana lee."))
        self.assertTrue(live.paused)
        cancel = threading.Event()
        worker = threading.Thread(target=r.speak_secondary, args=("Respuesta", cancel))
        worker.start()
        self.wait_for(lambda: len(self.clips) == 4)
        self.assertEqual(self.clips[-1][1], "es+f3")
        cancel.set()
        worker.join(1)
        self.assertFalse(worker.is_alive())
        self.assertTrue(self.clips[-1][2].closed)
        self.assertFalse(live.closed)
        r.resume()
        self.assertEqual((live.pauses, live.resumes), (1, 1))
        live.done.set()
        self.assertTrue(self.finished.wait(1))
        self.assertEqual(len(self.clips), 4)

    def test_end_notes_do_not_replace_last_completed(self):
        r = self.reader("end", {"Una nota."})
        r.start()
        self.wait_for(lambda: any(t == "Una nota." for t, _, _ in self.clips))
        self.assertEqual(r.hold_last(), (0, "Ana lee."))
        r.set_mode("omit")
        r.resume()
        self.assertTrue(self.finished.wait(1))
        self.assertEqual(r.last_completed, 1)

    def test_partial_paragraph_and_stop_do_not_count(self):
        r = self.reader("inline", {"Ana"})
        r.start()
        self.wait_for(lambda: self.clips)
        with self.assertRaises(ValueError):
            r.hold_last()
        self.assertFalse(r.paused)
        r.stop()
        self.assertTrue(self.clips[0][2].closed)
        self.assertIsNone(r.last_completed)

    def test_legacy_index_and_invalid_voice(self):
        r = Narrator({"paragraphs": ["Hola"]}, backend=lambda *args: Clip(False))
        with self.assertRaises(ValueError):
            r.set_voices("es", "es")
        self.assertEqual(list(r._parts(0)), [("main", "Hola")])
        with self.assertRaises(ValueError):
            r.set_mode("other")

    @unittest.skipUnless(shutil.which("espeak-ng") and shutil.which("mpv"), "Requiere eSpeak NG y mpv")
    def test_espeak_and_mpv_native_pause_with_null_audio(self):
        # Real synthesis and native IPC. --ao=null explicitly excludes physical audio.
        clip = LocalSpeech("Hola. Esta es una lectura para probar la pausa.", "es+f3",
                           audio_output="null")
        self.addCleanup(clip.close)
        def position():
            clip.socket.sendall(b'{"command":["get_property","time-pos"],"request_id":2}\n')
            for line in clip.messages:
                message = json.loads(line)
                if message.get("request_id") == 2:
                    return message.get("data")

        self.wait_for(lambda: (position() or 0) > .1)
        clip.pause()
        cursor = position()
        time.sleep(.15)
        self.assertIsNone(clip.poll())
        self.assertEqual(position(), cursor)
        clip.resume()
        self.wait_for(lambda: (position() or 0) > cursor)
        self.wait_for_audio(clip)
        self.assertEqual(clip.poll(), 0)

    def wait_for_audio(self, clip):
        until = time.monotonic() + 12
        while clip.poll() is None and time.monotonic() < until:
            time.sleep(.025)
