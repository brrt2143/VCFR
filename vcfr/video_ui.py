"""Tk interface for local video transcription and timestamped notes."""

from __future__ import annotations

import pathlib
import queue
import tkinter as tk
from tkinter import filedialog, messagebox, simpledialog, ttk

from .video_notes import LANGUAGES, MODEL_SIZES, TranscriptWorkspace, VideoNotesError, format_timestamp


class VideoNotesWindow:
    def __init__(self, app, workspace: TranscriptWorkspace, note_path: pathlib.Path):
        self.displayed_result = None
        self.app = app
        self.workspace = workspace
        self.note_path = pathlib.Path(note_path)
        self.top = tk.Toplevel(app.root)
        self.top.title("VCFR · Transcripción de video")
        self.top.geometry("900x680")
        self.top.minsize(700, 500)
        self.events = queue.Queue()
        self.source = tk.StringVar()
        self.model_folder = app.whisper_folder
        self.model = tk.StringVar(value="carpeta" if self.model_folder else "base")
        self.language = tk.StringVar(value="auto")
        self.status = tk.StringVar(value="El audio se procesa localmente. Elige un archivo o enlace público.")
        self.top.configure(bg="#0b1220")
        frame = ttk.Frame(self.top, padding=18)
        frame.pack(fill="both", expand=True)
        ttk.Label(frame, text="Transcribe y guarda por fragmentos", font=("DejaVu Sans", 16, "bold")).pack(anchor="w")
        ttk.Label(frame, text="Archivos locales o enlaces públicos compatibles con yt-dlp. No se omite DRM ni acceso privado.", wraplength=850).pack(anchor="w", pady=(4, 12))

        source_row = ttk.Frame(frame)
        source_row.pack(fill="x", pady=4)
        ttk.Entry(source_row, textvariable=self.source).pack(side="left", fill="x", expand=True)
        ttk.Button(source_row, text="Elegir archivo…", command=self.browse).pack(side="left", padx=(8, 0))
        options = ttk.Frame(frame)
        options.pack(fill="x", pady=6)
        ttk.Label(options, text="Modelo local").pack(side="left")
        self.model_box = ttk.Combobox(options, textvariable=self.model, values=(*MODEL_SIZES, "carpeta") if self.model_folder else MODEL_SIZES, state="readonly", width=12)
        self.model_box.pack(side="left", padx=(6, 18))
        ttk.Button(options, text="Carpeta local…", command=self.choose_model).pack(side="left")
        ttk.Label(options, text="Idioma").pack(side="left")
        ttk.Combobox(options, textvariable=self.language, values=sorted(LANGUAGES), state="readonly", width=12).pack(side="left", padx=6)
        self.source.trace_add("write", lambda *_: self.workspace.set_source(self.source.get()))
        self.model.trace_add("write", lambda *_: self.configure_workspace())
        self.language.trace_add("write", lambda *_: self.configure_workspace())
        self.start_button = ttk.Button(options, text="Transcribir", command=self.start, style="Accent.TButton")
        self.start_button.pack(side="right")

        menu_bar = tk.Menu(self.top)
        self.transcript_menu = tk.Menu(menu_bar, tearoff=False)
        self.transcript_menu.add_command(label="Exportar subtítulos SRT…", command=self.export_subtitles)
        self.last_query = ""
        self.transcript_menu.add_command(label="Buscar texto…", command=self.search_text)
        self.transcript_menu.add_command(label="Buscar siguiente", command=self.find_next)
        self.transcript_menu.add_command(label="Ir al tiempo…", command=self.jump_to_time)
        self.transcript_menu.add_separator()
        self.transcript_menu.add_command(label="Marcar o desmarcar fragmento", command=self.toggle_bookmark)
        self.transcript_menu.add_command(label="Ir al siguiente marcador", command=self.next_bookmark)
        menu_bar.add_cascade(label="Transcripción", menu=self.transcript_menu)
        self.top.configure(menu=menu_bar)

        self.listing = ttk.Treeview(frame, columns=("time", "text"), show="headings", selectmode="browse")
        self.listing.heading("time", text="Tiempo")
        self.listing.heading("text", text="Transcripción")
        self.listing.column("time", width=95, stretch=False)
        self.listing.column("text", width=680, stretch=True)
        self.listing.pack(fill="both", expand=True, pady=(8, 6))
        self.listing.bind("<<TreeviewSelect>>", self.on_select)
        nav = ttk.Frame(frame)
        nav.pack(fill="x", pady=4)
        ttk.Button(nav, text="Crear tarjeta", command=self.video_card).pack(side="left")
        ttk.Button(nav, text="Escuchar", command=self.listen).pack(side="left")
        ttk.Button(nav, text="Historial…", command=self.history_dialog).pack(side="left", padx=4)
        ttk.Button(nav, text="← Anterior", command=lambda: self.move(-1)).pack(side="left")
        ttk.Button(nav, text="Siguiente →", command=lambda: self.move(1)).pack(side="left", padx=6)
        ttk.Button(nav, text="Guardar fragmento actual", command=self.save).pack(side="right")
        ttk.Label(frame, textvariable=self.status, wraplength=850).pack(anchor="w", pady=(8, 0))
        ttk.Label(frame, text="Voz: «transcribe video», «siguiente fragmento», «guarda este fragmento», «guarda el fragmento anterior».", wraplength=850).pack(anchor="w", pady=(5, 0))
        self.workspace.subscribe(lambda event, value: self.events.put((event, value)))
        self.top.protocol("WM_DELETE_WINDOW", self.top.withdraw)
        self.configure_workspace()
        self.top.after(100, self.poll)

    def exists(self):
        try:
            return bool(self.top.winfo_exists())
        except tk.TclError:
            return False

    def show(self):
        self.top.deiconify()
        self.top.lift()
        self.refresh()

    def choose_model(self):
        folder = filedialog.askdirectory(parent=self.top, title="Modelo de faster-whisper")
        if not folder:
            return
        if not (pathlib.Path(folder) / "model.bin").is_file():
            messagebox.showerror("Modelo local", "La carpeta debe contener model.bin.", parent=self.top)
            return
        self.model_folder = folder
        self.app.set_whisper_folder(folder)
        self.model_box.configure(values=(*MODEL_SIZES, "carpeta"))
        self.model.set("carpeta")

    def history_dialog(self):
        from sqlite3 import Error
        try:
            sessions = self.workspace.history.recent()
        except (OSError, Error) as exc:
            messagebox.showerror("Historial", str(exc), parent=self.top)
            return
        if not sessions:
            self.status.set("Todavía no hay transcripciones guardadas.")
            return
        dialog = tk.Toplevel(self.top)
        dialog.title("Reabrir transcripción")
        choices = tk.Listbox(dialog, width=60)
        choices.pack(fill="both", expand=True)
        for number, title in sessions:
            choices.insert("end", f"{title}  ·  #{number}")

        def reopen():
            if not choices.curselection():
                return
            try:
                result = self.workspace.reopen(sessions[choices.curselection()[0]][0])
            except (VideoNotesError, ValueError, Error, OSError) as exc:
                messagebox.showerror("Historial", str(exc), parent=dialog)
                return
            self.source.set(result.source)
            self.refresh()
            dialog.destroy()

        ttk.Button(dialog, text="Reabrir", command=reopen).pack()
        choices.bind("<Double-1>", lambda event: reopen())

    def browse(self):
        path = filedialog.askopenfilename(
            parent=self.top,
            title="Elige un archivo de audio o video",
            filetypes=[("Audio y video", "*.aac *.aiff *.avi *.flac *.m4a *.mka *.mkv *.mov *.mp3 *.mp4 *.oga *.ogg *.opus *.wav *.webm *.wma"), ("Todos los archivos", "*.*")],
        )
        if path:
            self.source.set(path)
            self.workspace.set_source(path)

    def start(self):
        try:
            self.workspace.set_source(self.source.get())
            self.workspace.configure(self.model_folder if self.model.get() == "carpeta" else self.model.get(), self.language.get())
            self.workspace.start()
        except VideoNotesError as error:
            messagebox.showerror("No se pudo iniciar", str(error), parent=self.top)

    def configure_workspace(self):
        try:
            self.workspace.configure(self.model_folder if self.model.get() == "carpeta" else self.model.get(), self.language.get())
        except VideoNotesError:
            pass

    def on_select(self, _event=None):
        selection = self.listing.selection()
        if selection:
            try:
                self.workspace.select(int(selection[0]))
            except (ValueError, VideoNotesError):
                pass

    def move(self, delta):
        try:
            self.workspace.move(delta)
            result, index, _, _ = self.workspace.snapshot()
            if result:
                self.listing.selection_set(str(index))
                self.listing.see(str(index))
        except VideoNotesError as error:
            self.status.set(str(error))

    def select_segment(self, segment):
        result, index, _, _ = self.workspace.snapshot()
        if result:
            self.listing.selection_set(str(index))
            self.listing.see(str(index))
            self.status.set(f"Seleccionado {format_timestamp(segment.start)} · {segment.text}")

    def video_card(self):
        from .card_ui import review_card
        from .video_notes import safe_source_label, youtube_timestamp_url
        result, index, _, _ = self.workspace.snapshot()
        if not result:
            self.status.set("Selecciona un fragmento transcrito.")
            return
        part = result.segments[index]
        reference = youtube_timestamp_url(result.source, part.start) or safe_source_label(result.source)
        review_card(self.top, part.text, f"{result.title} · {format_timestamp(part.start)} · {reference}")

    def toggle_bookmark(self):
        from sqlite3 import Error

        result, index, _, _ = self.workspace.snapshot()
        if not result or not result.segments or self.workspace.session_id is None:
            self.status.set("Primero abre una transcripción guardada en el historial.")
            return
        try:
            added = self.workspace.history.toggle_bookmark(self.workspace.session_id, index)
        except (OSError, Error) as exc:
            self.status.set(str(exc))
            return
        self.status.set("Marcador guardado." if added else "Marcador eliminado.")

    def next_bookmark(self):
        from sqlite3 import Error

        result, index, _, _ = self.workspace.snapshot()
        if not result or self.workspace.session_id is None:
            self.status.set("Primero abre una transcripción guardada en el historial.")
            return
        try:
            marks = self.workspace.history.bookmarks(self.workspace.session_id)
            if not marks:
                self.status.set("Esta transcripción todavía no tiene marcadores.")
                return
            target = next((mark for mark in marks if mark > index), marks[0])
            self.select_segment(self.workspace.select(target))
        except (OSError, Error, VideoNotesError) as exc:
            self.status.set(str(exc))

    def jump_to_time(self):
        from .time_navigation import segment_at_time

        result, _, _, _ = self.workspace.snapshot()
        if not result or not result.segments:
            self.status.set("Primero abre una transcripción.")
            return
        value = simpledialog.askstring("Ir al tiempo", "Segundos, MM:SS o HH:MM:SS:", parent=self.top)
        if value is None:
            return
        try:
            index = segment_at_time(result.segments, value)
            self.select_segment(self.workspace.select(index))
        except (ValueError, VideoNotesError) as exc:
            self.status.set(str(exc))

    def search_text(self):
        query = simpledialog.askstring("Buscar texto", "Texto del fragmento:",
                                       initialvalue=self.last_query, parent=self.top)
        if query and query.strip():
            self.last_query = query.strip()
            self.find_next()

    def find_next(self):
        from .segment_search import find_next

        if not self.last_query:
            self.search_text()
            return
        result, current, _, _ = self.workspace.snapshot()
        if not result:
            self.status.set("Primero abre una transcripción.")
            return
        index = find_next(result.segments, current, self.last_query)
        if index is None:
            self.status.set(f"Sin coincidencias para «{self.last_query}».")
            return
        self.select_segment(self.workspace.select(index))

    def export_subtitles(self):
        from .subtitles import render_srt

        result, _, _, _ = self.workspace.snapshot()
        subtitles = render_srt(result.segments) if result else ""
        if not subtitles:
            self.status.set("Primero abre una transcripción con texto.")
            return
        path = filedialog.asksaveasfilename(parent=self.top, defaultextension=".srt",
                                            filetypes=[("Subtítulos SubRip", "*.srt")])
        if path:
            try:
                pathlib.Path(path).write_text(subtitles, encoding="utf-8")
                self.status.set(f"Subtítulos guardados en {path}")
            except OSError as error:
                messagebox.showerror("Exportar subtítulos", str(error), parent=self.top)

    def listen(self):
        try:
            self.workspace.play_current()
        except VideoNotesError as error:
            self.status.set(str(error))

    def save(self):
        self.workspace.set_source(self.source.get())
        try:
            added = self.workspace.save_current(self.note_path, self.note_path.parent / "backups")
            self.status.set("Fragmento guardado en " + str(self.note_path) if added else "Ese fragmento ya estaba en la nota.")
        except (VideoNotesError, OSError) as error:
            messagebox.showerror("No se pudo guardar", str(error), parent=self.top)

    def refresh(self):
        result, index, _, busy = self.workspace.snapshot()
        if busy:
            self.start_button.state(["disabled"])
        else:
            self.start_button.state(["!disabled"])
        if result:
            if result is not self.displayed_result:
                self.displayed_result = result
                self.listing.delete(*self.listing.get_children())
                for number, segment in enumerate(result.segments):
                    self.listing.insert("", "end", iid=str(number), values=(format_timestamp(segment.start), segment.text))
            if result.segments:
                self.listing.selection_set(str(index))
                self.listing.see(str(index))

    def poll(self):
        if not self.exists():
            return
        try:
            while True:
                event, value = self.events.get_nowait()
                if event == "started":
                    self.status.set("Transcribiendo… la primera ejecución puede descargar el modelo local elegido.")
                elif event == "complete":
                    self.status.set(f"Listo · {len(value.segments)} fragmentos · idioma detectado: {value.language or 'no identificado'} · fuente: {value.title}")
                    self.refresh()
                elif event == "error":
                    self.status.set("No se completó la transcripción: " + str(value))
                    self.refresh()
        except queue.Empty:
            pass
        self.top.after(120, self.poll)
