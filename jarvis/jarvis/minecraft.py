"""Spielt Minecraft über den Hol-Bot der eigenen Mod (Survival-Helfer): Befehl in den Chat, Antwort aus dem Log.

Claude ist für Bild-für-Bild-Steuerung viel zu langsam. Der Bot in der Mod läuft, gräbt und kämpft selbst.
"""
import re
import threading
import time
from pathlib import Path

from . import desktop

COMMAND = re.compile(r"!(hol|haus|baue|craft|farm|jagen|verstauen)( [^\n\r]{1,200})?$", re.I)
# Kampf gegen Spieler, fremde Basen und Cheat-Stufen startet der Nutzer selbst.
FORBIDDEN = re.compile(r"\b(pvp|spieler\w*|players?|basen?[ -]?such\w*|such\w*( \w+){0,3} basen?|modus|cheats?|server)\b",
                       re.I)
LINE = re.compile(r"\[CHAT\] \[(?:Hol-Bot|Helfer|Craften)\] (.+)")
IMPORTANT = re.compile(r"fertig|gestoppt|geschafft|gestorben|\btot\b|besiegt|durchgespielt|voll\b|hilfe|\?$", re.I)
SINGLE = re.compile(r"singleplayer|einzelspieler", re.I)
WINDOW = re.compile(r"^Minecraft\b")


class MinecraftError(Exception):
    pass


def clean(command: str) -> str:
    """Prüft einen Bot-Befehl. Alles andere würde für alle sichtbar im Chat landen."""
    command = re.sub(r"\s+", " ", command).strip()
    if not COMMAND.fullmatch(command):
        raise MinecraftError("Nur Bot-Befehle gehen, z. B. !hol eisen 8, !haus, !craft torch 16, !hol stop.")
    if FORBIDDEN.search(command):
        raise MinecraftError("Gesperrt: Kampf gegen Spieler, Basen-Suche und Cheat-Stufen startet der Nutzer selbst.")
    return command


GUARD = re.compile(r"\b(pass auf|aufpassen|attackier\w*|angreif\w*|angegriffen|beschütz\w*|verteidig\w*)\b")


def spoken(text: str) -> str | None:
    """Einfacher Satz -> Bot-Befehl. None = nichts für den Bot, oder so schwer, dass Claude es übernimmt."""
    t = re.sub(r"\s+", " ", re.sub(r"[.!?,]", " ", text)).strip().lower()
    t = re.sub(r"\bmin[ei][ck]raft\b", "minecraft", t.replace("minekraft", "minecraft"))
    t = re.sub(r"\b(?:der |dem |den )?(?:hol|holz|wohl)[ -]?bot\b", "bot", t)
    if not re.search(r"\b(minecraft|bot)\b", t):
        return None
    if re.search(r"\b(öffne|starte|installier\w*|was|wie|warum|wer|wann|video\w*|musik|youtube|google|such auf)\b", t):
        return None
    # Mehrere Wünsche auf einmal, z. B. „spiel und pass auf, dass mich niemand angreift“: das plant Claude
    if len(t.split()) > 9 or GUARD.search(t) or re.search(r"\b(und|dann|danach|aber|wenn|damit|dass|ohne)\b", t):
        return None
    t = re.sub(r"\b(auf|an) (meinem|dem) (computer|pc)\b|\bjetzt\b", " ", t)
    t = re.sub(r"\s+", " ", t).strip()
    t = re.sub(r"\b(in |im )?minecraft\b|^(sag|sage) (dem )?bot|\bbot\b|\b(bitte|mal|soll|für mich|mir|uns)\b", " ", t)
    t = re.sub(r"\s+", " ", t).strip()
    if re.fullmatch(r"(stopp?|hör auf|aufhören|halt|anhalten|pause)", t):
        return "!hol stop"
    if re.fullmatch(r"(spiele?|zocke?)( weiter| alleine?)?", t):
        return "!hol besser"
    if re.fullmatch(r"(spiele?|zocke?)?( )?(durch|durchspielen)", t):
        return "!hol durchspielen"
    if re.fullmatch(r"baue?n?( ein)?( kleines| schönes)? haus|haus bauen", t):
        return "!haus"
    t = re.sub(r"^(der|die|das|dass|den|er) ", "", t)
    t = re.sub(r"^(hole?|besorge?|farme?) ", "", t)
    t = re.sub(r" (holen|besorgen|abbauen)$", "", t)
    t = re.sub(r"^(\d+) (\w+)$", r"\2 \1", t)  # „10 holz“ -> „holz 10“, so steht es in der Mod-Anleitung
    return f"!hol {t}" if t else None


def find_window():
    for hwnd, title, exe in desktop.windows():
        if WINDOW.match(title) and exe in ("javaw.exe", "java.exe"):
            return hwnd, title
    return None


def game_dir(hwnd) -> Path | None:
    """Spielordner aus der Startzeile. PowerShell gibt nur den Ordner aus, nie das Anmelde-Token daneben."""
    pid = desktop.process_of(hwnd)[0]
    out = desktop.run_powershell(
        f"$c=(Get-CimInstance Win32_Process -Filter 'ProcessId={int(pid)}').CommandLine;"
        "if($c -match '--gameDir\\s+(?:\"([^\"]+)\"|(\\S+))'){\"DIR=$($Matches[1])$($Matches[2])\"}")
    m = re.search(r"^DIR=(.+)$", out, re.M)
    path = Path(m[1].strip()) if m else Path.home() / "AppData/Roaming/.minecraft"
    return path if path.is_dir() else None


class Minecraft:
    def __init__(self, announce, window=find_window, folder=game_dir, pc=desktop):
        self.announce, self.window, self.folder, self.pc = announce, window, folder, pc
        self.log = None
        self.watching = threading.Event()
        self.lock = threading.Lock()

    def running(self) -> bool:
        return bool(self.window())

    def status(self) -> str:
        """'fehlt', 'menue', 'allein' oder 'server'"""
        found = self.window()
        if not found:
            return "fehlt"
        if " - " not in found[1]:
            return "menue"
        return "allein" if SINGLE.search(found[1]) else "server"

    def _open_log(self, hwnd):
        folder = self.folder(hwnd)
        log = folder and folder / "logs" / "latest.log"
        if not log or not log.is_file():
            raise MinecraftError("Ich finde das Minecraft-Log nicht und kann nicht prüfen, ob die Mod läuft.")
        with open(log, encoding="utf-8", errors="replace") as f:
            # Die Mod-Liste steht am Anfang. Ohne Mod ginge der Befehl an alle im Chat.
            if "survivalhelfer" not in f.read(400_000).lower():
                raise MinecraftError("Die Mod Survival-Helfer läuft nicht, ohne sie kann ich nicht mitspielen.")
        self.log = log

    def _wait_cursor(self, visible: bool, seconds=1.5) -> bool:
        end = time.monotonic() + seconds
        while time.monotonic() < end:
            if self.pc.cursor_visible() == visible:
                return True
            time.sleep(0.05)
        return False

    def send(self, command: str) -> str:
        """Schickt einen Befehl und gibt die ersten Antworten des Bots zurück."""
        command = clean(command)
        with self.lock:
            found = self.window()
            if not found:
                raise MinecraftError("Minecraft läuft nicht. Öffne es und geh in deine Welt.")
            hwnd, title = found
            if " - " not in title:
                raise MinecraftError("Du bist noch im Hauptmenü. Geh erst in deine Welt.")
            self._open_log(hwnd)
            start = self.log.stat().st_size
            self.pc.focus(hwnd)
            time.sleep(0.3)
            if self.pc.foreground_window()[0] != hwnd:
                raise MinecraftError("Ich bekomme das Minecraft-Fenster nicht nach vorn.")
            # Im Spiel ist der Mauszeiger versteckt, in Menüs sichtbar. So wird nie blind getippt.
            if self.pc.cursor_visible():
                self.pc.game_keys(["esc"])
                if not self._wait_cursor(False):
                    raise MinecraftError("In Minecraft ist ein Menü offen. Mach es zu und sag es nochmal.")
            self.pc.game_keys(["t"])
            if not self._wait_cursor(True):
                raise MinecraftError("Der Chat geht nicht auf. Er muss auf der Taste T liegen.")
            time.sleep(0.15)
            if self.pc.foreground_window()[0] != hwnd:
                raise MinecraftError("Das Fenster hat gewechselt, ich habe nichts getippt.")
            self.pc.type_text(command)
            self.pc.game_keys(["enter"])
        time.sleep(1.5)
        _, lines = self.read(start)
        if not command.lower().startswith("!hol stop"):
            self._watch(self.log.stat().st_size)
        else:
            self.watching.clear()
        return " ".join(lines[-4:]) or "Abgeschickt, der Bot hat noch nichts geantwortet."

    def read(self, position: int) -> tuple[int, list[str]]:
        size = self.log.stat().st_size
        if size < position:  # Spiel wurde neu gestartet
            position = 0
        with open(self.log, "rb") as f:
            f.seek(position)
            data = f.read(200_000)
        data = data[:data.rfind(b"\n") + 1]  # halbe Zeilen beim nächsten Mal
        found = [m[1].strip() for line in data.decode("utf-8", "replace").splitlines() if (m := LINE.search(line))]
        return position + len(data), found

    def _watch(self, position):
        """Sagt Bescheid, wenn der Bot fertig ist, stoppt oder etwas fragt."""
        if self.watching.is_set():
            return
        self.watching.set()

        def loop():
            nonlocal position
            last, said = "", 0.0
            while self.watching.is_set() and self.running():
                time.sleep(2)
                try:
                    position, lines = self.read(position)
                except OSError:
                    break
                news = [x for x in lines if IMPORTANT.search(x)]
                if news and news[-1] != last and time.monotonic() - said > 15:
                    last, said = news[-1], time.monotonic()
                    self.announce(f"Minecraft: {last[:200]}")
            self.watching.clear()
        threading.Thread(target=loop, daemon=True).start()
