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
d.close(hwnd)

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
assert split_wake(found[0])[0] and "opera" in found[0].lower()
print("ALLES OK")
