"""Offline book narration with a retained audio cursor and EPUB note references."""

import json
import socket
import subprocess
import tempfile
import threading


class LocalSpeech:
    """Pipe eSpeak NG into mpv. mpv pauses the same audio stream between calls."""

    def __init__(self, text, voice, *, audio_output=None):
        self.synth = self.player = self.socket = self.messages = None
        try:
            with tempfile.TemporaryFile() as source:
                source.write(text.encode("utf-8"))
                source.seek(0)
                self.synth = subprocess.Popen(
                    ["espeak-ng", "-b", "1", "-v", voice, "-s", "165", "--stdout", "--stdin"],
                    stdin=source, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                )
            self.socket, child = socket.socketpair()
            with child, self.synth.stdout:
                options = ["mpv", "--no-config", "--no-terminal", "--no-video",
                           "--audio-display=no", "--load-scripts=no",
                           "--input-ipc-client=fd://" + str(child.fileno())]
                if audio_output:
                    options.append("--ao=" + audio_output)
                self.player = subprocess.Popen(
                    [*options, "-"], stdin=self.synth.stdout, pass_fds=(child.fileno(),),
                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                )
            self.socket.settimeout(3)
            self.messages = self.socket.makefile("rb")
        except Exception:
            self.close()
            raise

    def poll(self):
        code = self.player.poll()
        if code is None:
            return None
        return code or self.synth.wait(timeout=2)

    def _set_pause(self, value):
        if self.poll() is not None:
            return
        command = {"command": ["set_property", "pause", value], "request_id": 1}
        try:
            self.socket.sendall(json.dumps(command).encode() + b"\n")
            for line in self.messages:
                response = json.loads(line)
                if response.get("request_id") == 1:
                    if response["error"] != "success":
                        raise RuntimeError("mpv: " + response["error"])
                    return
        except (BrokenPipeError, ConnectionResetError):
            pass
        # Natural EOF can race a pause requested at the end of an utterance.
        if self.player.wait(timeout=1) != 0:
            raise RuntimeError("No se pudo controlar la salida de voz de mpv.")

    def pause(self):
        self._set_pause(True)

    def resume(self):
        self._set_pause(False)

    def close(self):
        for process in (self.player, self.synth):
            if process is not None:
                if process.poll() is None:
                    process.kill()
                process.wait()
        if self.synth is not None and self.synth.stdout is not None:
            self.synth.stdout.close()
        if self.messages is not None:
            self.messages.close()
        if self.socket is not None:
            self.socket.close()


class Narrator:
    """Owns the audio cursor. Callbacks run on the caller or the narration thread."""

    def __init__(self, book, *, main_voice="es", secondary_voice="es+f3", mode="omit",
                 on_event=None, backend=None):
        self._paragraphs = book["paragraphs"]
        self._notes = book.get("footnotes", {})
        self._references = book.get("references", [[] for _ in self._paragraphs])
        if len(self._references) != len(self._paragraphs):
            raise ValueError("El índice de referencias no coincide con los párrafos.")
        self._notify = on_event or (lambda kind, value: None)
        self._backend = backend or LocalSpeech
        self._condition = threading.Condition()
        self._generation = 0
        self._clip = self._secondary = None
        self._role = None
        self._final = None
        self.active = self.paused = False
        self.index = self.last_completed = None
        self.set_voices(main_voice, secondary_voice)
        self.set_mode(mode)

    @property
    def speaking(self):
        with self._condition:
            return bool(self._secondary or (self._clip and not self.paused))

    def set_voices(self, main, secondary):
        if not all(isinstance(v, str) and v.strip() for v in (main, secondary)):
            raise ValueError("Selecciona ambas voces de eSpeak NG.")
        main, secondary = main.strip(), secondary.strip()
        if main.casefold() == secondary.casefold():
            raise ValueError("Selecciona una voz secundaria distinta de la principal.")
        with self._condition:
            self.main_voice, self.secondary_voice = main, secondary

    def set_mode(self, mode):
        if mode not in ("omit", "inline", "end"):
            raise ValueError("Modo de notas desconocido.")
        with self._condition:
            self.mode = mode
            if mode == "omit" and self._clip and self._role == "note":
                self._clip.close()
                self._clip = None
            self._condition.notify_all()

    def start(self, index=0):
        if not 0 <= index < len(self._paragraphs):
            raise ValueError("Selecciona un párrafo del libro.")
        with self._condition:
            self.stop()
            self.active = True
            self.index = index
            threading.Thread(target=self._run, args=(self._generation, index),
                             name="vcfr-narration", daemon=True).start()

    def stop(self):
        with self._condition:
            self._generation += 1
            for clip in (self._clip, self._secondary):
                if clip is not None:
                    clip.close()
            self._clip = self._secondary = self._final = self._role = None
            self.index = self.last_completed = None
            self.active = self.paused = False
            self._condition.notify_all()

    def _record_completion(self):
        if self._final is not None:
            self.last_completed = self._final
            self._final = None
            self._notify("completed", self.last_completed)

    def pause(self):
        with self._condition:
            if not self.paused:
                if self._clip:
                    self._clip.pause()
                self.paused = True

    def resume(self):
        with self._condition:
            if self._secondary:
                self._secondary.close()
                self._secondary = None
            if self.paused and self._clip:
                self._clip.resume()
            self.paused = False
            self._condition.notify_all()

    def hold_last(self):
        """Snapshot the last completed main paragraph and pause at the current cursor."""
        with self._condition:
            if self._clip and self._final is not None and self._clip.poll() == 0:
                self._record_completion()
            if self.last_completed is None:
                raise ValueError("Todavía no ha terminado ningún párrafo en la lectura de VCFR.")
            self.pause()
            # Completion may have coincided with the native pause acknowledgement.
            if self._clip and self._final is not None and self._clip.poll() == 0:
                self._record_completion()
            return self.last_completed, self._paragraphs[self.last_completed]

    def speak_secondary(self, text, cancel):
        """Play an explanation while preserving the paused main stream."""
        with self._condition:
            if cancel.is_set():
                return
            if not self.paused or self._secondary:
                raise ValueError("La lectura debe permanecer en pausa durante la explicación.")
            clip = self._secondary = self._backend(text, self.secondary_voice)
            try:
                while not cancel.is_set() and self._secondary is clip:
                    code = clip.poll()
                    if code is not None:
                        if code:
                            raise RuntimeError("No se pudo reproducir la explicación con la voz secundaria.")
                        break
                    self._condition.wait(.025)
            finally:
                if self._secondary is clip:
                    clip.close()
                    self._secondary = None

    def _ready(self, generation):
        self._condition.wait_for(lambda: not self.paused or generation != self._generation)
        return generation == self._generation

    def _say(self, text, role, generation, final=None):
        with self._condition:
            if not self._ready(generation) or (role == "note" and self.mode == "omit"):
                return False
            voice = self.main_voice if role == "main" else self.secondary_voice
            clip = self._clip = self._backend(text, voice)
            self._role, self._final = role, final
            try:
                while self._clip is clip:
                    code = clip.poll()
                    if code is not None:
                        if code:
                            raise RuntimeError("Falló la reproducción local. Comprueba eSpeak NG, mpv y la salida de audio.")
                        self._record_completion()
                        return True
                    self._condition.wait(.025)
                return False
            finally:
                if self._clip is clip:
                    clip.close()
                    self._clip = self._role = self._final = None

    def _parts(self, index):
        text = self._paragraphs[index]
        start = 0
        for reference in self._references[index]:
            offset, key = reference["offset"], reference["id"]
            if not start <= offset <= len(text) or key not in self._notes:
                raise ValueError("Referencia de nota inválida en el índice del libro.")
            if text[start:offset].strip():
                yield "main", text[start:offset]
            yield "reference", key
            start = offset
        if text[start:].strip():
            yield "main", text[start:]

    def _run(self, generation, index):
        seen = set()
        try:
            for i in range(index, len(self._paragraphs)):
                with self._condition:
                    if not self._ready(generation):
                        return
                    self.index = i
                    self._notify("paragraph", i)
                parts = list(self._parts(i))
                last = max((j for j, (kind, _) in enumerate(parts) if kind == "main"), default=-1)
                pending = []
                for j, (kind, value) in enumerate(parts):
                    with self._condition:
                        if not self._ready(generation):
                            return
                        mode = self.mode
                    if kind == "main":
                        self._say(value, "main", generation, final=i if j == last else None)
                    elif value not in seen:
                        if mode == "inline" and self._say(self._notes[value], "note", generation):
                            seen.add(value)
                        elif mode == "end" and value not in pending:
                            pending.append(value)
                for key in pending:
                    if key not in seen and self._say(self._notes[key], "note", generation):
                        seen.add(key)
            with self._condition:
                if generation == self._generation:
                    self.active = False
                    self._notify("end", None)
        except Exception as error:
            with self._condition:
                if generation == self._generation:
                    self.active = False
                    self._notify("error", str(error))
