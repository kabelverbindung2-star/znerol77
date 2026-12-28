"""Startet Jarvis ohne schwarzes Fenster, spielt geladene Updates ein und nimmt kaputte wieder zurück.

Der Teil fürs Zurücknehmen steht mit Absicht hier und nicht im Paket: Er muss auch gehen, wenn das Update kaputt ist.
"""
import os
import shutil
import subprocess
import sys
import time
import traceback
from pathlib import Path

ROOT = Path(__file__).resolve().parent
NEW, OLD = ROOT / "update-neu", ROOT / "update-alt"
VERSION, BAD = ROOT / "version.txt", ROOT / "update-kaputt.txt"


def remove(path):
    shutil.rmtree(path) if path.is_dir() else path.unlink(missing_ok=True)


def install_packages(file):
    python = Path(sys.executable).with_name("python.exe" if os.name == "nt" else "python")
    subprocess.run([str(python), "-m", "pip", "install", "--quiet", "--disable-pip-version-check", "-r", str(file)],
                   check=True, timeout=900, creationflags=0x08000000 if os.name == "nt" else 0)


def rollback():
    """Alte Version zurückholen und die neue nicht noch einmal versuchen."""
    if VERSION.exists() and (OLD / "jarvis").exists():
        BAD.write_text(VERSION.read_text())
    requirements = OLD / "requirements.txt"
    changed = requirements.exists() and requirements.read_bytes() != (ROOT / "requirements.txt").read_bytes()
    for item in list(OLD.iterdir()):
        if item.name != "versuche":
            remove(ROOT / item.name)
            shutil.move(item, ROOT / item.name)
    if changed:
        install_packages(ROOT / "requirements.txt")
    remove(OLD)


def apply():
    if (NEW / "requirements.txt").read_bytes() != (ROOT / "requirements.txt").read_bytes():
        try:
            install_packages(NEW / "requirements.txt")
        except Exception:
            BAD.write_text((NEW / "version.txt").read_text())
            remove(NEW)
            install_packages(ROOT / "requirements.txt")
            return
    if OLD.exists():
        remove(OLD)
    OLD.mkdir()
    try:
        for item in list(NEW.iterdir()):
            if (ROOT / item.name).exists():
                shutil.move(ROOT / item.name, OLD / item.name)
            shutil.move(item, ROOT / item.name)
    except Exception:
        rollback()
    remove(NEW)


def update():
    if NEW.exists():
        apply()
    elif OLD.exists():  # Update läuft auf Probe. Jarvis löscht den Ordner, sobald alles stabil läuft.
        tries = OLD / "versuche"
        if tries.exists():
            rollback()
        else:
            tries.touch()


def log():
    """Technisches Protokoll für die Fehlersuche. Befehle und gehörte Sätze stehen nicht darin."""
    from jarvis.config import data_dir

    class Log:
        def __init__(self):
            self.file, self.fresh = open(data_dir() / "protokoll.txt", "w", encoding="utf-8", buffering=1), True

        def write(self, text):
            for line in text.splitlines(True):
                self.file.write((time.strftime("%H:%M:%S ") if self.fresh else "") + line)
                self.fresh = line.endswith("\n")

        def flush(self):
            self.file.flush()
    sys.stdout = sys.stderr = Log()
    print("Start", sys.version.split()[0], VERSION.read_text() if VERSION.exists() else "")


def run():
    from jarvis.background import Single
    single = Single(wait=30 if "--neustart" in sys.argv else 0)
    if not single.first:
        return
    update()
    log()
    for name in [n for n in sys.modules if n.split(".")[0] == "jarvis"]:
        del sys.modules[name]  # nach dem Update frisch laden
    from jarvis.app import main
    main(single)


if __name__ == "__main__":
    os.chdir(ROOT)
    sys.path.insert(0, str(ROOT))
    try:
        run()
    except Exception:
        error = traceback.format_exc()
        if OLD.exists():
            rollback()
            subprocess.Popen([sys.executable, str(ROOT / "start.pyw"), "--neustart", *sys.argv[1:]])
        else:
            from tkinter import messagebox
            messagebox.showerror("Jarvis startet nicht", error[-1500:])
