"""Prüft den Zeiger auf einem echten Windows-Desktop: python -m tests.overlay_check"""
import ctypes
import os
import sys
import tempfile
import time
from ctypes import wintypes as w
from pathlib import Path

import mss
import numpy as np
from PIL import Image

from jarvis import desktop, overlay

OUT = Path(tempfile.gettempdir()) / "jarvis-overlay"
START = time.perf_counter()

user32 = ctypes.WinDLL("user32")
VISIT = ctypes.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
user32.EnumWindows.argtypes = [VISIT, w.LPARAM]
user32.GetClassNameW.argtypes = [w.HWND, w.LPWSTR, ctypes.c_int]
user32.IsWindowVisible.argtypes = [w.HWND]
user32.GetWindowRect.argtypes = [w.HWND, ctypes.POINTER(w.RECT)]
user32.GetForegroundWindow.restype = w.HWND
user32.WindowFromPoint.argtypes, user32.WindowFromPoint.restype = [w.POINT], w.HWND


def log(*parts):
    print(f"[{time.perf_counter() - START:5.1f}s]", *parts, flush=True)


def own_windows(visible=True) -> list:
    found = []

    @VISIT
    def visit(hwnd, _):
        name = ctypes.create_unicode_buffer(100)
        user32.GetClassNameW(hwnd, name, 100)
        if name.value.startswith("JarvisZeiger") and (not visible or user32.IsWindowVisible(hwnd)):
            found.append(hwnd)
        return True
    user32.EnumWindows(visit, 0)
    return found


def picture(name="") -> np.ndarray:
    with mss.mss() as grabber:
        shot = grabber.grab(grabber.monitors[0])
    img = Image.frombytes("RGB", shot.size, shot.rgb)
    if name:
        img.save(OUT / f"{name}.png")
    return np.asarray(img, np.int16)


def changed(a, b, box, origin) -> int:
    """Punkte, die sich in diesem Ausschnitt deutlich unterscheiden."""
    left, top, right, bottom = box[0] - origin[0], box[1] - origin[1], box[2] - origin[0], box[3] - origin[1]
    part = np.s_[max(0, top):bottom, max(0, left):right]
    return int((abs(a[part] - b[part]).max(-1) > 40).sum())


def tip(zeiger, x, y) -> tuple:
    rect, hot = w.RECT(), overlay.pointer_hot(overlay.monitor_at(x, y)["scale"] * overlay.ZOOM)
    user32.GetWindowRect(zeiger._stage.windows["pointer"], ctypes.byref(rect))
    return rect.left + hot, rect.top + hot


def load(work) -> float:
    cpu, wall = time.process_time(), time.perf_counter()
    work()
    return 100 * (time.process_time() - cpu) / (time.perf_counter() - wall)


def background(m):
    """Ruhige graue Fläche, damit nur unser Zeiger Bildpunkte ändert."""
    try:
        import tkinter
    except ImportError:
        return None
    user32.DisableProcessWindowsGhosting()  # die Fläche antwortet nicht, Windows soll sie trotzdem so lassen
    root = tkinter.Tk()
    root.overrideredirect(True)
    root.geometry(f"{m['width']}x{m['height']}+{m['left']}+{m['top']}")
    root.configure(bg="#c8ccd2")
    root.attributes("-topmost", True)
    root.update()
    return root


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    desktop.init_dpi()
    screens = overlay.monitors()
    log("Bildschirme:", screens)
    assert screens and sum(m["primary"] for m in screens) == 1 and [m["index"] for m in screens] == list(
        range(1, len(screens) + 1))
    m = next(m for m in screens if m["primary"])
    origin = min(s["left"] for s in screens), min(s["top"] for s in screens)
    root = background(m)
    for _ in range(10):
        time.sleep(0.05)
        if root:
            root.update()
    x, y = m["left"] + m["width"] // 2, m["top"] + m["height"] // 2
    around = x - 40, y - 40, x + 90, y + 90
    assert overlay.monitor_at(x, y) == m

    # 1. Sichtbar, stört nicht
    before, front, below = picture("0-vorher"), user32.GetForegroundWindow(), user32.WindowFromPoint(w.POINT(x, y))
    z = overlay.Overlay(capture=True)
    begin = time.perf_counter()
    z.begin("Test auf Windows")
    z.move(x, y, "Klicke auf Anmelden")
    log(f"Erster Weg fertig nach {time.perf_counter() - begin:.2f} s, Fehler: {z.error or 'keiner'}")
    assert not z.error and z.enabled
    assert tip(z, x, y) == (x, y), tip(z, x, y)
    time.sleep(0.4)  # stand die Maus schon dort, ist der Rahmen noch nicht aufgezogen
    visible = own_windows()
    log(f"{len(visible)} Fenster sichtbar von {len(own_windows(False))}")
    assert len(visible) >= 6  # Zeiger, vier Streifen, Schild
    assert user32.GetForegroundWindow() == front, "Vordergrundfenster hat gewechselt"
    for dx, dy in ((0, 0), (5, 5), (15, 15), (70, 55)):
        assert user32.WindowFromPoint(w.POINT(x + dx, y + dy)) not in own_windows(False), "fängt die Maus ab"
    assert user32.WindowFromPoint(w.POINT(x, y)) == below
    now = picture("1-zeiger")
    count = changed(before, now, around, origin)
    edge = changed(before, now, (m["left"], m["top"], m["left"] + m["width"], m["top"] + 3), origin)
    log(f"Zeiger: {count} Punkte anders, Rahmen oben: {edge}")
    assert count > 400 and edge > m["width"] / 2

    # 2. Effekte
    z.click(x, y)
    time.sleep(0.15)
    picture("2-klick")
    z.highlight(x - 300, y - 200, x + 100, y - 120, "Knopf „Anmelden“")
    time.sleep(0.5)
    picture("3-markierung")
    z.typing("Tippe deinen Namen")
    z.look(m["index"])
    time.sleep(0.4)
    picture("4-tippen-und-schauen")
    assert not z.error and user32.GetForegroundWindow() == front

    z.note("", "hoert", None)
    time.sleep(0.7)
    picture("5-hoert")
    z.note("Morgen regnet es ab dem Mittag, nimm also lieber einen Schirm mit. Am Wochenende bleibt es trocken "
           "und es wird langsam wieder etwas wärmer.", "info", None)
    time.sleep(0.8)
    picture("6-antwort")
    z.note_end()
    assert not z.error and user32.GetForegroundWindow() == front

    # 3. Last und Genauigkeit, auch in den Ecken und auf jedem Bildschirm
    frames, show = [], z._stage.show
    z._stage.show = lambda draws: (frames.append(time.perf_counter()), show(draws))

    def tour():
        for s in screens:
            right, bottom = s["left"] + s["width"] - 1, s["top"] + s["height"] - 1
            for spot in ((s["left"], s["top"]), (right, bottom), (s["left"], bottom), (right, s["top"]),
                         (s["left"] + 200, s["top"] + 300)):
                z.move(*spot, "Unterwegs")
                assert tip(z, *spot) == spot, (tip(z, *spot), spot)
    begin = time.perf_counter()
    moving = load(tour)
    fps = len(frames) / (time.perf_counter() - begin)
    z.move(x, y)
    time.sleep(0.6)
    resting = load(lambda: time.sleep(2))
    z.end()
    time.sleep(0.8)
    assert not own_windows(), "nach end() ist noch etwas sichtbar"
    after = picture("7-danach")
    assert changed(before, after, around, origin) < 60, "Reste auf dem Bildschirm"
    z.note("Nur die Mitteilung", "fertig", None)  # auch ohne begin()
    time.sleep(1.3)
    assert len(own_windows()) == 3 and user32.GetForegroundWindow() == front
    low, middle = m["top"] + round(m["height"] * 0.89), m["left"] + m["width"] // 2
    assert changed(before, picture("8-mitteilung"), (middle - 60, low - 20, middle + 60, low + 20), origin) > 500
    assert user32.WindowFromPoint(w.POINT(middle, low)) not in own_windows(False)
    quiet = load(lambda: time.sleep(1.5))
    z.note_end()
    time.sleep(0.6)
    assert not own_windows()
    hidden = load(lambda: time.sleep(2))
    log(f"Rechenzeit (% eines Kerns): Bewegung {moving:.1f} bei {fps:.0f} Bildern/s, Ruhe {resting:.1f}, "
        f"nur Mitteilung {quiet:.1f}, versteckt {hidden:.1f}")
    assert hidden < 2 and resting < 40 and moving < 60 and fps > 15
    z.close()
    assert not (z._thread and z._thread.is_alive()) and not own_windows(False), "nicht sauber beendet"
    z.move(1, 1)  # nach close() ohne Wirkung und ohne Fehler

    # 4. Normalbetrieb: für Bildschirmfotos unsichtbar
    z = overlay.Overlay()
    z.begin()
    z.move(x, y, "Nicht im Foto")
    time.sleep(0.4)
    assert len(own_windows()) >= 6 and not z.error
    count = changed(before, picture("9-aus-fotos-herausgehalten"), around, origin)
    log(f"Aus Fotos herausgehalten: {z.excluded}, {count} Punkte anders")
    assert not z.excluded or count < 60, "Zeiger ist im Foto, obwohl Windows zugesagt hat, ihn auszulassen"
    z.close()
    assert not own_windows(False)
    if root:
        root.destroy()
    log("Bilder:", OUT)
    print("ZEIGER OK", flush=True)


if __name__ == "__main__":
    try:
        main()
    except BaseException:
        import traceback
        traceback.print_exc()
        sys.stdout.flush()
        os._exit(1)
