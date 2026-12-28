"""Das Fenster um die Oberfläche: WebView2, sonst Edge ohne Leisten."""
import logging
import os
import subprocess
import sys
import threading

from . import background, config, desktop

SIZE, SMALLEST = (460, 780), (380, 560)
COLOR = "#05080c"


class NoWindow:
    """Für Tests: nur der Server läuft."""
    visible = True

    def __init__(self, *_, **__):
        self.over = threading.Event()

    def run(self):
        self.over.wait()

    def reload(self): pass
    def show(self): self.visible = True
    def hide(self): self.visible = False
    def minimize(self): pass
    def close(self): self.over.set()


class Window(NoWindow):
    def __init__(self, url, hidden, on_close):
        super().__init__()
        self.url, self.visible, self.on_close = url + "&frame=1", not hidden, on_close
        self.view = self.edge = None
        self.closing, self.reloads = False, 0

    def run(self):
        """Läuft im Hauptthread, bis Jarvis beendet wird."""
        try:
            self._webview()
        except Exception as e:  # kein WebView2 auf diesem PC
            print("WebView2 geht nicht, ich nehme Edge:", type(e).__name__, e)
            self.view = None
        if not self.closing:
            if self.visible:
                self.show()
            self.over.wait()

    def _webview(self):
        import webview
        own_taskbar_entry()
        screen = next((m for m in desktop.monitors() if m["primary"]), None)
        room = int(screen["height"] / screen["scale"]) - 110 if screen else SIZE[1]  # Platz für die Taskleiste
        height = max(SMALLEST[1], min(SIZE[1], room))
        place = {}
        if screen:  # sonst öffnet Windows jedes Fenster ein Stück weiter unten rechts
            place = {"x": int((screen["left"] + screen["width"] / 2) / screen["scale"] - SIZE[0] / 2),
                     "y": int(screen["top"] / screen["scale"]) + max(10, (room + 50 - height) // 2)}
        self.view = webview.create_window("Jarvis", self.url, width=SIZE[0], height=height, min_size=SMALLEST, **place,
                                          hidden=not self.visible, background_color=COLOR, text_select=True)
        self.view.events.closing += self._closing
        self.view.events.before_show += self._dress
        self.view.events.loaded += lambda: print("Seite geladen")
        logging.getLogger("pywebview").addHandler(logging.StreamHandler(sys.stdout))
        webview.start(gui="edgechromium", storage_path=str(config.data_dir() / "fenster"), private_mode=True)

    def _closing(self):
        if not self.closing:
            threading.Thread(target=self.on_close, daemon=True).start()
            return False

    def _dress(self):
        """Titelleiste in der Farbe der Oberfläche und eigenes Symbol."""
        try:
            import ctypes
            from ctypes import wintypes as w
            hwnd = w.HWND(self.view.native.Handle.ToInt64())
            dwm = ctypes.WinDLL("dwmapi")
            r, g, b = (int(COLOR[i:i + 2], 16) for i in (1, 3, 5))
            for key, value in ((20, 1), (35, r | g << 8 | b << 16), (34, r | g << 8 | b << 16)):
                dwm.DwmSetWindowAttribute(hwnd, w.DWORD(key), ctypes.byref(ctypes.c_int(value)), 4)
            icon = config.data_dir() / "jarvis.ico"
            background.picture(256).save(icon, sizes=[(16, 16), (32, 32), (48, 48), (256, 256)])
            u = ctypes.WinDLL("user32")
            u.LoadImageW.restype = w.HANDLE
            u.LoadImageW.argtypes = [w.HINSTANCE, w.LPCWSTR, w.UINT, ctypes.c_int, ctypes.c_int, w.UINT]
            u.SendMessageW.argtypes = [w.HWND, w.UINT, w.WPARAM, w.LPARAM]
            for which, size in ((0, 16), (1, 48)):
                u.SendMessageW(hwnd, 0x80, which, u.LoadImageW(None, str(icon), 1, size, size, 0x10))
        except Exception as e:  # nur Aussehen
            print("Titelleiste:", e)

    def show(self):
        self.visible = True
        if self.view:
            self.view.show()
            self.view.restore()
            try:
                desktop.focus(self.view.native.Handle.ToInt64())
            except Exception as e:
                print("Fenster nach vorn:", e)
        elif not self.edge or self.edge.poll() is not None:
            app = desktop.find_app("edge", desktop.browsers()) if sys.platform == "win32" else None
            if app:
                # Eigener Ordner: nur so gehört das Fenster zu diesem Prozess und lässt sich schließen
                self.edge = subprocess.Popen([app["AppID"], f"--app={self.url}", f"--window-size={SIZE[0]},{SIZE[1]}",
                                              f"--user-data-dir={config.data_dir() / 'edge'}", "--no-first-run"])
            else:
                desktop.open_url(self.url)

    def reload(self):
        """Die Seite meldet sich nicht: neu laden, und wenn das nicht hilft, Edge nehmen."""
        self.reloads += 1
        print("Oberfläche meldet sich nicht, Versuch", self.reloads)
        if self.view and self.reloads <= 2:
            self.view.load_url(self.url)
        elif self.view and self.reloads == 3:
            old, self.view = self.view, None
            old.hide()
            self.show()

    def hide(self):
        self.visible = False
        if self.view:
            self.view.hide()
        elif self.edge:
            self._end_edge()

    def _end_edge(self):
        if self.edge and self.edge.poll() is None:
            subprocess.run(["taskkill", "/T", "/F", "/PID", str(self.edge.pid)], capture_output=True,
                           creationflags=desktop.NO_WINDOW)

    def minimize(self):
        if self.view:
            self.view.minimize()

    def close(self):
        self.closing = True
        self._end_edge()
        if self.view:
            try:
                self.view.destroy()
            except Exception as e:
                print("Fenster schließen:", e)
        self.over.set()


def own_taskbar_entry():
    """Eigener Eintrag in der Taskleiste statt „Python“."""
    if os.name == "nt":
        import ctypes
        ctypes.WinDLL("shell32").SetCurrentProcessExplicitAppUserModelID("Jarvis")
