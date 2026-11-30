"""Desktop controls for VCFR-owned narration. Tk widgets are used on the UI thread."""

import subprocess
import tkinter as tk
from tkinter import ttk

from .context_session import ContextSession
from .context_settings import ContextSettingsDialog, read_context, store_context
from .narration import Narrator


class ContextControls:
    def __init__(self, app, book, config, path, reader_property, reader_action):
        self.app = app
        self.paragraphs = book["paragraphs"]
        self.reader_property = reader_property
        self.reader_action = reader_action
        self.headphones = False
        self.config = config
        self.path = path
        self.prefs = read_context(config, app.language)
        self.consent = None
        self.dialog = None
        self.narrator = Narrator(book, main_voice=self.prefs["primary_voice"],
                                 secondary_voice=self.prefs["secondary_voice"],
                                 mode=self.prefs["mode"], on_event=self.narrator_event)
        self.session = ContextSession(self.narrator, self.notify)

    def notify(self, kind, value):
        self.app.q.put((kind, value))

    def narrator_event(self, kind, value):
        if kind == "paragraph":
            self.notify("context_paragraph", value)
        elif kind == "end":
            self.notify("state", "Lectura local terminada. Puedes pedir la explicación del último párrafo.")
        elif kind == "error":
            self.notify("state", str(value))

    def mask_microphone(self):
        return self.session.enabled and not self.headphones and self.narrator.speaking

    def settings(self):
        if self.dialog is not None and self.dialog.winfo_exists():
            self.dialog.lift()
        else:
            self.dialog = ContextSettingsDialog(self.app.root, self.prefs, self.save, focus_voice=True)

    def add_buttons(self, parent):
        row = ttk.Frame(parent)
        row.pack(fill="x", pady=3)
        ttk.Button(row, text="Voces y notas…", command=self.settings).pack(side="left")
        for title, cmd in [("Leer con VCFR", "local_start"),
                           ("Explicar último párrafo", "explain_last"), ("Cancelar explicación", "cancel_explanation"),
                           ("Volver al lector externo", "local_exit")]:
            ttk.Button(row, text=title, command=lambda k=cmd: self.app.submit_catalog(k)).pack(side="left")

        enabled = tk.BooleanVar(parent, value=False)
        ttk.Checkbutton(parent, text="Uso auriculares: aceptar órdenes mientras VCFR habla",
                        variable=enabled, command=lambda: setattr(self, "headphones", enabled.get())).pack(anchor="w")

    def dispatch(self, command):
        session = self.session
        if command == "explain_last" or (session.enabled and command == "explain"):
            # Freeze the last completion on the submitting thread, before a queued
            # UI event or a network round trip can advance the narrator.
            session.request(self.prefs)
        elif command == "cancel_explanation":
            session.cancel()
        elif command in ("local_start", "local_exit", "notes_voice", "notes_inline", "notes_end", "notes_omit"):
            self.notify("context_control", command)
        elif session.enabled and command in ("pause", "play", "stop_voice"):
            if command == "play":
                session.cancel(resume=True)
            else:
                session.cancel()
                self.narrator.pause()
            self.notify("state", "Lectura local · " + ("continuar" if command == "play" else "en pausa"))
        elif session.enabled and command in ("next", "previous", "faster", "slower", "normal_speed",
                                               "summarize", "repeat_answer", "example", "keywords", "quiz", "question"):
            self.notify("state", "En lectura local usa «Explícame esto», Pausar o Continuar. Para controlar el lector externo, sal de la lectura local.")
        else:
            return False
        return True

    def save(self, prefs):
        stored = store_context(self.path, prefs)
        self.config.update(stored)
        self.narrator.set_voices(prefs["primary_voice"], prefs["secondary_voice"])
        self.narrator.set_mode(prefs["mode"])
        self.prefs = dict(prefs)
        self.notify("state", "Preferencias de lectura guardadas · " + prefs["mode"])

    def handle(self, kind, value):
        if kind == "context_consent":
            self.ask(value)
        elif kind == "context_dismiss":
            if self.consent and self.consent[0] is value:
                self.consent[1].destroy()
                self.consent = None
        elif kind == "context_paragraph" and self.session.enabled:
            self.app.preview.set(f"Párrafo {value + 1} · {self.paragraphs[value][:230]}")
        elif kind == "context_control":
            if value == "notes_voice":
                base = self.prefs["secondary_voice"].split("+")[0]
                voices = [base + suffix for suffix in ("+f3", "+m3", "+f2")]
                current = self.prefs["secondary_voice"]
                start = voices.index(current) + 1 if current in voices else 0
                rotated = voices[start:] + voices[:start]
                selected = next(v for v in rotated if v != self.prefs["primary_voice"])
                self.save({**self.prefs, "secondary_voice": selected})
                self.notify("state", "Voz secundaria: " + selected)
            elif value.startswith("notes_"):
                self.save({**self.prefs, "mode": value.removeprefix("notes_")})
            elif value == "local_exit":
                self.session.stop()
                self.notify("state", "Control devuelto al lector externo.")
            elif value == "local_start":
                with self.app.input_lock:
                    if self.session.enabled and (self.narrator.active or self.session.pending):
                        self.session.cancel(resume=True)
                        return
                    if self.app.tasks.unfinished_tasks or self.app.speaking.is_set():
                        raise ValueError("Hay una orden del lector externo en curso. Espera a que termine e inicia la lectura local.")
                    if self.session.enabled:
                        self.session.stop()
                    try:
                        status = self.reader_property("PlaybackStatus")
                    except (FileNotFoundError, subprocess.CalledProcessError):
                        status = None
                    if status == "Playing":
                        self.reader_action("Pause")
                    with self.app.snapshot_lock:
                        index = self.app.current
                    self.session.start(index if index is not None else 0)
                    self.notify("state", "Lectura local iniciada.")

    def ask(self, job):
        if self.session.pending is not job or job.cancel.is_set():
            return
        box = tk.Toplevel(self.app.root)
        self.consent = job, box
        box.title("Autorizar una explicación")
        box.transient(self.app.root)
        ttk.Label(box, text=f"Enviar solo el párrafo {job.index + 1} a {job.settings.destination}\n"
                            f"Modelo: {job.settings.model}. El servidor puede reenviarlo a su proveedor.",
                  wraplength=560).pack(padx=12, pady=8)
        excerpt = tk.Text(box, height=8, width=68, wrap="word")
        excerpt.pack(padx=12)
        excerpt.insert("1.0", job.paragraph)
        excerpt.configure(state="disabled")

        def finish(accepted):
            box.destroy()
            self.consent = None
            self.session.authorize(job, accepted)

        box.protocol("WM_DELETE_WINDOW", lambda: finish(False))
        ttk.Button(box, text="Cancelar", command=lambda: finish(False)).pack(side="left", padx=12, pady=8)
        ttk.Button(box, text="Enviar este párrafo", command=lambda: finish(True)).pack(side="right", padx=12)
