"""Ablauf: hört zu, verteilt Aufträge, zeigt alles in der Oberfläche. Redet nicht, außer der Nutzer will es."""
import itertools
import re
import subprocess
import sys
import threading
import time
import queue

from . import background, brain, config, desktop, hotkey, update
from .brain import Brain, BrainError
from .mcp_server import serve
from .meant import correct
from .minecraft import Minecraft, MinecraftError, spoken
from .overlay import Overlay
from .quick import Done, quick
from .tools import Denied, Toolbox, describe
from .web import Web
from .window import NoWindow, Window

SILENT = re.compile(r"\W*(ok(ay)?|fertig|erledigt)?\W*", re.I)
UPDATE = re.compile(r"(update|aktualisiere?) dich( jetzt)?|(gibt es|hast du|such nach|mach) (ein(em)? )?updates?")


class App:
    def __init__(self, cfg: dict, speech=True, hidden=False, single=None, window=Window, pc=desktop):
        self.cfg, self.single = cfg, single
        self.jobs, self.ids = queue.Queue(), itertools.count(1)
        self.busy, self.follow_until, self.closed = False, 0.0, False
        self.state, self.action, self.target = "bereit", "", ""
        self.log, self.heard_text, self.progress = [], "", None
        self.pending = None                     # offene Frage: {id, text, detail, always, event, ok}
        self.voice = self.listener = None
        self.claude, self.speech_error = "prueft", ""
        self.timers = self.training = 0
        self.apps = []
        self.lock = threading.RLock()
        self.pointer = Overlay(enabled=cfg["zeiger"])
        self.box = Toolbox(self.ask, pc=pc, on_action=self.set_action, game=Minecraft(self.announce),
                           pointer=self.pointer, on_control=self._make_room)
        self.box.always = cfg["steuern_immer"]
        self.server, mcp = serve(self.box)
        self.brain = Brain(mcp, cfg["modell"])
        self.web = Web(self.snapshot, self.do)
        self.tray = background.tray(self.reveal, self.toggle_mic, self.mic_on, self.quit)
        # Mit Symbol neben der Uhr schließt X nur das Fenster, Jarvis hört weiter zu
        self.window = window(self.web.url, hidden and bool(self.tray), self.hide if self.tray else self.quit)
        self.returns = False                    # Fenster nach dem Auftrag wieder zeigen
        for job in (self._worker, self._ticker, self._check_claude, self._update_loop):
            threading.Thread(target=job, daemon=True).start()
        if speech:
            threading.Thread(target=self._start_speech, daemon=True).start()
        hotkey.start(self.talk_key, lambda e: self.show(e, "fehler"))
        confirm = threading.Timer(30, update.confirm)  # 30 Sekunden ohne Absturz: Update ist gut
        confirm.daemon = True
        confirm.start()

    # ---------- Stand für die Oberfläche ----------
    def snapshot(self):
        p = self.pending
        return {"state": self._state(), "settings": self.settings(), "log": self.log[-200:], "heard": self.heard_text,
                "question": p and {k: p[k] for k in ("id", "text", "detail", "always")}, "progress": self.progress}

    def _state(self):
        state = self.state
        if self.pending:
            state = "frage"
        elif state == "bereit" and time.monotonic() < self.follow_until:
            state = "hoert"
        elif state == "bereit" and self.listener and not self.mic_on():
            state = "aus"
        return {"state": state, "action": self.action, "target": self.target}

    def settings(self):
        c, speech = self.cfg, self.listener
        return {"mic": self.mic_on(), "mics": speech.names if speech else [], "mic_name": c["mikrofon_name"],
                "voice": c["vorlesen"], "autostart": config.autostart(), "updates": c["updates"],
                "control_always": c["steuern_immer"], "pointer": c["zeiger"], "claude": self.claude,
                "model": c["modell"], "version": update.version(), "speech_text": self.speech_error,
                "speech": "fehler" if self.speech_error else {"ok": "bereit", "stumm": "stumm", "fehler": "fehler"}.get(
                    speech.state, "laedt") if speech else "laedt"}

    def refresh(self):
        self.web.publish(type="settings", settings=self.settings())

    def _ticker(self):
        """Pegel und Zustand an die Oberfläche, solange sie jemand sieht."""
        last, mic = None, None
        seen = time.monotonic()
        while not self.closed:
            time.sleep(0.066)
            if self.single and self.single.show_requested():
                self.reveal()
            # Ein schwarzes Fenster darf nicht schwarz bleiben
            if self.web.clients or not self.window.visible:
                seen = time.monotonic()
            elif time.monotonic() - seen > 12:
                seen = time.monotonic()
                self.window.reload()
            state = self._state()
            if state != last:
                if last and last["state"] == "hoert" and state["state"] in ("bereit", "aus"):
                    self.pointer.note_end()
                last = state
                self.web.publish(type="state", **state)
            if self.listener:
                now = (self.listener.state, tuple(self.listener.names))
                if now != mic:
                    mic = now
                    self.refresh()
                if self.window.visible and self.mic_on():
                    # Wurzel: auch leise Töne sollen sich sichtbar bewegen
                    self.web.publish(type="level", mic=round(min(1.0, self.listener.level ** 0.5 * 1.3), 3))

    def show(self, text, who="jarvis", id=None):
        entry = {"id": id or next(self.ids), "who": who, "text": str(text), "time": time.strftime("%H:%M")}
        self.log = [*self.log[-199:], entry]
        self.web.publish(type="log", entry=entry)

    def set_progress(self, text=None, percent=None):
        self.progress = {"text": text, "percent": percent} if text else None
        self.web.publish(type="progress", progress=self.progress)

    def set_action(self, name, args, target=""):
        self.action, self.target = describe(name, args), target
        self.state = "arbeitet"
        self.show(self.action + (f" · {target}" if target else ""), "schritt")

    def do(self, action, value):
        """Alles, was man in der Oberfläche drücken kann."""
        switches = {"voice": "vorlesen", "updates": "updates", "control_always": "steuern_immer", "pointer": "zeiger"}
        if action in switches:
            self.cfg[switches[action]] = value is True
            config.save(self.cfg)
            self.box.always, self.pointer.enabled = self.cfg["steuern_immer"], self.cfg["zeiger"]
        elif action == "send":
            text = str(value).strip()[:8000]
            if text and not self.busy:
                self.submit(text)
        elif action == "answer":
            self.answer(value["ok"] is True, value.get("always") is True, value["id"])
        elif action == "mic":
            self.set_mic(value is True)
        elif action == "mic_name":
            self.cfg["mikrofon_name"] = str(value or "")
            config.save(self.cfg)
            if self.listener:
                self.listener.use(self.cfg["mikrofon_name"])
        elif action == "model" and value in ("sonnet", "opus"):
            self.cfg["modell"] = self.brain.model = value
            config.save(self.cfg)
            self.brain.restart()
        elif action == "autostart":
            config.autostart(value is True)
        elif action == "update_now":
            threading.Thread(target=self._update_now, daemon=True).start()
        elif action == "mic_settings":
            desktop.open_mic_settings()
        else:
            simple = {"stop": self.stop, "claude_connect": self.connect_claude, "train": self.train, "hide": self.hide,
                      "minimize": self.window.minimize, "quit": self.quit}
            if action in simple:
                simple[action]()
        self.refresh()

    # ---------- Fenster ----------
    def hide(self):
        self.returns = False
        self._visible(False)

    def reveal(self):
        self._visible(True)

    def _visible(self, on):
        (self.window.show if on else self.window.hide)()
        self.web.publish(type="visible", visible=on)

    def _make_room(self):
        """Vor Maus und Tastatur: eigenes Fenster weg, damit das richtige Programm vorn ist."""
        if self.window.visible:
            self._visible(False)
            self.returns = True
            time.sleep(0.4)

    def mic_on(self):
        return bool(self.listener and self.listener.enabled.is_set())

    # ---------- Updates ----------
    def _update_loop(self):
        time.sleep(60)
        while True:
            if self.cfg["updates"]:
                try:
                    self.fetch_update()
                except Exception as e:  # kein Internet o. Ä.: beim nächsten Mal
                    print("Update:", e)
            time.sleep(1800)

    def _update_now(self):
        try:
            if not self.fetch_update():
                self.tell("Ich bin schon auf dem neuesten Stand.")
        except Exception as e:
            self.tell(f"Update ging nicht: {e}", "fehler")

    def fetch_update(self) -> bool:
        """Lädt eine neue Version und plant den Neustart. False = schon aktuell."""
        if not update.possible():
            return False
        sha = update.latest()
        if not sha:
            return False
        self.set_progress("Lade neue Version")
        try:
            update.download(sha)
        finally:
            self.set_progress()
        self.show("Neue Version geladen. Ich starte gleich neu.")
        threading.Thread(target=self._restart_when_idle, daemon=True).start()
        return True

    def _restart_when_idle(self):
        """Nie mitten in einem Auftrag, Gespräch, Timer oder Minecraft-Auftrag neu starten."""
        while (self.busy or self.pending or self.timers or self.box.game.watching.is_set() or self.training
               or time.monotonic() < self.follow_until or self.voice and self.voice.speaking.is_set()):
            time.sleep(2)
        args = [sys.executable, str(update.ROOT / "start.pyw"), "--neustart", "--aktualisiert"]
        subprocess.Popen(args + ([] if self.window.visible else ["--versteckt"]), cwd=update.ROOT)
        self.quit()

    # ---------- Claude-Konto ----------
    def _check_claude(self):
        self.claude = "verbunden" if brain.connected() else "getrennt"
        self.refresh()
        if self.claude == "verbunden":
            self.brain.warm()
        else:
            self.show("Claude ist noch nicht verbunden. Einfache Befehle gehen trotzdem. Drück „Claude verbinden“ und "
                      "melde dich mit deinem Claude-Konto an, ein API-Schlüssel ist nicht nötig.", "fehler")

    def connect_claude(self):
        if self.claude == "laeuft":
            return
        self.claude = "laeuft"

        def run():
            try:
                brain.login()
            except Exception as e:
                self.show(f"Anmeldung ging nicht: {e}", "fehler")
            self._check_claude()
        threading.Thread(target=run, daemon=True).start()

    # ---------- Melden ----------
    def tell(self, text, kind="info"):
        """Text zeigen: in der Oberfläche und, wenn die zu ist, unten am Bildschirm."""
        self.show(text, "fehler" if kind == "fehler" else "jarvis")
        if not self.window.visible and not self.pointer.enabled and self.tray:
            self._visible(True)  # ohne Hinweise auf dem Bildschirm sähe man die Antwort sonst nie
        elif not self.window.visible or kind == "fehler":
            self.pointer.note(text, kind, min(12, 2.5 + len(text) / 18))
        if self.cfg["vorlesen"] and self.voice:
            self.state = "spricht"
            self.voice.say(text)

    def announce(self, text):
        """Von selbst etwas melden (Timer, Minecraft-Bot)."""
        self.show(text)
        self.pointer.note(text, "info", 8)
        if self.cfg["vorlesen"] and self.voice:
            threading.Thread(target=self.voice.say, args=(text,), daemon=True).start()

    def timer(self, seconds, about):
        text = f"Ich soll dich erinnern: {about}." if about else "Dein Timer ist abgelaufen."

        def ring():
            self.timers -= 1
            desktop.bell()
            self.announce(text)
        self.timers += 1
        clock = threading.Timer(seconds, ring)
        clock.daemon = True
        clock.start()

    # ---------- Erlaubnis ----------
    def ask(self, question, detail="", always=False):
        entry = {"id": next(self.ids), "text": question, "detail": detail, "always": always, "event": threading.Event(),
                 "ok": False}
        was_visible = self.window.visible
        self.pending = entry
        self.web.publish(type="question", **{k: entry[k] for k in ("id", "text", "detail", "always")})
        self._visible(True)
        desktop.bell()
        entry["event"].wait(90)  # keine Antwort = Nein
        self.pending = None
        self.web.publish(type="question_closed", id=entry["id"])
        if not was_visible:
            self._visible(False)
            time.sleep(0.3)  # das Programm von vorher ist wieder vorn
        return entry["ok"]

    def answer(self, ok: bool, always=False, id=None):
        p = self.pending
        if p and id in (None, p["id"]):
            p["ok"] = ok
            if ok and always and p["always"]:
                self.cfg["steuern_immer"] = self.box.always = True
                config.save(self.cfg)
            p["event"].set()

    # ---------- Hören ----------
    def _start_speech(self):
        try:
            threading.Thread(target=self._load_apps, daemon=True).start()
            from . import models
            models.ensure(lambda name, percent: self.set_progress(f"Lade {name}", percent))
            self.set_progress()
            from .speech import Listener, Voice
            self.voice = Voice(self.cfg["sprechtempo"])
            self.listener = Listener(self.heard, self.voice.speaking.is_set, lambda e: self.show(e, "fehler"),
                                     self.cfg["mikrofon_name"])
            if self.cfg["mikrofon"]:
                self.listener.enabled.set()
            self.listener.start()
            self.refresh()
            if "--aktualisiert" in sys.argv:
                self.announce("Ich habe mich aktualisiert.")
        except Exception as e:
            self.set_progress()
            self.speech_error = f"Sprache geht nicht, Tippen schon: {e}"
            self.show(self.speech_error, "fehler")
            self.refresh()

    def _load_apps(self):
        """Programmnamen auf diesem PC: So wird aus „Opa“ wieder „Opera“."""
        try:
            self.apps = [a["Name"] for a in self.box.pc.installed_apps()]
        except Exception as e:
            print("Programmliste:", e)

    def set_mic(self, on):
        if self.listener:
            (self.listener.enabled.set if on else self.listener.enabled.clear)()
            self.cfg["mikrofon"] = on
            config.save(self.cfg)
            self.refresh()

    def toggle_mic(self):
        self.set_mic(not self.mic_on())

    def talk_key(self):
        """Strg+Alt+J: arbeitet er, dann Stopp. Sonst zuhören, ohne dass „Jarvis“ nötig ist."""
        if self.busy:
            return self.stop()
        if self.listener:
            self.set_mic(True)
            self._listen_on()

    def _listen_on(self):
        self.follow_until = time.monotonic() + self.cfg["nachfrage_sekunden"]
        self.pointer.note("Ich höre zu", "hoert", self.cfg["nachfrage_sekunden"])

    def train(self):
        if not self.mic_on():
            return self.show("Mach zuerst das Mikrofon an.", "fehler")
        self.cfg["rufname"], self.training = [], 3
        self.show("Sag jetzt dreimal nur „Jarvis“, mit einer kurzen Pause dazwischen.")

        def late():
            if self.training:
                self._train_done()
        clock = threading.Timer(45, late)
        clock.daemon = True
        clock.start()

    def _learn(self, text):
        from .speech import learnable, split_wake
        name = learnable(text)
        self.training -= 1
        self.show(f"Gehört: {text}" + (f" (noch {self.training}-mal)" if self.training else ""), "schritt")
        if name and not split_wake(text)[0] and name not in self.cfg["rufname"]:
            self.cfg["rufname"].append(name)
        if not self.training:
            self._train_done()

    def _train_done(self):
        self.training = 0
        config.save(self.cfg)
        self.show("Danke, ich habe mir gemerkt, wie du mich rufst.")

    def heard(self, text):
        """Text vom Mikrofon. Ohne „Jarvis“ wird er nur kurz angezeigt, nicht gespeichert."""
        from .speech import split_wake, yes_no
        self.heard_text = text[:300]
        self.web.publish(type="heard", text=self.heard_text)
        if self.training:
            return self._learn(text)
        called, command = split_wake(text, self.cfg["rufname"])
        command = correct(command, self.apps)
        if self.pending:
            decision = yes_no(command)
            if decision is not None:
                self.answer(decision)
            return
        if self.busy:
            if called and command.lower().startswith(("stop", "abbrech", "halt")):
                self.stop()
            return
        if not called and time.monotonic() > self.follow_until:
            return
        if command:
            self.submit(command)
        elif called:
            self._listen_on()

    # ---------- Ablauf ----------
    def submit(self, text):
        with self.lock:
            if self.busy:
                return
            self.busy = True
        self.show(text, "du")
        self.jobs.put(text)

    def minecraft(self, text):
        command = spoken(text)
        if not command:
            return None
        self.set_action("minecraft", {"befehl": command})
        try:
            with self.box.lock:
                return self.box.play_minecraft(command)
        except Denied:
            return Done("Okay, dann nicht.")
        except MinecraftError as e:
            return str(e)

    def _worker(self):
        while True:
            text = self.jobs.get()
            self.state, self.action, self.target = "denkt", "", ""
            self.pointer.note(text, "verstanden", 2)
            self.box.new_task()
            try:
                self._work(text)
            except BrainError as e:
                self.tell(str(e), "fehler")
            except Exception as e:
                self.tell(f"Fehler: {type(e).__name__}: {e}", "fehler")
            finally:
                self.box.end_task()
                self.state, self.action, self.target = "bereit", "", ""
                hears = self.mic_on() and self.listener.state == "ok"
                self.follow_until = time.monotonic() + self.cfg["nachfrage_sekunden"] if hears else 0
                self.busy = False
                if self.returns:
                    self.returns = False
                    self._visible(True)

    def _work(self, text):
        plain = re.sub(r"[.!?,]", "", text).strip().lower()
        if window := re.fullmatch(r"(zeig|versteck)e? dich", plain):
            return self.reveal() if window[1] == "zeig" else self.hide()
        if UPDATE.fullmatch(plain):
            return self._update_now()
        # Mitten im Gespräch gehört "ja, mach das" zu Claude, einfache Befehle gehen trotzdem direkt.
        reply = self.minecraft(text) or quick(text, self.box.pc, self.timer)
        if reply is None:
            self.pointer.note(text, "denkt", None)
            reply = self.brain.ask(text, config.notes())
            if SILENT.fullmatch(reply):
                reply = Done("Erledigt.")
        if self.box.stopped.is_set():
            self.show("Gestoppt.", "schritt")
            self.pointer.note_end()
        elif isinstance(reply, Done):  # gemacht statt geredet
            self.show(reply, "schritt")
            self.pointer.note(reply, "fertig", 1.8)
        else:
            self.pointer.note_end()
            self.tell(reply)

    def stop(self):
        self.box.stopped.set()
        self.answer(False)
        if self.voice:
            self.voice.stop()
        threading.Thread(target=self.brain.stop, daemon=True).start()

    def quit(self):
        if self.closed:
            return
        self.closed = True
        self.box.stopped.set()
        self.answer(False)
        self.brain.cleanup()
        self.pointer.close()
        if self.tray:
            self.tray.stop()
        self.server.shutdown()
        self.web.close()
        self.window.close()

    def run(self):
        self.window.run()
        self.quit()


def main(single):
    desktop.init_dpi()
    App(config.load(), speech="--ohne-sprache" not in sys.argv, hidden="--versteckt" in sys.argv, single=single).run()
