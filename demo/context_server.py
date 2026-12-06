"""Servidor de demostración: respuesta fija en el protocolo de chat compatible."""
import argparse
from http.server import BaseHTTPRequestHandler, HTTPServer
import json


DEMO_MODEL = "demo-contextual"
DEMO_REPLY = "Esta es la respuesta fija de prueba. La segunda voz está leyendo la explicación."


class DemoChat(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path != "/v1/chat/completions":
            self.send_error(404)
            return
        try:
            size = int(self.headers["Content-Length"])
            if not 0 < size <= 128_000:
                raise ValueError
            request = json.loads(self.rfile.read(size))
            if request["model"] != DEMO_MODEL:
                raise ValueError
            if [item["role"] for item in request["messages"]] != ["system", "user"]:
                raise ValueError
        except (KeyError, TypeError, ValueError):
            self.send_error(400, "Se esperaba un turno de chat para demo-contextual")
            return
        if self.server.on_request:
            self.server.on_request(request)
        payload = json.dumps({"choices": [{"message": {"content": DEMO_REPLY}}]}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

    def log_message(self, *args):
        # No conservar el libro ni las cabeceras de las peticiones de la demo.
        pass


class DemoServer(HTTPServer):
    def __init__(self, port=0, on_request=None):
        self.on_request = on_request
        super().__init__(("127.0.0.1", port), DemoChat)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=0)
    args = parser.parse_args()
    with DemoServer(args.port) as server:
        print(f"Endpoint: http://127.0.0.1:{server.server_port}/v1", flush=True)
        print(f"Modelo: {DEMO_MODEL}. Ctrl+C para cerrar.", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
