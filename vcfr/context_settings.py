"""Preferences for local narration and one-paragraph explanations."""

import json
import os
import re
from pathlib import Path
import tempfile
import tkinter as tk
from tkinter import ttk

from .context_ai import DEFAULT_ENDPOINTS, ExplanationError, ExplanationSettings


LOCALES = {"es": "es", "en": "en-us", "fr": "fr-fr", "pt": "pt-br"}
MODES = {
    "omit": "Omitir notas",
    "inline": "Leer al encontrar la referencia",
    "end": "Leer al final del párrafo",
}
AI_FIELDS = ("provider", "endpoint", "model", "language", "depth", "api_key_env", "timeout")
VOICE_FIELDS = ("primary_voice", "secondary_voice", "mode")


def read_context(config, language="es"):
    """Supply defaults for pre-existing configurations without writing to disk."""
    language = language if language in LOCALES else "es"
    voice = LOCALES[language]
    provider = config.get("assistant_provider", "lmstudio")
    if provider not in ("lmstudio", "ollama"):
        provider = "lmstudio"
    endpoint = config.get(provider + "_url", DEFAULT_ENDPOINTS[provider]).rstrip("/")
    if not endpoint.endswith("/v1"):
        endpoint += "/v1"
    prefs = {
        "primary_voice": voice, "secondary_voice": voice + "+f3", "mode": "omit",
        "provider": provider, "endpoint": endpoint,
        "model": config.get("model") or "liquid/lfm2.5-1.2b",
        "language": language, "depth": "normal", "api_key_env": "", "timeout": 30,
    }
    saved = config.get("contextual_reading", {})
    if not isinstance(saved, dict):
        raise ValueError("La sección contextual_reading de la configuración debe ser un objeto.")
    prefs.update({key: saved[key] for key in prefs if key in saved})
    # A sparse JSON configuration may specify just a provider and model.
    if "provider" in saved and "endpoint" not in saved and saved["provider"] != provider:
        prefs["endpoint"] = DEFAULT_ENDPOINTS.get(saved["provider"], "")
    return prefs


def ai_options(settings):
    return {key: settings[key] for key in AI_FIELDS}


def checked_settings(settings):
    result = {key: settings[key] for key in (*VOICE_FIELDS, *AI_FIELDS)}
    for name in ("primary_voice", "secondary_voice"):
        voice = result[name].strip()
        if not re.fullmatch(r"[\w][\w.+-]{0,79}", voice, re.ASCII):
            raise ValueError("Introduce un identificador de voz eSpeak NG, por ejemplo es o es+f3.")
        result[name] = voice
    if result["primary_voice"].casefold() == result["secondary_voice"].casefold():
        raise ValueError("Elige voces distintas para el texto principal y para las notas.")
    if result["mode"] not in MODES:
        raise ValueError("Elige uno de los tres modos de lectura.")
    for key in AI_FIELDS:
        if key != "timeout":
            result[key] = result[key].strip()
    try:
        result["timeout"] = int(str(result["timeout"]).strip())
    except ValueError:
        raise ValueError("Indica el tiempo de espera en segundos enteros.") from None
    try:
        ExplanationSettings(**ai_options(result))
    except ExplanationError as error:
        raise ValueError(str(error)) from None
    return result


def store_context(path, settings):
    """Merge only the known settings. No secrets or consent state are serialized."""
    prefs = checked_settings(settings)
    path = Path(path)
    config = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
    config["contextual_reading"] = prefs
    path.parent.mkdir(parents=True, exist_ok=True)
    temp_path = None
    try:
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent,
                                         delete=False) as pending:
            temp_path = Path(pending.name)
            json.dump(config, pending, indent=2, ensure_ascii=False)
            pending.write("\n")
        os.replace(temp_path, path)
    finally:
        if temp_path:
            temp_path.unlink(missing_ok=True)
    return config


class ContextSettingsDialog(tk.Toplevel):
    """on_save runs on the Tk thread and receives validated preferences."""

    def __init__(self, parent, settings, on_save, *, focus_voice=False):
        super().__init__(parent)
        self.title("Voces y explicación del párrafo")
        self.transient(parent)
        self.resizable(True, False)
        self.on_save = on_save
        self.fields = {key: tk.StringVar(self, value=value) for key, value in settings.items()}
        self.fields["mode"].set(MODES.get(settings["mode"], settings["mode"]))
        frame = ttk.Frame(self, padding=14)
        frame.pack(fill="both", expand=True)
        frame.columnconfigure(1, weight=1)

        voices = sorted({voice + variant for voice in LOCALES.values()
                         for variant in ("", "+f3", "+m3")} |
                        {settings["primary_voice"], settings["secondary_voice"]})
        rows = [
            ("primary_voice", "Voz del texto (eSpeak NG)", voices, "normal"),
            ("secondary_voice", "Voz de notas y explicaciones", voices, "normal"),
            ("mode", "Lectura de notas", tuple(MODES.values()), "readonly"),
            ("provider", "Proveedor de IA", tuple(DEFAULT_ENDPOINTS), "readonly"),
            ("endpoint", "URL base del servicio", None, "normal"),
            ("model", "Modelo instalado o publicado", None, "normal"),
            ("language", "Idioma de la explicación", tuple(LOCALES), "readonly"),
            ("depth", "Profundidad", ("breve", "normal", "detallada"), "readonly"),
            ("api_key_env", "Nombre de variable de entorno de la clave", None, "normal"),
            ("timeout", "Tiempo máximo (segundos)", None, "normal"),
        ]
        self.controls = {}
        for row, (key, label, choices, state) in enumerate(rows):
            ttk.Label(frame, text=label).grid(row=row, column=0, sticky="w", pady=3, padx=(0, 10))
            if choices:
                control = ttk.Combobox(frame, values=choices, state=state,
                                       textvariable=self.fields[key], width=36)
            else:
                control = ttk.Entry(frame, textvariable=self.fields[key], width=38)
            control.grid(row=row, column=1, sticky="ew", pady=3)
            self.controls[key] = control
        self.controls["provider"].bind("<<ComboboxSelected>>", self.change_provider)
        self.error = tk.StringVar(self)
        ttk.Label(frame, textvariable=self.error, wraplength=515).grid(
            row=len(rows), column=0, columnspan=2, sticky="w")
        buttons = ttk.Frame(frame)
        buttons.grid(row=len(rows) + 1, column=0, columnspan=2, sticky="e", pady=(8, 0))
        ttk.Button(buttons, text="Cancelar", command=self.destroy).pack(side="left")
        ttk.Button(buttons, text="Guardar", command=self.save).pack(side="left", padx=(6, 0))
        self.bind("<Escape>", lambda event: self.destroy())
        self.controls["secondary_voice" if focus_voice else "primary_voice"].focus_set()

    def change_provider(self, event=None):
        provider = self.fields["provider"].get()
        self.fields["endpoint"].set(DEFAULT_ENDPOINTS[provider])
        self.fields["api_key_env"].set("OPENROUTER_API_KEY" if provider == "openrouter" else "")
        self.fields["model"].set("")
        self.controls["endpoint" if not DEFAULT_ENDPOINTS[provider] else "model"].focus_set()

    def save(self):
        values = {key: var.get() for key, var in self.fields.items()}
        values["mode"] = next((k for k, label in MODES.items() if label == values["mode"]), "")
        try:
            self.on_save(checked_settings(values))
        except (ValueError, OSError) as exc:
            self.error.set(str(exc))
            return
        self.destroy()
