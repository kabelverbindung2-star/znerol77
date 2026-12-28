"""Alles, was den Windows-PC wirklich anfasst."""
import base64
import ctypes
import difflib
import io
import json
import os
import re
import subprocess
import sys
import time
import webbrowser
from urllib.parse import urlsplit

from . import elements
from .overlay import monitor_at, monitors

WINDOWS = sys.platform == "win32"
NO_WINDOW = 0x08000000 if WINDOWS else 0
MAX_EDGE = 1440  # Screenshots so verkleinern, dass Claude Koordinaten genau trifft

TERMINALS = {"cmd.exe", "powershell.exe", "pwsh.exe", "windowsterminal.exe", "conhost.exe", "openconsole.exe",
             "wsl.exe", "bash.exe", "mintty.exe", "regedit.exe", "powershell_ise.exe", "code.exe"}
# Hier startet Getipptes Programme (Startmenü-Suche, Ausführen, Explorer-Adresszeile).
LAUNCHERS = {"explorer.exe", "searchhost.exe", "startmenuexperiencehost.exe", "searchapp.exe",
             "powertoys.powerlauncher.exe"}


class DesktopError(Exception):
    pass


def init_dpi():
    if WINDOWS:
        try:
            ctypes.windll.user32.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4))
        except (AttributeError, OSError):
            ctypes.windll.user32.SetProcessDPIAware()


def run_powershell(command: str, timeout=60) -> str:
    # -EncodedCommand: keine Probleme mit Anführungszeichen und Umlauten
    script = "$ProgressPreference='SilentlyContinue';[Console]::OutputEncoding=[Text.Encoding]::UTF8;" + command
    encoded = base64.b64encode(script.encode("utf-16-le")).decode()
    try:
        r = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded],
                           capture_output=True, timeout=timeout, creationflags=NO_WINDOW)
    except subprocess.TimeoutExpired:
        raise DesktopError(f"Befehl nach {timeout} Sekunden abgebrochen.")
    out = r.stdout.decode("utf-8", "replace").strip()
    err = r.stderr.decode("utf-8", "replace").strip()
    text = out + (f"\n[Fehler, Code {r.returncode}] {err}" if r.returncode or err else "")
    return text or "Fertig, keine Ausgabe."


# ---------- Programme ----------
_apps, _apps_at = [], 0.0


def installed_apps() -> list[dict]:
    global _apps, _apps_at
    if not _apps or time.monotonic() - _apps_at > 600:
        raw = run_powershell("ConvertTo-Json -Compress @(Get-StartApps | Select-Object Name,AppID)")
        try:
            _apps = json.loads(raw)
        except ValueError:
            raise DesktopError("Konnte die Programmliste nicht lesen: " + raw[:200])
        _apps_at = time.monotonic()
    return _apps


def _norm(s: str) -> str:
    return re.sub(r"[^a-z0-9äöüß]+", " ", s.lower()).strip()


def find_app(name: str, apps: list[dict]):
    """Bestes installiertes Programm oder None. Deinstaller werden nie genommen."""
    want, best = _norm(name), (0.0, None)
    if not want:
        return None
    for app in apps:
        have = _norm(app["Name"])
        if re.search(r"uninstall|deinstall|entfernen", have):
            continue
        if have == want:
            score = 1.0
        elif f" {want} " in f" {have} ":
            score = 0.95 - len(have) / 1000 - (0 if have.startswith(want) else 0.05)
        else:
            score = difflib.SequenceMatcher(None, want, have).ratio()
            score = score * 0.9 if score >= 0.78 else 0
        if score > best[0]:
            best = (score, app)
    return best[1]


def open_app(name: str) -> str:
    app = find_app(name, installed_apps())
    if not app:
        raise DesktopError(f"Kein Programm gefunden, das zu „{name}“ passt.")
    subprocess.Popen(["explorer.exe", "shell:AppsFolder\\" + app["AppID"]])
    return f"{app['Name']} wird geöffnet."


def browsers() -> list[dict]:
    """Installierte Browser mit Pfad, aus der Windows-Registrierung."""
    import winreg
    found = {}
    for root in (winreg.HKEY_CURRENT_USER, winreg.HKEY_LOCAL_MACHINE):
        try:
            with winreg.OpenKey(root, r"SOFTWARE\Clients\StartMenuInternet") as key:
                for i in range(winreg.QueryInfoKey(key)[0]):
                    sub = winreg.EnumKey(key, i)
                    try:
                        name = winreg.QueryValue(key, sub) or sub
                        exe = winreg.QueryValue(key, sub + r"\shell\open\command").strip()
                    except OSError:
                        continue
                    exe = exe.split('"')[1] if exe.startswith('"') else exe
                    if os.path.isfile(exe):
                        found.setdefault(name, {"Name": name, "AppID": exe})
        except OSError:
            pass
    return list(found.values())


def open_url(url: str, browser: str = "") -> str:
    if "://" not in url:
        url = "https://" + url
    parts = urlsplit(url)
    if parts.scheme not in ("http", "https") or not parts.hostname:
        raise DesktopError("Nur http- und https-Adressen sind erlaubt.")
    if browser:
        app = find_app(browser, browsers())
        if not app:
            raise DesktopError(f"Browser „{browser}“ nicht gefunden.")
        subprocess.Popen([app["AppID"], url])
        return f"{url} wird in {app['Name']} geöffnet."
    webbrowser.open(url)
    return f"{url} wird geöffnet."


# ---------- Fenster ----------
def _user32():
    from ctypes import wintypes as w
    u = ctypes.WinDLL("user32", use_last_error=True)
    u.GetForegroundWindow.restype = w.HWND
    u.WindowFromPoint.argtypes, u.WindowFromPoint.restype = [w.POINT], w.HWND
    u.GetWindowThreadProcessId.argtypes = [w.HWND, ctypes.POINTER(w.DWORD)]
    u.GetWindowTextW.argtypes = [w.HWND, w.LPWSTR, ctypes.c_int]
    u.IsWindowVisible.argtypes = u.IsIconic.argtypes = u.SetForegroundWindow.argtypes = [w.HWND]
    u.ShowWindow.argtypes = [w.HWND, ctypes.c_int]
    u.PostMessageW.argtypes = [w.HWND, w.UINT, w.WPARAM, w.LPARAM]
    return u


def _process(hwnd) -> tuple[int, str]:
    from ctypes import wintypes as w
    pid = w.DWORD()
    _user32().GetWindowThreadProcessId(hwnd, ctypes.byref(pid))
    k = ctypes.WinDLL("kernel32")
    k.OpenProcess.restype = w.HANDLE
    k.QueryFullProcessImageNameW.argtypes = [w.HANDLE, w.DWORD, w.LPWSTR, ctypes.POINTER(w.DWORD)]
    k.CloseHandle.argtypes = [w.HANDLE]
    handle = k.OpenProcess(0x1000, False, pid.value)
    if not handle:
        return pid.value, ""
    buf, size = ctypes.create_unicode_buffer(1024), w.DWORD(1024)
    k.QueryFullProcessImageNameW(handle, 0, buf, ctypes.byref(size))
    k.CloseHandle(handle)
    return pid.value, os.path.basename(buf.value).lower()


def process_of(hwnd) -> tuple[int, str]:
    return _process(hwnd)


def foreground() -> tuple[int, str]:
    hwnd = _user32().GetForegroundWindow()
    return _process(hwnd) if hwnd else (0, "")


def foreground_window() -> tuple[int, str]:
    u = _user32()
    hwnd, buf = u.GetForegroundWindow(), ctypes.create_unicode_buffer(300)
    if hwnd:
        u.GetWindowTextW(hwnd, buf, 300)
    return hwnd or 0, buf.value


def title_at(x: int, y: int) -> str:
    from ctypes import wintypes as w
    u = _user32()
    u.GetAncestor.argtypes, u.GetAncestor.restype = [w.HWND, w.UINT], w.HWND
    hwnd, buf = u.WindowFromPoint(w.POINT(x, y)), ctypes.create_unicode_buffer(300)
    if hwnd:
        u.GetWindowTextW(u.GetAncestor(hwnd, 2), buf, 300)
    return buf.value


def owner_at(x: int, y: int) -> int:
    from ctypes import wintypes as w
    u = _user32()
    u.GetAncestor.argtypes, u.GetAncestor.restype = [w.HWND, w.UINT], w.HWND
    hwnd = u.WindowFromPoint(w.POINT(x, y))
    # Oberstes Fenster fragen: Der Inhalt von WebView2 gehört einem anderen Prozess als das Fenster
    return _process(u.GetAncestor(hwnd, 2))[0] if hwnd else 0


def window_rect(hwnd) -> tuple[int, int, int, int]:
    from ctypes import wintypes as w
    rect = w.RECT()
    # Ohne den unsichtbaren Rand, den Windows um Fenster legt
    if ctypes.WinDLL("dwmapi").DwmGetWindowAttribute(w.HWND(hwnd), 9, ctypes.byref(rect), ctypes.sizeof(rect)):
        ctypes.WinDLL("user32").GetWindowRect(w.HWND(hwnd), ctypes.byref(rect))
    return rect.left, rect.top, rect.right, rect.bottom


def active_monitor() -> dict:
    """Monitor mit dem aktiven Fenster."""
    left, top, right, bottom = window_rect(foreground_window()[0])
    return monitor_at((left + right) // 2, (top + bottom) // 2)


def bell():
    if WINDOWS:
        ctypes.WinDLL("user32").MessageBeep(0x40)


def open_mic_settings():
    if WINDOWS:
        os.startfile("ms-settings:privacy-microphone")


def windows() -> list[tuple[int, str, str]]:
    from ctypes import wintypes as w
    u, found = _user32(), []

    @ctypes.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
    def visit(hwnd, _):
        if u.IsWindowVisible(hwnd):
            buf = ctypes.create_unicode_buffer(300)
            u.GetWindowTextW(hwnd, buf, 300)
            if buf.value:
                pid, exe = _process(hwnd)
                if pid != os.getpid() and buf.value != "Program Manager":
                    found.append((hwnd, buf.value, exe))
        return True

    u.EnumWindows(visit, 0)
    return found


def find_window(name: str):
    want = _norm(name)
    for hwnd, title, exe in windows():
        if want and (want in _norm(title) or want in _norm(exe.removesuffix(".exe"))):
            return hwnd, title
    raise DesktopError(f"Kein offenes Fenster passt zu „{name}“.")


def focus(hwnd):
    import pyautogui
    u = _user32()
    if u.IsIconic(hwnd):
        u.ShowWindow(hwnd, 9)
    if not u.SetForegroundWindow(hwnd):
        pyautogui.press("alt")  # Windows erlaubt den Wechsel sonst nicht immer
        u.SetForegroundWindow(hwnd)


def close(hwnd):
    _user32().PostMessageW(hwnd, 0x0010, 0, 0)  # WM_CLOSE: Programm darf noch nach Speichern fragen


element_at, focused_element, window_elements = elements.at, elements.focused, elements.in_window


# ---------- Bildschirm, Maus, Tastatur ----------
_scale, _origin, _shown = 1.0, (0, 0), 1


def fit(width: int, height: int) -> float:
    return max(1.0, max(width, height) / MAX_EDGE)


def screenshot(number: int | None = None) -> tuple[str, int, int]:
    """Ein Monitor als JPEG (base64) mit Breite und Höhe des Bildes. Ohne Nummer der mit dem aktiven Fenster."""
    global _scale, _origin, _shown
    import mss
    from PIL import Image
    screen = next((m for m in monitors() if m["index"] == number), None) if number else active_monitor()
    if not screen:
        raise DesktopError(f"Monitor {number} gibt es nicht.")
    with mss.mss() as grabber:
        shot = grabber.grab({k: screen[k] for k in ("left", "top", "width", "height")})
    _origin, _shown = (screen["left"], screen["top"]), screen["index"]
    img = Image.frombytes("RGB", shot.size, shot.rgb)
    _scale = fit(*img.size)
    img = img.resize((round(img.width / _scale), round(img.height / _scale)), Image.LANCZOS)
    buf = io.BytesIO()
    img.save(buf, "JPEG", quality=80)
    return base64.b64encode(buf.getvalue()).decode(), img.width, img.height


def to_screen(x, y) -> tuple[int, int]:
    return _origin[0] + round(float(x) * _scale), _origin[1] + round(float(y) * _scale)


def shown_monitor() -> int:
    return _shown


def mouse() -> tuple[int, int]:
    return tuple(_gui().position())


def set_mouse(x, y):
    ctypes.WinDLL("user32").SetCursorPos(int(x), int(y))


def _gui():
    import pyautogui
    pyautogui.FAILSAFE = True  # Maus in eine Bildschirmecke = Not-Aus
    pyautogui.PAUSE = 0.05
    return pyautogui


def click(x: int, y: int, button="left", double=False):
    _gui().click(x, y, clicks=2 if double else 1, interval=0.08, button=button)


def scroll(amount: int):
    _gui().scroll(max(-20, min(20, amount)) * 120)


def press(keys: list[str]):
    _gui().hotkey(*keys)


class _CursorInfo(ctypes.Structure):
    _fields_ = [("size", ctypes.c_uint32), ("flags", ctypes.c_uint32), ("cursor", ctypes.c_void_p),
                ("x", ctypes.c_int32), ("y", ctypes.c_int32)]


def _nudge():
    """Maus um einen Punkt hin und her: erst dann aktualisiert Windows, ob der Zeiger sichtbar ist."""
    send = ctypes.WinDLL("user32").SendInput
    send.argtypes = [ctypes.c_uint, ctypes.POINTER(Input), ctypes.c_int]
    for dx in (1, -1):
        event = Input(type=0)
        event.u.mi = _Mouse(dx, 0, 0, 1, 0, 0)
        send(1, ctypes.byref(event), ctypes.sizeof(Input))
        time.sleep(0.03)


def cursor_state() -> dict:
    from ctypes import wintypes as w
    u = ctypes.WinDLL("user32")
    _nudge()
    info, clip = _CursorInfo(size=ctypes.sizeof(_CursorInfo)), w.RECT()
    u.GetCursorInfo(ctypes.byref(info))
    u.GetClipCursor(ctypes.byref(clip))
    desktop_size = u.GetSystemMetrics(78), u.GetSystemMetrics(79)  # alle Bildschirme zusammen
    return {"zeiger": info.flags == 1 and bool(info.cursor),
            "gefangen": (clip.right - clip.left, clip.bottom - clip.top) < desktop_size
            or clip.bottom - clip.top < desktop_size[1]}


def cursor_visible() -> bool:
    """Falsch, solange ein Spiel die Maus eingefangen oder versteckt hat."""
    state = cursor_state()
    return state["zeiger"] and not state["gefangen"]


VK = {"left": 0x25, "up": 0x26, "right": 0x27, "down": 0x28, "space": 0x20, "enter": 0x0D, "esc": 0x1B, "tab": 0x09,
      "shift": 0x10, "ctrl": 0x11, "backspace": 0x08}
VK |= {c: ord(c.upper()) for c in "abcdefghijklmnopqrstuvwxyz0123456789"}


def game_keys(keys: list[str], seconds=0.06):
    """Hält Tasten zusammen gedrückt. Mit Scancode, weil Spiele die Taste sonst oft nicht erkennen."""
    user32 = ctypes.WinDLL("user32")
    user32.SendInput.argtypes = [ctypes.c_uint, ctypes.POINTER(Input), ctypes.c_int]
    codes = [VK[k] for k in keys]

    def send(vk, up):
        event = Input(type=1)
        flags = (1 if 0x25 <= vk <= 0x28 else 0) | (2 if up else 0)  # Pfeile sind „extended“
        event.u.ki = _Key(vk, user32.MapVirtualKeyW(vk, 0), flags, 0, 0)
        user32.SendInput(1, ctypes.byref(event), ctypes.sizeof(Input))
    try:
        for vk in codes:
            send(vk, False)
        time.sleep(seconds)
    finally:
        for vk in reversed(codes):
            send(vk, True)  # nie eine Taste hängen lassen


class _Key(ctypes.Structure):
    _fields_ = [("vk", ctypes.c_uint16), ("scan", ctypes.c_uint16), ("flags", ctypes.c_uint32),
                ("time", ctypes.c_uint32), ("extra", ctypes.c_size_t)]


class _Mouse(ctypes.Structure):  # nur für die richtige Größe der Union
    _fields_ = [("dx", ctypes.c_int32), ("dy", ctypes.c_int32), ("data", ctypes.c_uint32),
                ("flags", ctypes.c_uint32), ("time", ctypes.c_uint32), ("extra", ctypes.c_size_t)]


class _Union(ctypes.Union):
    _fields_ = [("ki", _Key), ("mi", _Mouse)]


class Input(ctypes.Structure):
    _fields_ = [("type", ctypes.c_uint32), ("u", _Union)]


def type_text(text: str):
    """Tippt als Unicode, damit Umlaute und Emojis bei jeder Tastatur stimmen."""
    gui = _gui()
    send = ctypes.WinDLL("user32", use_last_error=True).SendInput
    send.argtypes = [ctypes.c_uint, ctypes.POINTER(Input), ctypes.c_int]
    for char in text.replace("\r\n", "\n"):
        gui.failSafeCheck()
        if char in "\n\t":
            gui.press("enter" if char == "\n" else "tab")
            continue
        raw = char.encode("utf-16-le")
        for i in range(0, len(raw), 2):
            unit = int.from_bytes(raw[i:i + 2], "little")
            events = (Input * 2)()
            for event, flags in zip(events, (4, 4 | 2)):  # KEYEVENTF_UNICODE, + KEYUP
                event.type = 1
                event.u.ki = _Key(0, unit, flags, 0, 0)
            if send(2, events, ctypes.sizeof(Input)) != 2:
                raise DesktopError("Windows hat das Tippen blockiert (vielleicht ein Admin-Fenster).")
        time.sleep(0.005)
