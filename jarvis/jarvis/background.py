"""Unsichtbar laufen: Symbol neben der Uhr und nur ein Jarvis zur gleichen Zeit."""
import sys
import time

WINDOWS = sys.platform == "win32"


class Single:
    """Der erste Jarvis bleibt. Ein zweiter Start holt nur sein Fenster hervor."""

    def __init__(self, wait=0):
        """wait: beim Neustart so viele Sekunden warten, bis der alte Jarvis zu ist."""
        self.first = True
        if WINDOWS:
            import ctypes
            from ctypes import wintypes as w
            self.k = ctypes.WinDLL("kernel32", use_last_error=True)
            self.k.CreateEventW.restype = w.HANDLE
            self.k.CreateEventW.argtypes = [w.LPVOID, w.BOOL, w.BOOL, w.LPCWSTR]
            self.k.SetEvent.argtypes = [w.HANDLE]
            self.k.WaitForSingleObject.argtypes = [w.HANDLE, w.DWORD]
            self.k.CloseHandle.argtypes = [w.HANDLE]
            end = time.monotonic() + wait
            while True:
                self.event = self.k.CreateEventW(None, False, False, "Local\\JarvisZeigen")
                self.first = ctypes.get_last_error() != 183
                if self.first or time.monotonic() >= end:
                    break
                self.k.CloseHandle(self.event)
                time.sleep(0.3)
            if not self.first:
                self.k.SetEvent(self.event)

    def show_requested(self) -> bool:
        return WINDOWS and self.k.WaitForSingleObject(self.event, 0) == 0


def picture(size: int):
    """Das Jarvis-Symbol."""
    from PIL import Image, ImageDraw
    img = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.ellipse((24, 24, 488, 488), fill="#0d1f2e", outline="#2fb8e6", width=40)
    draw.line([(304, 128), (304, 320), (256, 376), (192, 352)], fill="#46e6a8", width=56, joint="curve")
    return img.resize((size, size), Image.LANCZOS)


def tray(show, toggle_mic, mic_on, quit_app):
    """Symbol neben der Uhr. Gibt None zurück, wenn das nicht geht (dann bleibt das Fenster sichtbar)."""
    if not WINDOWS:
        return None
    try:
        import pystray
        img = picture(64)
        icon = pystray.Icon("Jarvis", img, "Jarvis hört zu", pystray.Menu(
            pystray.MenuItem("Fenster zeigen", lambda *_: show(), default=True),
            pystray.MenuItem("Mikrofon", lambda *_: toggle_mic(), checked=lambda _: mic_on()),
            pystray.MenuItem("Beenden", lambda *_: quit_app())))
        icon.run_detached()
        return icon
    except Exception as e:
        print("Kein Symbol neben der Uhr:", e)
        return None
