"""Einstellungen und Ordner."""
import json
import os
from pathlib import Path


def data_dir() -> Path:
    base = Path(os.environ.get("LOCALAPPDATA") or Path.home() / ".local" / "share")
    path = base / "Jarvis"
    path.mkdir(parents=True, exist_ok=True)
    return path


DEFAULTS = {
    "modell": "sonnet",        # Claude-Modell: sonnet (schnell) oder opus (stärker)
    "vorlesen": False,         # Antworten laut sprechen
    "steuern_immer": False,    # Bildschirm, Maus und Tastatur ohne Nachfrage
    "zeiger": True,            # Jarvis-Zeiger und Hinweise auf dem Bildschirm
    "mikrofon": True,          # beim Start zuhören
    "rufname": [],             # angelernt: so klingt „Jarvis“ beim Nutzer
    "updates": True,           # neue Versionen von selbst holen
    "mikrofon_name": "",       # leer = Standard-Mikrofon von Windows
    "sprechtempo": 1.05,
    "nachfrage_sekunden": 8,   # so lange braucht es nach einer Antwort kein "Jarvis"
}


def load() -> dict:
    path = data_dir() / "einstellungen.json"
    cfg = json.loads(json.dumps(DEFAULTS))
    if path.exists():
        try:
            saved = json.loads(path.read_text(encoding="utf-8-sig"))
            cfg.update({k: v for k, v in saved.items() if k in DEFAULTS})
        except (ValueError, AttributeError):
            print(f"{path} ist kaputt, ich nehme die Standardwerte.")
    else:
        path.write_text(json.dumps(DEFAULTS, indent=2, ensure_ascii=False), encoding="utf-8")
    return cfg


def save(cfg: dict):
    (data_dir() / "einstellungen.json").write_text(json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8")


def notes(new: list[str] | None = None) -> list[str]:
    """Gemerkte Sätze lesen, mit new überschreiben."""
    path = data_dir() / "gemerkt.txt"
    if new is not None:
        path.write_text("\n".join(new), encoding="utf-8")
    return path.read_text(encoding="utf-8").splitlines() if path.exists() else []


RUN_KEY = r"Software\Microsoft\Windows\CurrentVersion\Run"


def autostart(on: bool | None = None) -> bool:
    """Startet Jarvis mit Windows? on=True/False schaltet um."""
    import sys
    if sys.platform != "win32":
        return False
    import winreg
    with winreg.CreateKeyEx(winreg.HKEY_CURRENT_USER, RUN_KEY, access=winreg.KEY_ALL_ACCESS) as key:
        if on:
            exe = Path(sys.executable).with_name("pythonw.exe")
            start = Path(__file__).resolve().parent.parent / "start.pyw"
            winreg.SetValueEx(key, "Jarvis", 0, winreg.REG_SZ, f'"{exe}" "{start}" --versteckt')
        elif on is False:
            try:
                winreg.DeleteValue(key, "Jarvis")
            except FileNotFoundError:
                pass
        try:
            return bool(winreg.QueryValueEx(key, "Jarvis")[0])
        except FileNotFoundError:
            return False


if __name__ == "__main__":  # vom Installationsprogramm: python -m jarvis.config autostart
    autostart(True)
