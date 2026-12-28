"""Echter Test auf Windows: Programm öffnen, tippen, Bildschirm ansehen, Fenster schließen."""
import time

import numpy as np

from jarvis import desktop as d
from jarvis.speech import RATE, Recognizer, Voice, make_vad, split_wake

d.init_dpi()
apps = d.installed_apps()
print(len(apps), "Programme:", [a["Name"] for a in apps][:15])
assert apps
print(d.run_powershell("'Grüße äöü'"))
assert "Grüße äöü" in d.run_powershell("'Grüße äöü'")
print(d.open_app("Notepad"))
for _ in range(40):
    time.sleep(0.5)
    if any("notepad" in w[2] for w in d.windows()):
        break
time.sleep(2)
print("Fenster:", d.windows())
hwnd, title = d.find_window("notepad")
d.focus(hwnd)
time.sleep(1)
print("vorn:", d.foreground())
assert d.foreground()[1] == "notepad.exe"
d.type_text("Grüße von Jarvis 👍\nZeile 2")
time.sleep(1)
d.press(["ctrl", "a"]), d.press(["ctrl", "c"])
time.sleep(1)
text = d.run_powershell("Get-Clipboard -Raw")
print("getippt:", repr(text))
assert "Grüße von Jarvis 👍" in text and "Zeile 2" in text
data, w, h = d.screenshot()
print("Bild", w, h, len(data))
x, y = d.to_screen(w // 2, h // 2)
d.click(x, y)
print("Besitzer unter Maus:", d.owner_at(x, y))
found = d.window_elements(hwnd)
print("Elemente:", [(e.kind, e.name) for e in found][:20])
assert found
button = next(e for e in found if e.kind in ("Knopf", "Menüpunkt"))
print("Knopf", button, "->", d.element_at(button.x, button.y))
assert d.element_at(button.x, button.y).name == button.name
assert d.foreground_window()[0] == hwnd and "otepad" in d.title_at(x, y)

# Passwortfeld wird erkannt
import tempfile, pathlib
page = pathlib.Path(tempfile.mkdtemp()) / "p.ps1"
page.write_text("""Add-Type -AssemblyName System.Windows.Forms
$f = New-Object Windows.Forms.Form; $f.Text = 'Anmeldung'; $f.TopMost = $true
$t = New-Object Windows.Forms.TextBox; $t.UseSystemPasswordChar = $true; $f.Controls.Add($t)
$f.Add_Shown({ $f.Activate(); $t.Focus() }); [void]$f.ShowDialog()""", encoding="utf-8")
import subprocess
form = subprocess.Popen(["powershell", "-ExecutionPolicy", "Bypass", "-File", str(page)], creationflags=d.NO_WINDOW)
time.sleep(5)
login, _ = d.find_window("Anmeldung")
d.focus(login)
time.sleep(1)
print("Passwortfeld:", d.focused_element())
assert d.focused_element().password
form.kill()

print("Browser:", d.browsers())
assert d.find_app("edge", d.browsers()) or d.find_app("chrome", d.browsers())

from jarvis import config, hotkey
import threading
assert config.autostart(True) and not config.autostart(False)
pressed = threading.Event()
hotkey.start(pressed.set)
time.sleep(1)
d.press(["ctrl", "alt", "j"])
assert pressed.wait(5), "Tastenkürzel kam nicht an"
print("Tastenkürzel ok")
d.close(hwnd)

import sys
# Nachgebautes Minecraft: gleicher Fenstertitel, versteckter Mauszeiger, Chat auf T, Log im selben Format
from jarvis.minecraft import Minecraft
folder = pathlib.Path(tempfile.mkdtemp())
(folder / "logs").mkdir()
(folder / "logs" / "latest.log").write_text("Loading survivalhelfer\n", encoding="utf-8")
game = subprocess.Popen([sys.executable, "tests/fake_minecraft.py", str(folder / "logs" / "latest.log")])
for _ in range(20):
    time.sleep(0.5)
    window = next(((h, t) for h, t, _ in d.windows() if t.startswith("Minecraft*")), None)
    if window:
        break
print("Spiel:", window)
said = []
mc = Minecraft(said.append, lambda: window, lambda hwnd: folder)
d.focus(window[0])
time.sleep(1)
print("Zeiger im Pausenmenü:", d.cursor_state())
assert d.cursor_visible()
print("Antwort:", mc.send("!hol eisenrüstung"))
print("Zeiger im Spiel:", d.cursor_state())
assert not d.cursor_visible()
time.sleep(5)
print("Angesagt:", said)
log = (folder / "logs" / "latest.log").read_text(encoding="utf-8")
assert "Auftrag: !hol eisenrüstung" in log and said
mc.watching.clear()
game.kill()

pythonw = str(pathlib.Path(sys.executable).with_name("pythonw.exe"))


def jarvis_pids(which="JarvisTest.start"):
    out = d.run_powershell("(Get-CimInstance Win32_Process -Filter \"Name='pythonw.exe'\" | "
                           f"Where-Object CommandLine -match '{which}').ProcessId")
    return [int(x) for x in out.split() if x.isdigit()]


def visible():
    return any(w[1] == "Jarvis" for w in d.windows())


def appears(seconds=40):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        if visible():
            return True
        time.sleep(0.5)
    return False


def photo(name):
    from PIL import ImageGrab
    photos = pathlib.Path(tempfile.gettempdir()) / "jarvis-fotos"
    photos.mkdir(exist_ok=True)
    ImageGrab.grab().save(photos / f"{name}.png")


# Start wie mit Windows: läuft, aber kein Fenster. Ein zweiter Start holt es hervor.
app = subprocess.Popen([pythonw, "start.pyw", "--versteckt"])
time.sleep(12)
print("versteckt gestartet, läuft:", app.poll() is None, "sichtbar:", visible())
assert app.poll() is None and not visible()
second = subprocess.Popen([pythonw, "start.pyw"])
appears()
print("nach zweitem Start sichtbar:", visible(), "zweiter beendet:", second.poll())
assert visible() and second.wait(10) == 0 and app.poll() is None
time.sleep(6)
hwnd, _ = d.find_window("Jarvis")
left, top, right, bottom = d.window_rect(hwnd)
print("Fenster:", (left, top, right, bottom), "vorn:", d.foreground_window(), "Bildschirme:", d.monitors())
photo("fenster")
assert bottom <= d.monitors()[0]["height"], "Fenster ragt aus dem Bildschirm"
# Der Inhalt gehört einem Browser-Prozess, trotzdem muss Jarvis sein eigenes Fenster erkennen
owner = d.owner_at((left + right) // 2, (top + bottom) // 2)
print("Besitzer:", owner, "Jarvis:", jarvis_pids("start.pyw"))
assert owner in jarvis_pids("start.pyw")
elements = [e.name for e in d.window_elements(hwnd)]
print("Oberfläche:", elements[:12])
assert {"Einstellungen", "Befehl an Jarvis"} <= set(elements), "Oberfläche wurde nicht geladen"
d.focus(hwnd)
d.type_text("wie spät ist es\n")
time.sleep(3)
photo("antwort")
d.close(hwnd)
time.sleep(2)
print("nach X sichtbar:", visible(), "läuft:", app.poll() is None)
assert not visible() and app.poll() is None  # beweist auch das Symbol neben der Uhr
subprocess.run(["taskkill", "/T", "/F", "/PID", str(app.pid)])

# Update: gute Version wird eingespielt, kaputte zurückgenommen
import os
import shutil
target = pathlib.Path(os.environ["JARVIS_ZIEL"])


def stage(version, broken):
    shutil.copytree(".", target / "update-neu", ignore=shutil.ignore_patterns("__pycache__", ".venv", ".pytest_cache"))
    (target / "update-neu/version.txt").write_text(version)
    if broken:
        (target / "update-neu/jarvis/app.py").write_text("raise RuntimeError('kaputt')")


def stop_all():
    for pid in jarvis_pids():
        subprocess.run(["taskkill", "/T", "/F", "/PID", str(pid)], capture_output=True)
    time.sleep(1)


stage("gut", False)
old_one = subprocess.Popen([pythonw, str(target / "start.pyw")], cwd=target)
time.sleep(12)
print("Update gut:", (target / "version.txt").read_text(), "läuft:", old_one.poll() is None)
assert (target / "version.txt").read_text() == "gut" and old_one.poll() is None and appears()
time.sleep(30)
assert not (target / "update-alt").exists(), "Update wurde nicht bestätigt"
stop_all()
stage("kaputt", True)
subprocess.Popen([pythonw, str(target / "start.pyw")], cwd=target)
time.sleep(8)
appears()
print("nach kaputtem Update:", (target / "version.txt").read_text(), "gesperrt:",
      (target / "update-kaputt.txt").read_text(), "sichtbar:", visible())
assert (target / "version.txt").read_text() == "gut" and visible()
assert (target / "update-kaputt.txt").read_text() == "kaputt"
stop_all()

from jarvis import youtube
try:
    videos = youtube.search("lustige Katzen")
    print("YouTube:", len(videos), videos[:3])
except OSError as e:
    print("YouTube nicht erreichbar:", e)

voice = Voice()
s, rate = voice.generate("Hey Dscharvis, öffne Opera.")
s = np.interp(np.linspace(0, len(s) - 1, int(len(s) * RATE / rate)), np.arange(len(s)), s).astype("f")
s = np.concatenate([np.zeros(RATE, "f"), s, np.zeros(RATE * 2, "f")])
vad, rec, found = make_vad(), Recognizer(), []
for i in range(0, len(s) - 511, 512):
    vad.accept_waveform(s[i:i + 512])
    while not vad.empty():
        found.append(rec.text(np.array(vad.front.samples, dtype="f")))
        vad.pop()
print("gehört:", found)
assert "opera" in found[0].lower()
print("ALLES OK")
