"""Ablauf und Verbindung zur Oberfläche, ohne Windows, Mikrofon und Claude."""
import http.client
import json
import time

import pytest

from jarvis import app as module, config
from jarvis.window import NoWindow
from tests.test_jarvis import FakePC


class FakeBrain:
    def __init__(self, *_):
        self.asked, self.reply, self.model = [], "OK", ""

    def ask(self, text, notes=()):
        self.asked.append(text)
        return self.reply() if callable(self.reply) else self.reply

    def warm(self): pass
    def stop(self): pass
    def restart(self): pass
    def cleanup(self): pass


class Pointer:
    enabled = True

    def __init__(self, *_, **__): self.calls = []
    def __getattr__(self, name): return lambda *a, **k: self.calls.append((name, *a))


@pytest.fixture
def app(tmp_path, monkeypatch):
    monkeypatch.setenv("LOCALAPPDATA", str(tmp_path))
    monkeypatch.setattr(module, "Brain", FakeBrain)
    monkeypatch.setattr(module, "Overlay", Pointer)
    monkeypatch.setattr(module.brain, "connected", lambda: True)
    monkeypatch.setattr(module.hotkey, "start", lambda *_: None)
    a = module.App(config.load(), speech=False, window=NoWindow, pc=FakePC())
    yield a
    a.quit()


def wait(check, seconds=5):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        if check():
            return True
        time.sleep(0.02)
    return False


def done(app):
    return wait(lambda: not app.busy)


def request(app, method, path, body=None, host=None):
    c = http.client.HTTPConnection("127.0.0.1", app.web.port, timeout=5)
    c.request(method, path, json.dumps(body) if body is not None else None, {"Host": host} if host else {})
    r = c.getresponse()
    return r.status, r.read()


def test_web_needs_token_and_own_host(app):
    token = app.web.token
    assert request(app, "GET", "/")[0] == 200
    assert request(app, "GET", "/events")[0] == 401
    assert request(app, "POST", "/do?t=falsch", {"action": "quit"})[0] == 403 and not app.closed
    assert request(app, "GET", "/", host="boese.example")[0] == 403
    assert request(app, "POST", f"/do?t={token}", {"action": "quit"}, "boese.example")[0] == 403 and not app.closed
    for path in ("/../app.py", "/%2e%2e/app.py", "/..%2fapp.py", "//etc/passwd"):
        assert request(app, "GET", path)[0] == 404
    assert request(app, "POST", f"/do?t={token}", {"action": "voice", "value": True})[0] == 200
    assert config.load()["vorlesen"]


def test_events_start_with_snapshot(app):
    c = http.client.HTTPConnection("127.0.0.1", app.web.port, timeout=5)
    c.request("GET", f"/events?t={app.web.token}")
    r = c.getresponse()
    first = json.loads(r.readline()[6:])
    assert first["type"] == "snapshot" and first["state"]["state"] == "bereit" and first["question"] is None
    r.readline()
    app.show("Hallo")
    while (event := json.loads(r.readline()[6:]))["type"] != "log":
        r.readline()
    assert event["entry"]["text"] == "Hallo"


def test_does_it_without_talking(app):
    app.submit("Öffne Opera")
    assert done(app) and ("open_app", "Opera") in app.box.pc.done or ("open_app", "opera") in app.box.pc.done
    assert not app.brain.asked and [e["who"] for e in app.log] == ["du", "schritt"]
    app.submit("Räum mal irgendwas auf")
    assert done(app) and app.brain.asked and app.log[-1]["who"] == "schritt"
    app.brain.reply = "Das ging nicht, die Datei fehlt."
    app.submit("Räum mal irgendwas auf")
    assert done(app) and app.log[-1]["who"] == "jarvis"


def test_control_hides_window_shows_pointer_and_asks_once(app):
    seen = []

    def work():
        app.box.call("elemente_lesen", {})
        seen.append(app.window.visible)
        return "OK"
    app.brain.reply = work
    app.submit("Klick da mal drauf")
    assert wait(lambda: app.pending) and app.pending["always"]
    assert app.snapshot()["question"]["text"].startswith("Darf ich")
    app.do("answer", {"id": 999, "ok": True, "always": True})  # Antwort auf eine alte Frage zählt nicht
    assert app.pending
    app.do("answer", {"id": app.pending["id"], "ok": True, "always": True})
    assert done(app) and seen == [False] and wait(lambda: app.window.visible)
    names = [c[0] for c in app.pointer.calls]
    assert "begin" in names and "end" in names and ("set_mouse", 7, 7) in app.box.pc.done
    app.submit("Klick da noch mal drauf")
    assert done(app) and not app.pending and len(seen) == 2 and config.load()["steuern_immer"]


def test_always_never_covers_commands(app):
    app.box.always = True
    results = []

    def work():
        try:
            app.box.call("powershell", {"befehl": "del x", "zweck": "Test"})
        except Exception as e:
            results.append(type(e).__name__)
        return "OK"
    app.brain.reply = work
    app.submit("Lösch mal x")
    assert wait(lambda: app.pending) and not app.pending["always"]
    app.do("answer", {"id": app.pending["id"], "ok": False})
    assert done(app) and results == ["Denied"] and not any(d[0] == "run_powershell" for d in app.box.pc.done)


def test_speech_flow(app):
    app.heard("Das ist nur ein Gespräch.")
    assert not app.busy and app.heard_text and not app.log
    app.heard("Hey Jarvis.")
    assert not app.busy and app._state()["state"] == "hoert"
    app.heard("Fieß das Fenster.")
    assert done(app) and app.log[0]["text"] == "Schließ das Fenster"


def test_model_falls_back(app):
    app.do("model", "irgendwas")
    assert app.cfg["modell"] == "sonnet"
    app.do("model", "opus")
    assert app.brain.model == "opus" and config.load()["modell"] == "opus"
