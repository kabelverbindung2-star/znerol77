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
    "stimme": True,            # Antworten vorlesen
    "mikrofon": True,          # beim Start zuhören
    "sprechtempo": 1.05,
    "nachfrage_sekunden": 8,   # so lange braucht es nach einer Antwort kein "Jarvis"
}


def load() -> dict:
    path = data_dir() / "einstellungen.json"
    cfg = dict(DEFAULTS)
    if path.exists():
        try:
            saved = json.loads(path.read_text(encoding="utf-8-sig"))
            cfg.update({k: v for k, v in saved.items() if k in DEFAULTS})
        except (ValueError, AttributeError):
            print(f"{path} ist kaputt, ich nehme die Standardwerte.")
    else:
        path.write_text(json.dumps(DEFAULTS, indent=2, ensure_ascii=False), encoding="utf-8")
    return cfg
