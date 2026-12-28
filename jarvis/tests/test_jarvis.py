import json
import threading
import urllib.error
import urllib.request

import pytest

from jarvis import brain, config, desktop, update, youtube
from jarvis.elements import Element
from jarvis.meant import correct
from jarvis.mcp_server import serve
from jarvis.minecraft import Minecraft, MinecraftError, clean, spoken
from jarvis.quick import quick
from jarvis.safety import money_window
from jarvis.speech import learnable, speakable, split_wake, yes_no
from jarvis.tools import SPECS, Denied, Toolbox

APPS = [{"Name": n, "AppID": n} for n in
        ["Opera GX-Browser", "Opera deinstallieren", "Editor", "Minecraft Launcher", "Discord", "Spotify"]]


class FakePC:
    def __init__(self, exe="notepad.exe", pid=1):
        self.exe, self.pid, self.done = exe, pid, []

    def __getattr__(self, name):
        return lambda *a: self.done.append((name, *a)) or "ok"

    title, under, focus_on, listed = "Editor", None, None, ()

    def foreground_window(self): return 5, self.title
    def title_at(self, x, y): return self.title
    def element_at(self, x, y): return self.under
    def focused_element(self): return self.focus_on
    def window_elements(self, hwnd): return list(self.listed)
    def foreground(self): return self.pid, self.exe
    def owner_at(self, x, y): return self.pid
    def to_screen(self, x, y): return x, y
    def screenshot(self, monitor=None): return "x", 1, 1
    def shown_monitor(self): return 1
    def monitors(self): return [{"index": 1}]
    def mouse(self): return 7, 7
    def window_rect(self, hwnd): return 0, 0, 100, 100
    def installed_apps(self): return APPS
    def find_window(self, name): return 5, "Titel"


def box(answers=(), **kw):
    pc, asked, answers = FakePC(**kw), [], list(answers)
    b = Toolbox(lambda q, d="", always=False: asked.append((q, d)) or (answers.pop(0) if answers else False), pc)
    return b, pc, asked


@pytest.mark.parametrize("heard,command", [
    ("Hi Javis, öffne Opera.", "öffne Opera."), ("Hey Jarvis.", ""), ("Yavis, stop.", "stop."),
    ("Chavis, merkt ihr, dass", "merkt ihr, dass"), ("Davis, welcher Tag", "welcher Tag"),
    ("Hi Travis, öffne Opera.", "öffne Opera."), ("High Jarvis, stopp", "stopp"), ("Dervis, wie", "wie"),
    ("Hayabis, öffne Opera.", "öffne Opera."), ("Hi Jarvis. Öffne den Editor.", "Öffne den Editor.")])
def test_wake(heard, command):
    assert split_wake(heard) == (True, command)


@pytest.mark.parametrize("heard", ["Der Service ist gut.", "Hey Jannis, komm mal her.", "Ja, das ist gut.", "Das war es.", "Da ist was.", "Gewiss doch.", "Beweis es mir.", "Das wissen wir.", "Gebiss putzen", "Servus Leute",
                                   "Klar ist das gut.", "Schau bis morgen",
                                   "Ich habe Jarvis im Film gesehen."])
def test_no_wake(heard):
    assert not split_wake(heard)[0]


def test_learned_name():
    assert learnable("The Avis.") == "" and learnable("Yeah.") == "" and learnable("Klar, bis") == ""
    name = learnable("Hi Piadis.")
    assert split_wake("Hi, Piadis, öffne Opera", [name]) == (True, "öffne Opera")
    assert not split_wake("Hi Piadisa öffne", [name])[0]


@pytest.mark.parametrize("heard, meant", [
    ("Öffne Opa.", "Öffne Opera."), ("Öffne Sportify", "Öffne Spotify"), ("Fieß das Fenster.", "Schließ das Fenster"),
    ("Spiel jetzt meine Kraft und pass auf", "Spiel jetzt Minecraft und pass auf"),
    ("Spiel ein YouTube-Video ab in Umpa.", "Spiel ein YouTube-Video ab in Opera."),
    ("Mach die Musik leider", "Mach die Musik leiser"),
    # nichts verschlimmbessern
    ("Öffne die Tür", "Öffne die Tür"), ("Öffne Rechnung", "Öffne Rechnung"), ("Ich habe keine Kraft", "Ich habe keine Kraft"),
    ("Mach das Fenster kleiner", "Mach das Fenster kleiner"), ("Öffne Editor", "Öffne Editor")])
def test_correct(heard, meant):
    assert correct(heard, [a["Name"] for a in APPS]) == meant


def test_gain():
    import numpy as np
    from jarvis.speech import Gain
    g = Gain()
    for _ in range(200):
        out = g(np.full(512, 0.02, "f"))
    assert 0.2 < out.max() <= 0.35  # leise wird laut
    g = Gain()
    for _ in range(200):
        out = g(np.full(512, 0.5, "f"))
    assert out.max() == 0.5  # laut bleibt
    g = Gain()
    for _ in range(200):
        out = g(np.full(512, 0.001, "f"))
    assert out.max() < 0.02  # Rauschen bleibt weit unter Sprache


def test_yes_no():
    assert yes_no("Ja, erlauben.") is True
    assert yes_no("Nicht erlauben!") is False
    assert yes_no("Yeah.") is None and yes_no("Das Wetter ist schön") is None


def test_speakable():
    assert speakable("**Hallo** [Link](https://x.de) `a`") == "Hallo Link a"
    assert speakable("Katzen 😂 für 5 €") == "Katzen für 5 €"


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
    assert quick("öffene Opera.", FakePC()) == "ok"
    assert quick("Mach die Musik leiser.", pc) == "Okay."
    assert quick("Öffne Opera und such nach Katzen", pc) is None
    assert quick("Was ist ein Apfel?", pc) is None


@pytest.mark.parametrize("title,locked", [
    ("Sparkasse Berlin - Opera", True), ("PayPal: Zahlung", True), ("ING Banking", True), ("Zur Kasse | Shop", True),
    ("Bitwarden", True), ("YouTube - Opera", False), ("Datenbank Kurs", False), ("Training - Excel", False),
    ("Discord", False)])
def test_money_window(title, locked):
    assert money_window(title) is locked


@pytest.mark.parametrize("call", [("klicken", {"x": 1, "y": 1}), ("tippen", {"text": "x"}),
                                  ("bildschirm_ansehen", {}), ("elemente_lesen", {})])
def test_money_window_is_locked(call):
    b, pc, _ = box([True] * 5)
    pc.title = "Sparkasse - Opera"
    with pytest.raises(Denied, match="Gesperrt"):
        b.call(*call)
    assert not pc.done


def test_buy_locked_and_send_asks():
    b, pc, asked = box([True, False])
    pc.under = Element("Jetzt kaufen", "Knopf", 1, 1)
    with pytest.raises(Denied, match="Gesperrt"):
        b.call("klicken", {"x": 1, "y": 1})
    pc.under = Element("Nachricht senden", "Knopf", 1, 1)
    with pytest.raises(Denied):
        b.call("klicken", {"x": 1, "y": 1})
    assert "senden" in asked[-1][0] and not pc.done


def test_password_field_locked():
    b, pc, _ = box([True] * 3)
    pc.focus_on = Element("Kennwort", "Textfeld", 1, 1, True)
    with pytest.raises(Denied, match="Passwort"):
        b.call("tippen", {"text": "x"})


def test_enter_in_chat_asks():
    b, pc, asked = box([True, False], exe="discord.exe")
    b.call("tippen", {"text": "Hallo"})
    with pytest.raises(Denied):
        b.call("tasten", {"tasten": ["enter"]})
    assert len(asked) == 2


def test_element_click_checks_that_it_is_still_there():
    b, pc, _ = box([True])
    pc.listed = [Element("Weiter", "Knopf", 7, 8)]
    assert "0: Knopf „Weiter“" in b.call("elemente_lesen", {})[0]["text"]
    pc.under = Element("Abbrechen", "Knopf", 7, 8)
    with pytest.raises(ValueError):
        b.call("element_klicken", {"nummer": 0})
    with pytest.raises(ValueError):
        b.call("element_klicken", {"nummer": 3})
    pc.under = Element("Weiter", "Knopf", 7, 8)
    b.call("element_klicken", {"nummer": 0})
    assert pc.done == [("click", 7, 8, "left", False)]


@pytest.mark.parametrize("said,url", [
    ("Such auf YouTube nach Minecraft Musik.", "https://www.youtube.com/results?search_query=minecraft+musik"),
    ("Suche nach Katzen auf YouTube", "https://www.youtube.com/results?search_query=katzen"),
    ("Google mal nach Pizza & Pasta", "https://www.google.de/search?q=pizza+%26+pasta")])
def test_quick_search(said, url):
    pc = FakePC()
    assert quick(said, pc) and pc.done == [("open_url", url, "")]


@pytest.mark.parametrize("said,query,browser", [
    ("Spiel irgendein YouTube-Video ab in Opera.", "", "opera"), ("Spiele irgendein YouTube Video in Opera ab", "", "opera"),
    ("Spiel ein Video von Paluten ab", "paluten", ""), ("Spiel auf YouTube lustige Katzen", "lustige katzen", ""),
    ("Mach mal ein Minecraft Video an in Chrome", "minecraft", "chrome")])
def test_youtube_spoken(said, query, browser, monkeypatch):
    got = []
    monkeypatch.setattr(youtube, "play", lambda pc, *a: got.append(a) or "ok")
    assert quick(said, FakePC()) == "ok" and got == [(query, browser)]


def test_youtube_play():
    html = ('{"videoRenderer":{"videoId":"abcdefghijk","thumbnail":{},"title":{"runs":[{"text":"Katze \\"Mia\\" \\u0026 Co"}]}}}'
            '{"reelItemRenderer":{"videoId":"shortshorts"}}')
    pc = FakePC()
    assert youtube.play(pc, "katze", "opera", lambda q: youtube.parse(html)) == 'Ich spiele: Katze "Mia" & Co'
    assert pc.done == [("open_url", "https://www.youtube.com/watch?v=abcdefghijk", "opera")]

    def offline(_):
        raise OSError
    assert "Suche" in youtube.play(pc, "katze", "", offline) and "results" in pc.done[-1][1]


def test_never_uses_api_key(monkeypatch):
    monkeypatch.setenv("ANTHROPIC_API_KEY", "x")
    monkeypatch.setenv("ANTHROPIC_AUTH_TOKEN", "x")
    assert not {"ANTHROPIC_API_KEY", "ANTHROPIC_AUTH_TOKEN"} & set(brain.account_env())


@pytest.mark.parametrize("status,ok", [('{"loggedIn":true,"authMethod":"claude.ai"}', True),
                                       ('{"loggedIn":true,"authMethod":"api_key"}', False),
                                       ('{"loggedIn":false}', False), ("kaputt", False)])
def test_connected(monkeypatch, status, ok):
    monkeypatch.setattr(brain, "find_claude", lambda: "claude")
    monkeypatch.setattr(brain.subprocess, "run", lambda *a, **k: type("R", (), {"stdout": status})())
    assert brain.connected() is ok


def fake_github(sha="neu", files=None, repo=update.REPO):
    import io
    import zipfile
    files = {"start.pyw": "", "requirements.txt": "", "jarvis/app.py": "x = 1"} if files is None else files
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as z:
        z.writestr("repo-neu/README.md", "anderes Projekt")
        for name, text in files.items():
            z.writestr("repo-neu/jarvis/" + name, text)
    run = {"head_sha": sha, "conclusion": "success", "head_repository": {"full_name": repo}}
    return lambda url: json.dumps({"workflow_runs": [run]}).encode() if "/runs" in url else buffer.getvalue()


def test_update_download(tmp_path, monkeypatch):
    monkeypatch.setattr(update, "ROOT", tmp_path)
    assert update.latest(fake_github(repo="fremd/repo")) == ""
    assert update.latest(fake_github()) == "neu"
    update.download("neu", fake_github())
    assert (tmp_path / "update-neu/version.txt").read_text() == "neu"
    assert not (tmp_path / "update-neu/README.md").exists()
    (tmp_path / "version.txt").write_text("neu")
    assert update.latest(fake_github()) == ""


@pytest.mark.parametrize("files", [{"start.pyw": ""}, {"start.pyw": "", "requirements.txt": "", "jarvis/app.py": "x ="}])
def test_update_rejects_broken_download(tmp_path, monkeypatch, files):
    monkeypatch.setattr(update, "ROOT", tmp_path)
    with pytest.raises((ValueError, SyntaxError)):
        update.download("neu", fake_github(files=files))
    assert not list(tmp_path.iterdir())


def test_update_apply_and_rollback(tmp_path):
    import importlib.machinery
    import importlib.util
    import pathlib
    import shutil
    source = pathlib.Path(__file__).parent.parent / "start.pyw"
    shutil.copy(source, tmp_path)
    loader = importlib.machinery.SourceFileLoader("starter", str(tmp_path / "start.pyw"))
    starter = importlib.util.module_from_spec(importlib.util.spec_from_loader("starter", loader))
    loader.exec_module(starter)

    def write(folder, version):
        (folder / "jarvis").mkdir(parents=True)
        (folder / "jarvis/app.py").write_text(version)
        (folder / "version.txt").write_text(version)
        (folder / "requirements.txt").write_text("")
    write(tmp_path, "alt"), write(tmp_path / "update-neu", "neu")
    starter.update()
    assert (tmp_path / "jarvis/app.py").read_text() == "neu" and not (tmp_path / "update-neu").exists()
    starter.update()  # zweiter Start ohne Bestätigung ist noch erlaubt
    assert (tmp_path / "jarvis/app.py").read_text() == "neu"
    starter.update()  # der dritte nimmt zurück
    assert (tmp_path / "jarvis/app.py").read_text() == "alt"
    assert (tmp_path / "update-kaputt.txt").read_text() == "neu" and not (tmp_path / "update-alt").exists()


def test_quick_site_in_browser():
    pc = FakePC()
    assert quick("Öffne YouTube in Opera.", pc)
    assert pc.done == [("open_url", "https://www.youtube.com", "opera")]


@pytest.mark.parametrize("said,seconds,about", [
    ("Stell einen Timer auf fünf Minuten.", 300, ""), ("Timer 10 Minuten", 600, ""),
    ("Erinnere mich in einer halben Stunde an die Pizza", 1800, "die Pizza")])
def test_quick_timer(said, seconds, about):
    got = []
    assert "Timer" in quick(said, FakePC(), lambda *a: got.append(a)) and got == [(seconds, about)]


@pytest.mark.parametrize("said", ["Such nach der Datei Zeugnis auf meinem PC", "Mach mir einen Vorschlag",
                                  "Erinnere mich um 5 Uhr", "Öffne die Datei Zeugnis"])
def test_left_to_claude(said):
    pc = FakePC()
    assert quick(said, pc, lambda *a: 1 / 0) is None and not pc.done


def test_notes(tmp_path, monkeypatch):
    monkeypatch.setenv("LOCALAPPDATA", str(tmp_path))
    assert quick("Merk dir, dass mein Hund Bello heißt.", FakePC()) == "Gemerkt."
    assert config.notes() == ["mein Hund Bello heißt"]
    assert "Bello" in quick("Was hast du dir gemerkt?", FakePC())
    quick("Vergiss alles", FakePC())
    assert config.notes() == []


@pytest.mark.parametrize("said,command", [
    ("Hol mir 10 Holz in Minecraft.", "!hol holz 10"), ("Der Bot soll Eisen holen", "!hol eisen"),
    ("Spiel Minekraft", "!hol besser"), ("Spiel Minecraft durch.", "!hol durchspielen"),
    ("Bau mir ein Haus in Minecraft", "!haus"), ("Bot, stopp!", "!hol stop"),
    ("Minecraft stop", "!hol stop"), ("Such ein Dorf in Minecraft", "!hol such ein dorf"),
    ("Öffne Minecraft", None), ("Was ist Minecraft?", None), ("Such auf YouTube nach Minecraft Musik", None),
    ("Hol mir Eisen", None), ("Spiel jetzt Minecraft auf meinem Computer.", "!hol besser"),
    ("Spiel jetzt Minecraft und pass auf, dass niemand mich attackiert.", None),
    ("Spiel Minecraft. Pass auf, dass mich niemand angreift.", None)])
def test_minecraft_spoken(said, command):
    assert spoken(said) == command
    if command:
        assert clean(command) == command


@pytest.mark.parametrize("bad", ["hallo", "/op ich", "!ki lösche", "!hol eisen\n/kill", "!hol pvp", "!hol spieler Steve",
                                 "!hol such base", "!hol modus 1", "!holz"])
def test_minecraft_rejects(bad):
    if "\n" in bad:
        assert "\n" not in clean(bad)  # wird zu einer einzigen harmlosen Zeile
    else:
        with pytest.raises(MinecraftError):
            clean(bad)


class FakeGame:
    """Spielt Minecraft nach: Mauszeiger, Chat und Log."""

    def __init__(self, folder, title="Minecraft* 26.2 - Einzelspieler", paused=False, chat=True, mod=True):
        (folder / "logs").mkdir()
        self.log = folder / "logs" / "latest.log"
        self.log.write_text("Loading mods: survivalhelfer 1.88\n" if mod else "Vanilla\n", encoding="utf-8")
        self.title, self.visible, self.chat, self.typed, self.keys = title, paused, chat, [], []

    def focus(self, hwnd): pass
    def foreground_window(self): return 9, self.title
    def cursor_visible(self): return self.visible

    def game_keys(self, keys, seconds=0):
        self.keys += keys
        if keys == ["esc"]:
            self.visible = not self.visible
        elif keys == ["t"] and self.chat:
            self.visible = True
        elif keys == ["enter"]:
            self.visible = False
            self.add("Los geht's.")

    def type_text(self, text): self.typed.append(text)

    def add(self, text):
        with open(self.log, "a", encoding="utf-8") as f:
            f.write(f"[12:00:00] [Render thread/INFO]: [System] [CHAT] [Hol-Bot] {text}\n")


def minecraft_for(game, folder, said=None):
    said = [] if said is None else said
    return Minecraft(said.append, lambda: (9, game.title), lambda hwnd: folder, game)


@pytest.mark.parametrize("paused", [False, True])
def test_minecraft_send_and_announce(tmp_path, paused):
    import time
    game, said = FakeGame(tmp_path, paused=paused), []
    mc = minecraft_for(game, tmp_path, said)
    assert mc.send("!hol eisen 8") == "Los geht's."
    assert game.typed == ["!hol eisen 8"] and game.keys == (["esc"] if paused else []) + ["t", "enter"]
    game.add("Suche eine Höhle"), game.add("Fertig: 8 Eisen sind im Inventar.")
    time.sleep(2.5)
    mc.watching.clear()
    assert said == ["Minecraft: Fertig: 8 Eisen sind im Inventar."]


@pytest.mark.parametrize("kw", [{"chat": False}, {"mod": False}, {"title": "Minecraft* 26.2"}])
def test_minecraft_never_types_blind(tmp_path, kw):
    game = FakeGame(tmp_path, **kw)
    with pytest.raises(MinecraftError):
        minecraft_for(game, tmp_path).send("!hol eisen")
    assert not game.typed


def test_minecraft_asks_on_servers(tmp_path):
    b, _, asked = box([False])
    game = FakeGame(tmp_path, title="Minecraft* 26.2 - Mehrspieler (Drittanbieter-Server)")
    b.game = minecraft_for(game, tmp_path)
    with pytest.raises(Denied):
        b.call("minecraft", {"befehl": "!hol eisen"})
    assert len(asked) == 1 and not game.typed
    b.call("minecraft", {"befehl": "!hol stop"})
    assert game.typed == ["!hol stop"]


def test_game_keys():
    b, pc, asked = box([True])
    b.call("spiel_tasten", {"schritte": [{"tasten": ["left"]}, {"tasten": ["up"], "sekunden": 0.5}]})
    assert pc.done == [("game_keys", ["left"], 0.06), ("game_keys", ["up"], 0.5)]
    with pytest.raises(ValueError):
        b.call("spiel_tasten", {"schritte": [{"tasten": ["win"]}]})


@pytest.mark.parametrize("call", [("spiel_tasten", {"schritte": [{"tasten": ["w"]}]}), ("klicken", {"x": 1, "y": 1})])
def test_online_games_locked(call):
    b, pc, _ = box([True], exe="cs2.exe")
    with pytest.raises(Denied, match="Online-Spiel"):
        b.call(*call)
    assert not pc.done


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
