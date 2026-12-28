import json
import threading
import urllib.error
import urllib.request

import pytest

from jarvis import desktop
from jarvis.mcp_server import serve
from jarvis.quick import quick
from jarvis.speech import speakable, split_wake, yes_no
from jarvis.tools import SPECS, Denied, Toolbox

APPS = [{"Name": n, "AppID": n} for n in
        ["Opera GX-Browser", "Opera deinstallieren", "Editor", "Minecraft Launcher", "Discord", "Spotify"]]


class FakePC:
    def __init__(self, exe="notepad.exe", pid=1):
        self.exe, self.pid, self.done = exe, pid, []

    def __getattr__(self, name):
        return lambda *a: self.done.append((name, *a)) or "ok"

    def foreground(self): return self.pid, self.exe
    def owner_at(self, x, y): return self.pid
    def to_screen(self, x, y): return x, y
    def screenshot(self): return "x", 1, 1
    def find_window(self, name): return 5, "Titel"


def box(answers=(), **kw):
    pc, asked, answers = FakePC(**kw), [], list(answers)
    b = Toolbox(lambda q, d="": asked.append((q, d)) or (answers.pop(0) if answers else False), pc)
    return b, pc, asked


@pytest.mark.parametrize("heard,command", [
    ("Hi Javis, öffne Opera.", "öffne Opera."), ("Hey Jarvis.", ""), ("Yavis, stop.", "stop."),
    ("Hayabis, öffne Opera.", "öffne Opera."), ("Hi Jarvis. Öffne den Editor.", "Öffne den Editor.")])
def test_wake(heard, command):
    assert split_wake(heard) == (True, command)


@pytest.mark.parametrize("heard", ["Der Service ist gut.", "Hey Jannis, komm mal her.", "Ja, das ist gut.",
                                   "Ich habe Jarvis im Film gesehen."])
def test_no_wake(heard):
    assert not split_wake(heard)[0]


def test_yes_no():
    assert yes_no("Ja, erlauben.") is True
    assert yes_no("Nicht erlauben!") is False
    assert yes_no("Yeah.") is None and yes_no("Das Wetter ist schön") is None


def test_speakable():
    assert speakable("**Hallo** [Link](https://x.de) `a`") == "Hallo Link a"


@pytest.mark.parametrize("said,app", [("opera", "Opera GX-Browser"), ("Minikraft Launcher", "Minecraft Launcher"),
                                      ("editor", "Editor"), ("spotifi", "Spotify"), ("Photoshop", None), ("", None)])
def test_find_app(said, app):
    assert (desktop.find_app(said, APPS) or {}).get("Name") == app


def test_url_only_web():
    for bad in ("file:///c:/x.exe", "javascript://x/%0aalert(1)", "ms-settings://x"):
        with pytest.raises(desktop.DesktopError):
            desktop.open_url(bad)


def test_control_asked_once_per_task():
    b, pc, asked = box([True, False])
    b.call("bildschirm_ansehen", {})
    b.call("klicken", {"x": 1, "y": 2})
    assert len(asked) == 1
    b.new_task()
    with pytest.raises(Denied):
        b.call("klicken", {"x": 1, "y": 2})


def test_powershell_shows_command_every_time():
    b, pc, asked = box([True, False])
    b.call("powershell", {"befehl": "dir", "zweck": "Test"})
    with pytest.raises(Denied):
        b.call("powershell", {"befehl": "del x", "zweck": "Test"})
    assert [d for _, d in asked] == ["dir", "del x"] and pc.done == [("run_powershell", "dir")]


@pytest.mark.parametrize("exe", ["cmd.exe", "windowsterminal.exe", ""])
def test_no_typing_into_terminals(exe):
    b, pc, _ = box([True, True], exe=exe)
    with pytest.raises(Denied):
        b.call("tippen", {"text": "x"})
    assert not pc.done


def test_launcher_needs_extra_yes():
    b, pc, asked = box([True, False], exe="explorer.exe")
    with pytest.raises(Denied):
        b.call("tippen", {"text": "cmd /c x"})
    assert len(asked) == 2 and not pc.done


def test_cannot_click_own_window():
    import os
    b, pc, _ = box([True], pid=os.getpid())
    with pytest.raises(Denied):
        b.call("klicken", {"x": 1, "y": 1})
    with pytest.raises(Denied):
        b.call("tippen", {"text": "x"})
    assert not pc.done


def test_no_click_while_question_open():
    pc, asking, release = FakePC(), threading.Event(), threading.Event()
    b = Toolbox(lambda *_: asking.set() or release.wait(5) and False, pc)
    b.control_ok = True

    def quiet(*a):
        try:
            b.call(*a)
        except Denied:
            pass
    t1 = threading.Thread(target=quiet, args=("powershell", {"befehl": "x", "zweck": "x"}))
    t1.start()
    asking.wait(5)
    t2 = threading.Thread(target=quiet, args=("klicken", {"x": 1, "y": 1}))
    t2.start()
    t2.join(0.3)
    assert t2.is_alive() and not pc.done
    release.set()
    t1.join(5), t2.join(5)
    assert [d[0] for d in pc.done] == ["click"]


def test_stop_and_failsafe():
    b, pc, _ = box()
    b.stopped.set()
    with pytest.raises(Denied):
        b.call("programm_oeffnen", {"name": "x"})
    b.new_task()
    FailSafe = type("FailSafeException", (Exception,), {})

    def boom(_):
        raise FailSafe()
    pc.press = boom
    with pytest.raises(Denied):
        b.call("musik_lautstaerke", {"aktion": "pause"})
    assert b.stopped.is_set()


def test_quick():
    pc = FakePC()
    assert quick("Öffne Opera.", pc) == "ok" and pc.done == [("open_app", "opera")]
    assert quick("Mach die Musik leiser.", pc) == "Okay."
    assert quick("Öffne Opera und such nach Katzen", pc) is None
    assert quick("Was ist ein Apfel?", pc) is None


def test_server_needs_token():
    b, pc, _ = box()
    server, cfg = serve(b)
    c = cfg["mcpServers"]["pc"]

    def post(headers, body):
        r = urllib.request.Request(c["url"], json.dumps(body).encode(), headers)
        return json.load(urllib.request.urlopen(r, timeout=5))
    msg = {"jsonrpc": "2.0", "id": 1, "method": "tools/list"}
    with pytest.raises(urllib.error.HTTPError):
        post({"Authorization": "Bearer falsch"}, msg)
    assert len(post(c["headers"], msg)["result"]["tools"]) == len(SPECS)
    r = post(c["headers"], msg | {"method": "tools/call", "params": {"name": "powershell", "arguments": {
        "befehl": "x", "zweck": "y"}}})
    assert r["result"]["isError"] and not pc.done
    server.shutdown()


def test_input_struct_size():
    import ctypes
    assert ctypes.sizeof(desktop.Input) == 40  # sonst verwirft Windows das Tippen
