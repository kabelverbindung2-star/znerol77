"""Strg+Alt+J überall in Windows: sprechen ohne „Jarvis“, oder stoppen, wenn er gerade arbeitet."""
import ctypes
import sys
import threading


def start(callback, on_error=print):
    if sys.platform != "win32":
        return

    def loop():
        from ctypes import wintypes as w
        user32 = ctypes.WinDLL("user32")
        if not user32.RegisterHotKey(None, 1, 0x0001 | 0x0002 | 0x4000, ord("J")):
            return on_error("Strg+Alt+J ist schon von einem anderen Programm belegt.")
        msg = w.MSG()
        while user32.GetMessageW(ctypes.byref(msg), None, 0, 0) > 0:
            if msg.message == 0x0312:
                callback()
    threading.Thread(target=loop, daemon=True).start()
