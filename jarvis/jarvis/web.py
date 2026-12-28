"""Verbindet die Oberfläche (ui/) mit dem Programm. Nur von diesem PC und nur mit Schlüssel erreichbar."""
import hmac
import json
import mimetypes
import queue
import secrets
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, unquote, urlsplit

UI = Path(__file__).resolve().parent / "ui"
CSP = ("default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; frame-ancestors 'none'; "
       "base-uri 'none'; form-action 'none'")


class Web:
    """on_action(name, wert) kommt aus einem Server-Thread. snapshot() liefert den ganzen aktuellen Stand."""

    def __init__(self, snapshot, on_action):
        self.token = secrets.token_urlsafe(32)
        self.clients, self.lock = set(), threading.Lock()
        web = self

        class Handler(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def _allowed(self, query):
                sent = (parse_qs(query).get("t") or [""])[0]
                return hmac.compare_digest(sent.encode(), web.token.encode())

            def _local(self):
                # Fremde Webseiten, die ihren Namen auf 127.0.0.1 umbiegen, fallen hier heraus
                return self.headers.get("Host") == f"127.0.0.1:{web.port}"

            def do_GET(self):
                url = urlsplit(self.path)
                if not self._local():
                    return self._send(403)
                if url.path == "/events":
                    return self._events() if self._allowed(url.query) else self._send(401)
                file = (UI / (unquote(url.path).lstrip("/") or "index.html")).resolve()
                if not file.is_relative_to(UI) or not file.is_file():
                    return self._send(404)
                kind = {".js": "text/javascript", ".css": "text/css", ".woff2": "font/woff2"}.get(file.suffix)
                self._send(200, file.read_bytes(), kind or mimetypes.guess_type(file.name)[0] or "text/plain")

            def do_POST(self):
                url, size = urlsplit(self.path), int(self.headers.get("Content-Length") or 0)
                if not self._local() or url.path != "/do" or not self._allowed(url.query) or size > 200_000:
                    self.close_connection = True
                    return self._send(403)
                try:
                    message = json.loads(self.rfile.read(size))
                    on_action(str(message["action"]), message.get("value"))
                except (ValueError, KeyError, TypeError) as e:
                    return self._send(400, str(e).encode())
                self._send(200, b"{}", "application/json")

            def _events(self):
                inbox = queue.Queue(400)
                with web.lock:
                    inbox.put(snapshot() | {"type": "snapshot"})
                    web.clients.add(inbox)
                print("Oberfläche verbunden")
                try:
                    self.send_response(200)
                    self.send_header("Content-Type", "text/event-stream")
                    self.send_header("Cache-Control", "no-store")
                    self.send_header("Connection", "close")
                    self.end_headers()
                    self.close_connection = True
                    while True:
                        try:
                            event = inbox.get(timeout=15)
                        except queue.Empty:
                            self.wfile.write(b": da\n\n")
                            self.wfile.flush()
                            continue
                        if event is None:
                            return
                        self.wfile.write(b"data: " + json.dumps(event).encode() + b"\n\n")
                        self.wfile.flush()
                except OSError:  # Fenster zu
                    pass
                finally:
                    print("Oberfläche getrennt")
                    with web.lock:
                        web.clients.discard(inbox)

            def _send(self, code, body=b"", kind="text/plain"):
                self.send_response(code)
                self.send_header("Content-Type", kind + ("; charset=utf-8" if "text" in kind else ""))
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Content-Security-Policy", CSP)
                self.send_header("X-Content-Type-Options", "nosniff")
                self.send_header("Referrer-Policy", "no-referrer")
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, *_):
                pass

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.server.daemon_threads = True
        self.port = self.server.server_port
        self.url = f"http://127.0.0.1:{self.port}/?t={self.token}"
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    def publish(self, **event):
        with self.lock:
            for inbox in list(self.clients):
                try:
                    inbox.put_nowait(event)
                except queue.Full:  # hängt: rauswerfen, die Seite verbindet sich neu
                    self.clients.discard(inbox)
                    inbox.get_nowait()
                    inbox.put_nowait(None)

    def close(self):
        self.publish_end()
        self.server.shutdown()

    def publish_end(self):
        with self.lock:
            for inbox in self.clients:
                try:
                    inbox.put_nowait(None)
                except queue.Full:
                    pass
