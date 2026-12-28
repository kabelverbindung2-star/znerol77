"""Kleiner MCP-Server: darüber ruft Claude die Werkzeuge auf. Nur von diesem PC und nur mit Schlüssel erreichbar."""
import hmac
import json
import secrets
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from .tools import SPECS, Toolbox


def handle(message: dict, box: Toolbox):
    method, params = message.get("method"), message.get("params") or {}
    if "id" not in message:
        return None
    if method == "initialize":
        result = {"protocolVersion": params.get("protocolVersion", "2025-06-18"),
                  "capabilities": {"tools": {}}, "serverInfo": {"name": "jarvis-pc", "version": "1.0"}}
    elif method == "ping":
        result = {}
    elif method == "tools/list":
        result = {"tools": SPECS}
    elif method == "tools/call":
        try:
            result = {"content": box.call(params["name"], params.get("arguments") or {})}
        except Exception as e:
            result = {"content": [{"type": "text", "text": f"{type(e).__name__}: {e}"}], "isError": True}
    else:
        return {"jsonrpc": "2.0", "id": message["id"], "error": {"code": -32601, "message": "Unbekannte Methode"}}
    return {"jsonrpc": "2.0", "id": message["id"], "result": result}


def serve(box: Toolbox):
    """Startet den Server und liefert (server, mcp-konfiguration)."""
    token = secrets.token_urlsafe(32)

    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            sent = self.headers.get("Authorization", "")
            if not hmac.compare_digest(sent.encode(), f"Bearer {token}".encode()):
                return self._send(401)
            try:
                message = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))))
            except ValueError:
                return self._send(400)
            answer = handle(message, box) if isinstance(message, dict) else None
            self._send(200 if answer else 202, answer)

        def do_GET(self):
            self._send(405)

        do_DELETE = do_GET

        def _send(self, code, body=None):
            data = json.dumps(body).encode() if body else b""
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def log_message(self, *_):
            pass

    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server, {"mcpServers": {"pc": {
        "type": "http", "url": f"http://127.0.0.1:{server.server_port}/mcp",
        "headers": {"Authorization": f"Bearer {token}"}}}}
