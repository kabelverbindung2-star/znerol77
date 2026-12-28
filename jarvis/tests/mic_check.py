"""Ganzer Weg vom Mikrofon bis zum Text, mit nachgebautem Mikrofon: normal, sehr leise, stumm."""
import threading
import time
import types

import numpy as np

from jarvis.speech import RATE, Listener, Voice

voice = Voice()
s, rate = voice.generate("Hey Dscharvis, öffne Opera.")
s = np.interp(np.linspace(0, len(s) - 1, int(len(s) * RATE / rate)), np.arange(len(s)), s)
s = np.concatenate([np.zeros(RATE), s, np.zeros(RATE * 2)])
s = s + np.random.default_rng(0).normal(0, 0.001, len(s))


def fake_sound(volume, opened):
    class Stream:
        def __init__(self, callback, device, **_):
            self.callback = callback
            opened.append(device)

        def __enter__(self):
            self.on = True
            threading.Thread(target=self.feed, daemon=True).start()

        def __exit__(self, *_):
            self.on = False

        def feed(self):
            while self.on:
                for i in range(0, len(s) - 511, 512):
                    if not self.on:
                        return
                    self.callback((s[i:i + 512] * volume).astype("f").reshape(-1, 1))
                    time.sleep(0.004)
    devices = [{"name": "Lautsprecher", "max_input_channels": 0}, {"name": "Headset", "max_input_channels": 1}]
    return types.SimpleNamespace(InputStream=Stream, default=types.SimpleNamespace(hostapi=0),
                                 query_hostapis=lambda i: {"devices": [0, 1]}, query_devices=lambda i: devices[i])


recognizer = None
for name, volume in (("normal", 1), ("sehr leise", 0.03), ("stumm", 0)):
    heard, opened = [], []
    listener = Listener(heard.append, lambda: False, print, "Headset")
    listener.recognizer = recognizer
    listener.enabled.set()
    threading.Thread(target=listener._listen, args=(fake_sound(volume, opened),), daemon=True).start()
    end = time.monotonic() + 25
    # Eine Sprechpause kann den Satz in „Jarvis.“ und „Öffne Opera.“ teilen, das versteht die App auch
    while time.monotonic() < end and "opera" not in " ".join(heard).lower() and listener.state != "stumm":
        time.sleep(0.1)
    print(name, "->", heard, listener.state, listener.names, opened)
    assert opened == [1] and listener.names == ["Headset"]
    assert listener.state == "stumm" if volume == 0 else "opera" in " ".join(heard).lower()
    listener.use("")  # Wechsel beendet den alten Stream
    recognizer = listener.recognizer
print("MIKRO OK")
