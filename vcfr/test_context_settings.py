import json
import tempfile
import unittest
import tkinter as tk
from unittest.mock import Mock
from pathlib import Path

from .context_settings import (ContextSettingsDialog, MODES, ai_options,
                               checked_settings, read_context, store_context)


class PreferencesTests(unittest.TestCase):
    def test_legacy_config_seeds_local_provider_without_mutating_existing_settings(self):
        config = {"model": "prueba", "assistant_provider": "ollama",
                  "ollama_url": "http://127.0.0.1:9000"}
        prefs = read_context(config, "pt")
        self.assertEqual(prefs["primary_voice"], "pt-br")
        self.assertEqual(prefs["secondary_voice"], "pt-br+f3")
        self.assertEqual(prefs["mode"], "omit")
        self.assertEqual(prefs["language"], "pt")
        self.assertEqual(prefs["endpoint"], "http://127.0.0.1:9000/v1")
        self.assertNotIn("contextual_reading", config)

    def test_provider_override_in_sparse_config_does_not_reuse_other_servers(self):
        prefs = read_context({"contextual_reading": {"provider": "openrouter"}})
        self.assertEqual(prefs["endpoint"], "https://openrouter.ai/api/v1")
        self.assertNotIn("mode", ai_options(prefs))

    def test_invalid_settings_leave_previous_configuration_intact(self):
        with tempfile.TemporaryDirectory() as folder:
            name = Path(folder) / "config.json"
            name.write_text('{"wake_phrase": "lector"}')
            for override in ({"primary_voice": "es+f3"}, {"mode": "auto"}, {"timeout": 0},
                             {"api_key_env": "this-is-a-token"}, {"timeout": "1.5"}):
                with self.subTest(override=override), self.assertRaises(ValueError):
                    store_context(name, {**read_context({}), **override})
                self.assertEqual(name.read_text(), '{"wake_phrase": "lector"}')

    def test_saves_selected_settings_and_only_the_environment_variable_name(self):
        with tempfile.TemporaryDirectory() as folder:
            name = Path(folder) / "config.json"
            name.write_text('{"wake_phrase":"lector"}')
            prefs = read_context({})
            prefs.update(primary_voice="fr", secondary_voice="fr+m3", mode="end",
                         api_key_env="VCFR_API_KEY", language="fr", depth="detallada",
                         api_key="not-to-be-saved", consent=True)
            stored = store_context(name, prefs)
            self.assertEqual(stored["wake_phrase"], "lector")
            self.assertNotIn("not-to-be-saved", name.read_text())
            self.assertNotIn("consent", name.read_text())
            self.assertEqual(stored, json.loads(name.read_text()))
            self.assertEqual(read_context(stored), checked_settings(prefs))


class DialogCallbackTests(unittest.TestCase):
    def setUp(self):
        # Exercise Tk's real variables without requiring a display or a sound device.
        interp = tk.Tcl()
        self.dialog = ContextSettingsDialog.__new__(ContextSettingsDialog)
        self.dialog.fields = {k: tk.StringVar(interp, value=v)
                              for k, v in read_context({}).items()}
        self.dialog.error = tk.StringVar(interp)
        self.dialog.controls = {"endpoint": Mock(), "model": Mock()}
        self.dialog.on_save = Mock()
        self.dialog.destroy = Mock()

    def test_switching_provider_clears_previous_model_and_secret_variable(self):
        self.dialog.fields["api_key_env"].set("OLD_KEY")
        self.dialog.fields["provider"].set("hermes")
        self.dialog.change_provider()
        for key in ("endpoint", "model", "api_key_env"):
            self.assertEqual(self.dialog.fields[key].get(), "")

    def test_displayed_mode_round_trips_and_duplicate_voice_can_be_corrected(self):
        self.dialog.fields["mode"].set(MODES["inline"])
        self.dialog.fields["secondary_voice"].set("es")
        self.dialog.save()
        self.dialog.on_save.assert_not_called()
        self.dialog.destroy.assert_not_called()
        self.assertIn("voces distintas", self.dialog.error.get())
        self.dialog.fields["secondary_voice"].set("es+f3")
        self.dialog.save()
        self.assertEqual(self.dialog.on_save.call_args.args[0]["mode"], "inline")
        self.dialog.destroy.assert_called_once()
