"""Offline HTTP integration tests. No provider, model, API key or book is required."""
from dataclasses import replace
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import socket
import threading
import time
import unittest
from unittest.mock import patch

from .context_ai import ExplanationCancelled, ExplanationError, ExplanationSettings, explain_paragraph


class Server(ThreadingHTTPServer):
    daemon_threads = True


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_POST(self):
        server = self.server
        server.payloads.append(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
        server.headers_seen.append(self.headers.get("Authorization"))
        server.paths.append(self.path)
        server.received.set()
        if server.stall:
            server.release.wait(6)
        self.send_response(server.status)
        self.send_header("Location", "/should-never-receive-content")
        self.end_headers()
        try:
            self.wfile.write(server.body)
        except (BrokenPipeError, ConnectionResetError):
            pass


class ExplanationClientTests(unittest.TestCase):
    def setUp(self):
        server = self.server = Server(("127.0.0.1", 0), Handler)
        server.payloads, server.paths, server.headers_seen = [], [], []
        server.received, server.release = threading.Event(), threading.Event()
        server.status, server.stall = 200, False
        server.body = json.dumps({"choices": [{"message": {"content": "Explicación."}}]}).encode()
        thread = threading.Thread(target=server.serve_forever, kwargs={"poll_interval": 0.02})
        thread.start()
        self.addCleanup(server.server_close)
        self.addCleanup(thread.join)
        self.addCleanup(server.shutdown)
        self.addCleanup(server.release.set)
        self.base = ExplanationSettings(endpoint=f"http://127.0.0.1:{server.server_port}/v1", model="demo")
        self.cancel = threading.Event()

    def test_exact_paragraph_and_selected_model_depth_language(self):
        settings = replace(self.base, api_key_env="VCFR_FAKE_TEST_KEY", language="pt", depth="detallada")
        text = " «Árboles y nubes».\nUn segundo renglón. "
        with patch.dict(os.environ, {"VCFR_FAKE_TEST_KEY": "synthetic-only", "http_proxy": "http://127.0.0.1:9", "no_proxy": ""}):
            self.assertEqual(explain_paragraph(text, settings, self.cancel), "Explicación.")
        self.assertEqual(self.server.paths, ["/v1/chat/completions"])
        self.assertEqual(self.server.headers_seen, ["Bearer synthetic-only"])
        payload, = self.server.payloads
        system, user = payload["messages"]
        self.assertEqual(user, {"role": "user", "content": text})
        self.assertEqual(system["role"], "system")
        self.assertIn("portugués", system["content"])
        self.assertIn("matices", system["content"])
        self.assertEqual(payload["model"], "demo")

    def test_relay_consent_for_exact_destination(self):
        settings = replace(self.base, provider="hermes")
        for consent in (None, settings.destination + "/other"):
            with self.assertRaisesRegex(ExplanationError, "Autoriza"):
                explain_paragraph("privado", settings, self.cancel, approved_destination=consent)
        self.assertFalse(self.server.received.is_set())
        explain_paragraph("consentido", settings, self.cancel, approved_destination=settings.destination)
        with self.assertRaisesRegex(ExplanationError, "Autoriza"):
            explain_paragraph("otro", settings, self.cancel)
        self.assertEqual(len(self.server.paths), 1)

    def test_secrets_errors_and_redirects_do_not_propagate(self):
        self.server.status = 307
        self.server.body = b"DO NOT EXPOSE"
        with self.assertRaisesRegex(ExplanationError, "^El proveedor devolvió HTTP 307"):
            explain_paragraph("privado", self.base, self.cancel)
        self.assertEqual(len(self.server.paths), 1)
        self.server.status = 200
        with self.assertRaisesRegex(ExplanationError, "respuesta.*válida"):
            explain_paragraph("privado", self.base, self.cancel)

    def test_missing_env_key(self):
        settings = replace(self.base, api_key_env="VCFR_TEST_NONEXISTENT_KEY")
        with self.assertRaisesRegex(ExplanationError, "variable de entorno"):
            explain_paragraph("privado", settings, self.cancel)
        self.assertFalse(self.server.received.is_set())

    def test_invalid_urls_and_settings(self):
        for endpoint in ("http://remote.example", "https://user:pass@example.org", "https://a.b/path?key=bad",
                         "ftp://127.0.0.1", "http://127.0.0.1:not-a-port", "https://ok.example\\@oops"):
            with self.subTest(endpoint=endpoint), self.assertRaises(ExplanationError):
                replace(self.base, endpoint=endpoint)
        with self.assertRaises(ExplanationError):
            replace(self.base, provider="openrouter", endpoint="https://another.example/api/v1")
        with self.assertRaises(ExplanationError):
            replace(self.base, timeout=float("nan"))
        self.assertTrue(replace(self.base, endpoint="https://remote.example/v1").is_external)
        self.assertFalse(self.base.is_external)
        self.assertTrue(replace(self.base, provider="compatible").is_external)

    def test_cloud_model_and_provider_credentials(self):
        for model in ("gpt-oss:120b-cloud", "kimi-k2.5:cloud"):
            settings = replace(self.base, provider="ollama", model=model)
            with self.assertRaisesRegex(ExplanationError, "Autoriza"):
                explain_paragraph("privado", settings, self.cancel)
        self.assertFalse(self.server.received.is_set())
        with self.assertRaisesRegex(ExplanationError, "OpenRouter"):
            replace(self.base, provider="compatible", api_key_env="OPENROUTER_API_KEY")

    def test_connection_refused_is_reported_without_body_or_key(self):
        # A bound socket without listen() reserves a closed, unused loopback port.
        with socket.socket() as port:
            port.bind(("127.0.0.1", 0))
            settings = replace(self.base, endpoint=f"http://127.0.0.1:{port.getsockname()[1]}")
            with self.assertRaisesRegex(ExplanationError, "^No se pudo conectar con el proveedor configurado.$"):
                explain_paragraph("contenido privado", settings, self.cancel)

    def test_default_endpoints(self):
        base = ExplanationSettings(model="demo")
        self.assertEqual(base.destination, "http://127.0.0.1:1234/v1/chat/completions")
        self.assertEqual(replace(base, provider="ollama").destination, "http://127.0.0.1:11434/v1/chat/completions")
        self.assertEqual(replace(base, provider="openrouter").destination, "https://openrouter.ai/api/v1/chat/completions")

    def test_cancel_before_send_or_during_stalled_response(self):
        self.cancel.set()
        with self.assertRaises(ExplanationCancelled):
            explain_paragraph("privado", self.base, self.cancel)
        self.assertFalse(self.server.received.is_set())
        self.cancel.clear()
        self.server.stall = True
        def cancel_on_request():
            self.server.received.wait(4)
            self.cancel.set()
        worker = threading.Thread(target=cancel_on_request)
        worker.start()
        start = time.monotonic()
        try:
            with self.assertRaises(ExplanationCancelled):
                explain_paragraph("privado", self.base, self.cancel)
            self.assertLess(time.monotonic() - start, 4)
            self.assertTrue(self.server.received.is_set())
        finally:
            worker.join()

    def test_time_budget_covers_stalled_response(self):
        self.server.stall = True
        start = time.monotonic()
        with self.assertRaisesRegex(ExplanationError, "tiempo"):
            explain_paragraph("privado", replace(self.base, timeout=1), self.cancel)
        self.assertLess(time.monotonic() - start, 4)
