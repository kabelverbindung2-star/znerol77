"""Startet Jarvis mehrmals unsichtbar, holt ihn hervor und prüft jedes Mal, ob wirklich etwas zu sehen ist."""
import pathlib
import subprocess
import sys
import tempfile
import time

from PIL import ImageGrab

from jarvis import config, desktop as d

d.init_dpi()
pythonw = str(pathlib.Path(sys.executable).with_name("pythonw.exe"))
photos = pathlib.Path(tempfile.gettempdir()) / "jarvis-fotos"
photos.mkdir(exist_ok=True)
bad = 0
for i in range(5):
    app = subprocess.Popen([pythonw, "start.pyw"] + ["--versteckt"] * (i % 2 == 0))
    time.sleep(7)
    begin = time.monotonic()
    if i % 2 == 0:
        subprocess.run([pythonw, "start.pyw"])
    colors = 0
    while time.monotonic() - begin < 45 and colors < 300:
        time.sleep(1)
        window = next((w for w in d.windows() if w[1] == "Jarvis"), None)
        if window:
            colors = len(ImageGrab.grab(d.window_rect(window[0])).crop((0, 50, 400, 500)).getcolors(1 << 20))
    print(f"Start {i}: nach {time.monotonic() - begin:.0f} s sichtbar, {colors} Farben", flush=True)
    if colors < 300:
        bad += 1
        ImageGrab.grab().save(photos / f"schwarz{i}.png")
    print((config.data_dir() / "protokoll.txt").read_text("utf-8"))
    subprocess.run(["taskkill", "/T", "/F", "/PID", str(app.pid)], capture_output=True)
    time.sleep(2)
assert not bad, f"{bad} von 5 Starts blieben schwarz"
print("FENSTER OK")
